package com.movablecamera.client.world;

/** A seek never advances this clock. One explicit play arms one controller and one film instance. */
final class PlaybackGate
{
    private Object controller, film;
    private int tick;

    void arm(Object controller, Object film, int tick)
    {
        this.controller = controller;
        this.film = film;
        this.tick = tick;
    }

    void clear() { controller = film = null; }
    boolean belongsTo(Object film) { return film != null && film == this.film; }
    void stop(Object owner) { if (controller == owner) clear(); }
    boolean owns(Object owner) { return owner != null && controller == owner; }

    /** BBS loops at max - 1, and rewinds on the update after the last frame. */
    static boolean wouldRewind(int cursor, int duration, int min, int max)
    {
        return cursor >= duration - 1 || (min >= 0 && min < max && (cursor >= max - 1 || cursor < min));
    }

    boolean advance(Object owner, Object film, int now, boolean playing)
    {
        if (!owns(owner)) return false;
        if (!playing || this.film != film || now < tick || (long) now - tick > 1)
        {
            clear();
            return false;
        }
        if (now == tick) return false;
        tick = now;
        return true;
    }
}
