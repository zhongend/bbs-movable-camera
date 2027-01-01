package com.movablecamera.client.world;

/** Monotonic client-side samples. A pause, a long frame or a stale last frame cannot count as settling. */
final class StableFrames
{
    private static final long INITIAL_DELAY_MS = 3000;
    private static final long SMOOTH_MS = 1000;
    private static final long QUIET_TERRAIN_MS = 400;
    private static final long MOVING_DELAY_MS = 8000;
    private static final long MAX_INTERVAL_MS = 125;
    private long first = -1;
    private long last = -1;
    private long smoothSince;
    private long terrainSince = -1;
    private int frames;

    void reset()
    {
        this.first = this.last = this.terrainSince = -1;
        this.frames = 0;
    }

    void rendered(long now)
    {
        if (now == this.last) return;
        if (this.first < 0 || now < this.last) this.first = now;
        if (this.last < 0 || now < this.last || now - this.last > MAX_INTERVAL_MS)
        {
            this.smoothSince = now;
            this.terrainSince = -1;
            this.frames = 0;
        }
        this.frames++;
        this.last = now;
    }

    boolean renderedAfter(long time)
    {
        return this.last > time;
    }

    boolean ready(long now, boolean quietTerrain)
    {
        if (!quietTerrain) this.terrainSince = -1;
        else if (this.terrainSince < 0) this.terrainSince = now;

        if (this.first < 0 || now < this.last || now - this.last > MAX_INTERVAL_MS
            || now - this.first < INITIAL_DELAY_MS || this.frames < 9
            || this.last - this.smoothSince < SMOOTH_MS) return false;

        // Travelling can continuously enqueue distant meshes. Keep the local terrain and
        // frame checks mandatory, but don't wait forever for the entire view to go idle.
        return this.terrainSince >= 0 && now - this.terrainSince >= QUIET_TERRAIN_MS
            || now - this.first >= MOVING_DELAY_MS;
    }
}
