package com.movablecamera.client.world;

/** Readiness must be proved anew for every film image. No renderer flags cross a frame boundary. */
final class ExportFrames
{
    private final int required;
    private final long settleMillis;
    private Object started, filmWorld, lastWorld;
    private long camera, since;
    private boolean worldEnd, blit, settling;
    private int stable, visible;

    ExportFrames(int required, long settleMillis)
    {
        this.required = required;
        this.settleMillis = settleMillis;
        reset();
    }

    // A queue which drains during rendering cannot retroactively validate the
    // frame. Observe both boundaries, including frames skipped by the clock.
    void begin(Object world, boolean quiet)
    {
        discard();
        if (quiet) started = world;
        else invalidate();
    }

    void film(Object world) { filmWorld = world; worldEnd = blit = false; }
    void end(Object world) { worldEnd = world != null && world == filmWorld; }
    void blit() { blit = worldEnd; }

    /** A valid preview can arm the movie clock, but is never an output image. */
    boolean prepared(Object world, boolean complete)
    {
        boolean ready = world != null && world == started && world == filmWorld && worldEnd && blit && complete;
        discard();
        return ready;
    }

    boolean submit(Object world, long position, boolean complete, int sections, long now)
    {
        if (!prepared(world, complete))
        {
            invalidate();
            return false;
        }
        if (world != lastWorld || (stable < required || settling) && (camera != position || visible != sections))
        {
            invalidate();
        }
        boolean changed = stable >= required && visible != sections;
        camera = position;
        visible = sections;
        lastWorld = world;
        if (stable == 0) since = now;
        if (stable < required) stable++;
        if (stable < required || settling && now - since < settleMillis) return false;
        settling = false;
        // A camera move can expose a new render list after the renderer has
        // already scheduled this pass. Draw it again at the same sub-tick.
        return !changed;
    }

    private void invalidate() { stable = 0; lastWorld = null; }
    void discard() { started = filmWorld = null; worldEnd = blit = false; }

    /** Require a fresh streak after every load/unload and again at real playback frame 0. */
    void reset() { discard(); invalidate(); settling = true; }

    boolean settling() { return settling; }

    static int radius(int configured, int view)
    {
        // Vanilla 1.20.1 tickets extend through the configured view distance.
        // The watch predicate below excludes the unsent corners of that square.
        int available = Math.min(32, Math.max(2, view));
        return configured == 0 ? available : Math.min(available, configured);
    }

    static boolean required(int dx, int dz, int radius, boolean fullView)
    {
        if (fullView)
            return Math.abs(dx) <= radius && Math.abs(dz) <= radius
                && net.minecraft.server.world.ThreadedAnvilChunkStorage.isWithinDistance(dx, dz, 0, 0, radius);
        return dx * dx + dz * dz <= radius * radius;
    }
}
