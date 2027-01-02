package com.movablecamera.client.world;

import com.movablecamera.clip.WorldSwitchClip;

/** Snapshot values once. Asynchronous transitions never read a recycled editor widget. */
record TransitionPlan(String world, String film, int start, boolean autoplay, int effect,
                      long out, long hold, long in, boolean smooth)
{
    static TransitionPlan from(WorldSwitchClip cue, boolean edit)
    {
        return new TransitionPlan(cue.world.get(), cue.film.get(), cue.start.get(), !edit && cue.autoplay.get(),
            cue.effect.get(), cue.effect.get() == WorldSwitchClip.FREEZE ? 0 : cue.out.get() * 50L,
            cue.hold.get() * 50L, cue.in.get() * 50L, cue.smooth.get());
    }

    float alpha(long elapsed, boolean reveal)
    {
        long duration = reveal ? in : out;
        float t = duration == 0 ? 1 : Math.max(0, Math.min(1, (float) elapsed / duration));
        if (smooth) t = t * t * (3 - 2 * t);
        return reveal ? 1 - t : t;
    }
}
