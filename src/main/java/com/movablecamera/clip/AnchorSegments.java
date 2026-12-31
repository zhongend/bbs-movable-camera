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

    public List<AnchorSegment> all()
    {
        return this.getAllTyped();
    }
}
