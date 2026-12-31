package com.movablecamera.clip;

import com.movablecamera.core.Rig;
import mchorse.bbs_mod.camera.data.Point;
import mchorse.bbs_mod.camera.values.ValuePoint;
import mchorse.bbs_mod.settings.values.core.ValueGroup;
import mchorse.bbs_mod.settings.values.core.ValueString;
import mchorse.bbs_mod.settings.values.numeric.ValueBoolean;
import mchorse.bbs_mod.settings.values.numeric.ValueDouble;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;

/**
 * One binding switch of a movable camera layer: from {@link #start} (clip-relative tick, inclusive)
 * onward the layer's anchor is interpreted in this segment's binding instead of the layer's base
 * binding — either another replay character's frame (mode {@link MovableCameraClip#ANCHOR_ENTITY})
 * or a fixed world pose (mode {@link MovableCameraClip#ANCHOR_WORLD}).
 *
 * <p>All segments of a clip are sorted by {@link #start} and open-ended: segment {@code i} covers
 * {@code [start_i, start_{i+1})}; the last one covers to the end of the clip. The continuous handoff
 * at a switch tick is produced when the switch is created: the new offset is
 * {@code E_new(T)^-1 o A_world(T)} so both bindings evaluate to the same world anchor at T.</p>
 */
public class AnchorSegment extends ValueGroup
{
    /** Clip-relative tick at which this binding takes over (inclusive). */
    public final ValueFloat start = new ValueFloat("start", 0F);
    /** {@link MovableCameraClip#ANCHOR_ENTITY} or {@link MovableCameraClip#ANCHOR_WORLD}. */
    public final ValueInt mode = new ValueInt("mode", MovableCameraClip.ANCHOR_ENTITY, MovableCameraClip.ANCHOR_WORLD, MovableCameraClip.ANCHOR_ENTITY);
    /** Runtime handle: stable id of the replay in the current film (empty = none). */
    public final ValueString entity = new ValueString("entity", "");
    /** Slot of the referenced character inside the preset bundle this layer was captured/applied from. */
    public final ValueInt slot = new ValueInt("slot", 0, 0, 1024);
    /** Anchor pose in this segment's reference frame (world pose, or entity-frame offset). */
    public final ValuePoint pos = new ValuePoint("pos", new Point(0, 0, 0));
    public final ValueDouble yaw = new ValueDouble("yaw", 0D);
    public final ValueDouble pitch = new ValueDouble("pitch", 0D);
    public final ValueDouble roll = new ValueDouble("roll", 0D);
    public final ValueBoolean followPitch = new ValueBoolean("follow_pitch", false);

    public AnchorSegment(String id)
    {
        super(id);

        this.add(this.start);
        this.add(this.mode);
        this.add(this.entity);
        this.add(this.slot);
        this.add(this.pos);
        this.add(this.yaw);
        this.add(this.pitch);
        this.add(this.roll);
        this.add(this.followPitch);
    }

    public Rig offset()
    {
        Point p = this.pos.get();

        return new Rig(p.x, p.y, p.z, this.yaw.get(), this.pitch.get(), this.roll.get());
    }

    public void setOffset(Rig rig)
    {
        this.pos.set(new Point(rig.x, rig.y, rig.z));
        this.yaw.set(rig.yaw);
        this.pitch.set(rig.pitch);
        this.roll.set(rig.roll);
    }

    public boolean isEntityBound()
    {
        return this.mode.get() == MovableCameraClip.ANCHOR_ENTITY && this.entity.get() != null && !this.entity.get().isEmpty();
    }
}
