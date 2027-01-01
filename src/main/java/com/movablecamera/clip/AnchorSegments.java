package com.movablecamera.clip;

import mchorse.bbs_mod.settings.values.core.ValueList;

import java.util.List;

/**
 * The ordered binding schedule of a movable camera layer (see {@link AnchorSegment}). Kept sorted by
 * {@code start}; the base binding of the clip applies before the first switch.
 */
public class AnchorSegments extends ValueList<AnchorSegment>
{
    public AnchorSegments(String id)
    {
        super(id);
    }

    @Override
    protected AnchorSegment create(String id)
    {
        return new AnchorSegment(id);
    }

    /** Adds a segment (notifies listeners) and keeps the schedule sorted by start tick. */
    public AnchorSegment addSegment(AnchorSegment segment)
    {
        this.preNotify();
        this.list.add(segment);
        segment.setParent(this);
        this.sortByStart();
        this.sync();
        this.postNotify();

        return segment;
    }

    public void removeSegment(AnchorSegment segment)
    {
        if (this.list.contains(segment))
        {
            this.preNotify();
            this.list.remove(segment);
            this.sync();
            this.postNotify();
        }
    }

    /** Re-sorts after a segment's start tick was edited; call inside a batched edit. */
    public void sortByStart()
    {
        this.list.sort((a, b) -> Float.compare(a.start.get(), b.start.get()));
    }

    /**
     * Segment active at {@code time}: the last one whose start is {@code <= time}.
     *
     * @param leftLimit when true, a segment starting exactly at {@code time} is not yet active —
     *                  this is the binding that was in effect just before {@code time}, used to
     *                  compute a continuous handoff when a switch is inserted at that tick
     */
    public AnchorSegment activeAt(float time, boolean leftLimit)
    {
        AnchorSegment active = null;

        for (AnchorSegment segment : this.list)
        {
            float start = segment.start.get();

            if (leftLimit ? start < time : start <= time)
            {
                active = segment;
            }
            else if (start >= time)
            {
                break;
            }
        }

        return active;
    }

    /** First segment that starts strictly after {@code time}, or null. */
    public AnchorSegment nextAfter(float time)
    {
        for (AnchorSegment segment : this.list)
        {
            if (segment.start.get() > time)
            {
                return segment;
            }
        }

        return null;
    }

    /** Removes every segment that starts at {@code time}, notifying listeners with synced child ids. */
    public void removeAt(float time)
    {
        boolean found = false;

        for (AnchorSegment segment : this.list)
        {
            if (segment.start.get() == time)
            {
                found = true;

                break;
            }
        }

        if (!found)
        {
            return;
        }

        this.preNotify();
        this.list.removeIf((segment) -> segment.start.get() == time);
        this.sync();
        this.postNotify();
    }

    public void clearSegments()
    {
        if (this.list.isEmpty())
        {
            return;
        }

        this.preNotify();
        this.list.clear();
        this.sync();
        this.postNotify();
    }

    /** Keeps only segments whose start is strictly before {@code time} (used by clip breakdown). */
    public void keepBefore(float time)
    {
        boolean changed = false;

        for (AnchorSegment segment : this.list)
        {
            if (segment.start.get() >= time)
            {
                changed = true;

                break;
            }
        }

        if (!changed)
        {
            return;
        }

        this.preNotify();
        this.list.removeIf((segment) -> segment.start.get() >= time);
        this.sync();
        this.postNotify();
    }

    /** Replaces the whole schedule with already-built segment objects and re-syncs positional ids. */
    public void replaceSegments(List<AnchorSegment> replacement)
    {
        this.preNotify();
        this.list.clear();

        if (replacement != null)
        {
            for (AnchorSegment segment : replacement)
            {
                segment.setParent(this);
                this.list.add(segment);
            }
        }

        this.sortByStart();
        this.sync();
        this.postNotify();
    }

    private static final float COLLISION_EPS = 1E-4F;

    /**
     * Collision policy for positional binding schedules: NEVER move another segment's start and NEVER
     * delete any binding. Clamps requested time into [0, duration] and, only if it collides with an
     * existing segment (other than {@code exclude}) within {@link #COLLISION_EPS}, returns the nearest
     * free tick. Never mutates this list.
     */
    public float findFreeStart(float requested, float duration, AnchorSegment exclude)
    {
        float max = Math.max(0F, duration);
        float base = Math.max(0F, Math.min(max, requested));

        if (!this.collidesWithOthers(base, exclude))
        {
            return base;
        }

        java.util.TreeSet<Float> occupied = new java.util.TreeSet<>();

        for (AnchorSegment segment : this.list)
        {
            if (segment != exclude)
            {
                occupied.add(segment.start.get());
            }
        }

        java.util.List<Float> candidates = new java.util.ArrayList<>();

        for (float s : occupied)
        {
            candidates.add(s - COLLISION_EPS * 4F);
            candidates.add(s + COLLISION_EPS * 4F);
        }

        candidates.add(0F);
        candidates.add(max);

        java.util.List<Float> sortedOccupied = new java.util.ArrayList<>(occupied);
        sortedOccupied.sort(Float::compare);

        for (int i = 0; i < sortedOccupied.size() - 1; i++)
        {
            float a = sortedOccupied.get(i), b = sortedOccupied.get(i + 1);

            if (b - a > COLLISION_EPS * 4F)
            {
                candidates.add((a + b) * 0.5F);
            }
        }

        float best = base;
        float bestDist = Float.MAX_VALUE;

        for (float c : candidates)
        {
            float cc = Math.max(0F, Math.min(max, c));

            if (this.collidesWithOthers(cc, exclude))
            {
                continue;
            }

            float d = Math.abs(cc - base);

            if (d < bestDist)
            {
                bestDist = d;
                best = cc;
            }
        }

        return best;
    }

    private boolean collidesWithOthers(float time, AnchorSegment exclude)
    {
        for (AnchorSegment segment : this.list)
        {
            if (segment != exclude && Math.abs(segment.start.get() - time) < COLLISION_EPS)
            {
                return true;
            }
        }

        return false;
    }

    /**
     * Validates and writes a new start tick for one segment inside a batched edit: clamps into
     * [0, duration], resolves collisions to the nearest free tick WITHOUT moving or deleting other
     * segments (so no binding data is lost and other segments never need re-solving), sorts and
     * re-syncs positional ids on this ValueList (never on a ValueStableList). Returns the actual start written.
     */
    public float setStartClamped(AnchorSegment segment, float newStart, float duration)
    {
        if (segment == null || !this.list.contains(segment))
        {
            return 0F;
        }

        float clamped = this.findFreeStart(newStart, duration, segment);

        this.preNotify();
        segment.start.set(clamped);
        this.sortByStart();
        this.sync();
        this.postNotify();

        return clamped;
    }

    /** Removes duplicate start ticks keeping the last-defined segment. */
    public void deduplicate()
    {
        if (this.list.size() < 2)
        {
            return;
        }

        java.util.List<AnchorSegment> kept = new java.util.ArrayList<>();
        boolean changed = false;

        for (int i = 0; i < this.list.size(); i++)
        {
            AnchorSegment a = this.list.get(i);

            if (i + 1 < this.list.size() && this.list.get(i + 1).start.get() == a.start.get())
            {
                changed = true;

                continue;
            }

            kept.add(a);
        }

        if (changed)
        {
            this.replaceSegments(kept);
        }
    }

    public List<AnchorSegment> all()
    {
        return this.getAllTyped();
    }
}
