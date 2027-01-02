package com.movablecamera.client.world;

/** Match a BBS draw to the end of the SAME world pass, and finally to the displayed client frame.
 * An off-screen pass, a world-only frame or an old connection cannot release a cover. */
final class ArrivalFrames
{
    private Object world;
    private boolean finished, presented;

    void film(Object world, boolean chunkLoaded)
    {
        this.world = chunkLoaded ? world : null;
        finished = false;
    }

    void worldEnd(Object world)
    {
        finished = this.world != null && this.world == world;
    }

    void composite(Object world, boolean current)
    {
        presented = current && finished && this.world == world;
        this.world = null;
        finished = false;
    }

    boolean ready() { return presented; }
}
