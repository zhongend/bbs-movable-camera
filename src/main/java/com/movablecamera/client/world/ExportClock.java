package com.movablecamera.client.world;

import mchorse.bbs_mod.utils.VideoRecorder;

/** Supplies BBS's animation and integrated-server mixins with the same clock as the movie.
 * The original recorder and its FFmpeg process are never toggled or reused during a login. */
public final class ExportClock extends VideoRecorder
{
    private final int fps, held;
    private final boolean limit;
    private final MovieWriter writer;
    private int frame, skip;
    private volatile int completedTicks;
    private long last = Long.MIN_VALUE;
    private float fraction, duration;
    private boolean sampling, pending, serverReady;

    ExportClock(int fps, int held, boolean limit, MovieWriter writer)
    {
        this.fps = fps;
        this.held = Math.max(1, held);
        this.limit = limit;
        this.writer = writer;
    }

    // BBS reads the plain serverTicks field immediately after this call on the
    // integrated-server thread. Pair with advance() to publish the requested tick.
    @Override public synchronized boolean isRecording() { return true; }

    // Publish BBS's non-volatile lastServerTicks only after the server tick returns.
    void serverTickEnded() { completedTicks = lastServerTicks; }
    @Override public int getCounter() { return frame; }
    public boolean sampling() { return sampling; }
    boolean pending() { return pending; }
    boolean serverReady() { return serverReady; }
    public float duration() { return duration; }
    public float fraction() { return fraction; }

    public synchronized int advance(long now)
    {
        sampling = false;
        duration = 0;
        // A missing terrain mesh must be redrawn at exactly the same sub-tick.
        if (pending)
        {
            // Check before drawing. A server tick completed during the world
            // render cannot retroactively update the image already drawn.
            serverReady = completedTicks >= serverTicks;
            sampling = true;
            return 0;
        }
        if (skip > 0) { skip--; return 0; }
        if (limit && last != Long.MIN_VALUE && now - last < 1000L / fps) return 0;
        if (writer != null && !writer.available()) return 0;
        last = now;
        long at = frame * 20L;
        int ticks = (int) (at / fps) - serverTicks;
        fraction = (at % fps) / (float) fps;
        duration = frame == 0 ? 0 : 20F / fps;
        serverTicks += ticks;
        serverReady = ticks == 0 && completedTicks >= serverTicks;
        pending = sampling = true;
        return ticks;
    }

    void accepted()
    {
        if (!pending) throw new IllegalStateException("Unscheduled movie frame");
        frame++;
        skip = held - 1;
        sampling = pending = false;
    }
}
