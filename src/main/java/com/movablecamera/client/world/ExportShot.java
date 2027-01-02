package com.movablecamera.client.world;

import com.movablecamera.clip.WorldSwitchClip;
import mchorse.bbs_mod.film.Film;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** One half-open interval on a BBS camera timeline. Frame counts never use wall-clock time. */
record ExportShot(int start, int end, int frames, int reveal, int fadeAt, int cut, int total,
                  TransitionPlan incoming, TransitionPlan outgoing)
{
    /** Quantize absolute boundaries once at the delivery frame rate. The render clock
     * runs faster with motion blur, so each output frame owns a full group of samples
     * from just one shot. Only the sub-second remainder affects the next rounding. */
    static final class Timeline
    {
        private final int group;
        private int offset;

        Timeline(int blur) { group = 1 << blur; }

        private int boundary(long ticks, int fps)
        {
            if (fps % group != 0) throw new IllegalArgumentException("Invalid motion blur rate");
            int rate = fps / group;
            return Math.multiplyExact(count(offset + ticks, rate) - count(offset, rate), group);
        }

        ExportShot plan(int start, int end, int fps, int cue, TransitionPlan incoming, TransitionPlan outgoing)
        {
            if (start < 0 || start >= end || outgoing != null && (cue < start || cue >= end))
                throw new IllegalArgumentException("Invalid export range");
            long fade = outgoing == null ? end - start : cue - start;
            long cut = outgoing == null ? fade : fade + outgoing.out() / 50;
            long total = outgoing == null ? cut : cut + outgoing.hold() / 50;
            int limit = (int) Math.min(end, start + Math.max(1L, cut));
            int cutFrame = boundary(cut, fps);
            int fadeFrame = boundary(fade, fps);
            // A short destination should become visible before fading out again.
            int reveal = incoming == null ? 0 : Math.min(fadeFrame, boundary(incoming.in() / 50, fps));
            // Never advance BBS past the end or into the hold. A zero-time freeze
            // needs one reference image, but it must contribute no extra movie time.
            int samples = Math.max(1, Math.min(cutFrame, count(limit - start, fps)));
            var shot = new ExportShot(start, limit, samples, reveal, fadeFrame, cutFrame,
                boundary(total, fps), incoming, outgoing);
            offset = (int) ((offset + total) % 20);
            return shot;
        }
    }

    /** A film can be revisited even at the same tick. Every jump must spend one
     * previously unused source cue. A fixed set of N cues therefore ends in at most
     * N + 1 shots. Never mark the BBS clip itself, or key by a reloaded Java object. */
    static final class Route
    {
        private record Source(String folder, String film) {}
        private final Map<Source, Set<Integer>> used = new HashMap<>();
        private final Timeline timeline;
        private int number;

        Route() { this(0); }
        Route(int blur) { timeline = new Timeline(blur); }

        int number() { return number; }

        ExportShot plan(String folder, Film film, int start, int end, int fps, TransitionPlan incoming)
            throws WorldProtection.Blocked
        {
            if (incoming != null && (!folder.equals(incoming.world()) || !film.getId().equals(incoming.film())
                || start != incoming.start())) throw new WorldProtection.Blocked("library");
            var ticks = used.computeIfAbsent(new Source(folder, film.getId()), ignored -> new HashSet<>());
            var cue = next(film, start, end, incoming != null, ticks);
            int at = cue == null ? end : cue.tick.get();
            var result = timeline.plan(start, end, fps, at, incoming, cue == null ? null : TransitionPlan.from(cue, false));
            if (cue != null) ticks.add(at);
            number++;
            return result;
        }
    }

    static WorldSwitchClip next(Film film, int start, int end, boolean landing) throws WorldProtection.Blocked
    {
        return next(film, start, end, landing, Set.of());
    }

    private static WorldSwitchClip next(Film film, int start, int end, boolean landing, Set<Integer> used)
        throws WorldProtection.Blocked
    {
        WorldSwitchClip first = null;
        boolean conflict = false;
        for (var item : film.camera.get())
        {
            if (!(item instanceof WorldSwitchClip cue) || !cue.enabled.get()) continue;
            int tick = cue.tick.get();
            if (tick < start || tick >= end || landing && tick == start || used.contains(tick)) continue;
            if (first == null || tick < first.tick.get()) { first = cue; conflict = false; }
            else if (tick == first.tick.get()) conflict = true;
        }
        if (conflict) throw new WorldProtection.Blocked("conflict_cue");
        return first;
    }

    static int count(long ticks, int fps)
    {
        if (ticks < 0 || fps < 1) throw new IllegalArgumentException("Invalid export interval");
        return Math.toIntExact((ticks * fps + 19L) / 20L);
    }

    static ExportShot of(int start, int end, int fps, int cue, TransitionPlan incoming, TransitionPlan outgoing)
    {
        return new Timeline(0).plan(start, end, fps, cue, incoming, outgoing);
    }

    int tick(int frame, int fps) { return start + (int) (frame * 20L / fps); }

    static float progress(int frame, int length, boolean smooth)
    {
        float t = length <= 1 ? 1F : Math.max(0, Math.min(1, frame / (float) (length - 1)));
        return smooth ? t * t * (3F - 2F * t) : t;
    }

    /** Runs on the encoder thread. Freeze uses the previous clean film image, never a UI screenshot. */
    void compose(byte[] pixels, byte[] frozen, int index)
    {
        if (index < reveal)
            blend(pixels, frozen, incoming.effect(), 1 - progress(index, reveal, incoming.smooth()));
        if (outgoing != null && index >= fadeAt && outgoing.effect() != WorldSwitchClip.FREEZE)
            blend(pixels, null, outgoing.effect(), progress(index - fadeAt, cut - fadeAt, outgoing.smooth()));
    }

    private static void blend(byte[] data, byte[] frozen, int effect, float alpha)
    {
        int weight = Math.round(alpha * 256);
        if (weight == 0) return;
        int solid = effect == WorldSwitchClip.WHITE ? 255 : 0;
        boolean freeze = effect == WorldSwitchClip.FREEZE && frozen != null;
        if (weight == 256)
        {
            if (freeze) System.arraycopy(frozen, 0, data, 0, data.length);
            else java.util.Arrays.fill(data, (byte) solid);
            return;
        }
        for (int i = 0; i < data.length; i++)
        {
            int target = freeze ? frozen[i] & 255 : solid;
            data[i] = (byte) (((data[i] & 255) * (256 - weight) + target * weight + 128) >> 8);
        }
    }
}
