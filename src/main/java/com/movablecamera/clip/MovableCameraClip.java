package com.movablecamera.clip;

import com.movablecamera.core.Rig;
import com.movablecamera.core.RigMath;
import com.movablecamera.core.Vec3;
import mchorse.bbs_mod.camera.Camera;
import mchorse.bbs_mod.camera.clips.CameraClipContext;
import mchorse.bbs_mod.camera.clips.overwrite.KeyframeClip;
import mchorse.bbs_mod.camera.data.Point;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.camera.values.ValuePoint;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.settings.values.core.ValueString;
import mchorse.bbs_mod.settings.values.numeric.ValueBoolean;
import mchorse.bbs_mod.settings.values.numeric.ValueDouble;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.utils.MathUtils;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.ClipContext;
import mchorse.bbs_mod.utils.joml.Matrices;
import mchorse.bbs_mod.utils.keyframes.KeyframeChannel;
import org.joml.Vector3f;

/**
 * A keyframe camera layer whose <b>entire motion lives in a movable local frame</b>.
 *
 * <h2>How it differs from the stock keyframe clip</h2>
 * The stock {@code KeyframeClip} stores absolute world coordinates in its x/y/z/yaw/pitch/roll
 * channels, so moving the finished path means editing every key. This clip stores the very same
 * channels in <b>layer-local</b> coordinates and places them into the world through an
 * <b>anchor</b> (a rigid pose, see {@link Rig}):
 *
 * <pre>  world(t) = Reference(t) o Anchor o Local(t)</pre>
 *
 * <ul>
 *   <li><b>World reference</b> ({@link #ANCHOR_WORLD}): {@code Reference = identity}, the anchor
 *       is a free world pose. Editing the anchor moves/rotates the whole layer without touching
 *       a keyframe.</li>
 *   <li><b>Bundled character reference</b> ({@link #ANCHOR_ENTITY}): {@code Reference = E(t)}, the
 *       frame of a character replay. This is <b>not</b> a free-roaming tracker: a layer that
 *       references a character is always saved, shared and applied <b>together with that character
 *       inside one preset</b> (see the preset package). The camera-to-character relation is the
 *       preset's own relative data ({@code Anchor} offset + local keys), evaluated by the same
 *       code in every save after the bundled character is instantiated and this layer is rebound
 *       to it. {@link #anchorEntity} is only the runtime handle inside the current film;
 *       {@link #anchorSlot} records which bundled character slot the layer belongs to.</li>
 * </ul>
 *
 * <p>Default behaviour: a freshly created layer puts its anchor at the camera with zero rotation
 * and stores all keys relative to it. With an unrotated anchor the composition is a plain
 * translation, so the path is numerically identical to a stock keyframe layer (translation
 * commutes with every keyframe interpolation), while the layer already has a pivot of its own.</p>
 */
public class MovableCameraClip extends KeyframeClip
{
    public static final Link LINK = new Link("movablecamera", "movable_camera");

    public static final int ANCHOR_WORLD = 0;
    public static final int ANCHOR_ENTITY = 1;

    /* Anchor pose. In world mode it is the layer's world pose; in entity mode it is the constant
     * offset in the referenced entity's local frame. Either way the world anchor is
     * Reference(t) o Anchor, so switching the reference never has to rewrite a key. */
    public final ValuePoint anchorPos = new ValuePoint("anchor_pos", new Point(0, 0, 0));
    public final ValueDouble anchorYaw = new ValueDouble("anchor_yaw", 0D);
    public final ValueDouble anchorPitch = new ValueDouble("anchor_pitch", 0D);
    public final ValueDouble anchorRoll = new ValueDouble("anchor_roll", 0D);

    public final ValueInt anchorMode = new ValueInt("anchor_mode", ANCHOR_WORLD, ANCHOR_WORLD, ANCHOR_ENTITY);
    /**
     * Runtime handle of the referenced character inside the film: the stable id of the replay the
     * layer is attached to. It is only a handle — the authoritative camera-to-character relation
     * lives in the preset that bundles this layer with that character, so applying the preset in
     * another save re-creates the replay and rebinds this id automatically.
     */
    public final ValueString anchorEntity = new ValueString("anchor_entity", "");
    /**
     * Slot (0-based) of the referenced character inside the preset bundle this layer was captured
     * from / applied from. Unused for evaluation; it records which bundled character slot the
     * layer belongs to so capture/apply can round-trip the binding without relying on save-local ids.
     */
    public final ValueInt anchorSlot = new ValueInt("anchor_slot", 0, 0, 1024);
    /** Whether the character's own pitch is followed. Off keeps a third-person camera level. */
    public final ValueBoolean followPitch = new ValueBoolean("follow_pitch", false);

    /* Filled by applyClip() so the additive edit path can ask what the camera was underneath. */
    private final Position underneath = new Position();
    private boolean evaluated;

    public MovableCameraClip()
    {
        super();

        this.add(this.anchorPos);
        this.add(this.anchorYaw);
        this.add(this.anchorPitch);
        this.add(this.anchorRoll);
        this.add(this.anchorMode);
        this.add(this.anchorEntity);
        this.add(this.anchorSlot);
        this.add(this.followPitch);
    }

    /* ------------------------------------------------------------ pose helpers */

    public static Rig poseOf(Position position)
    {
        return new Rig(
            position.point.x, position.point.y, position.point.z,
            position.angle.yaw, position.angle.pitch, position.angle.roll
        );
    }

    public static void applyPose(Rig rig, Position position)
    {
        position.point.set(rig.x, rig.y, rig.z);
        position.angle.set((float) rig.yaw, (float) rig.pitch, (float) rig.roll, position.angle.fov);
    }

    /** The anchor expressed in its reference frame ({@code Anchor} in the formula above). */
    public Rig anchorOffset()
    {
        Point p = this.anchorPos.get();

        return new Rig(p.x, p.y, p.z, this.anchorYaw.get(), this.anchorPitch.get(), this.anchorRoll.get());
    }

    /**
     * The camera-convention frame of the referenced replay entity at the clip context's tick, or
     * {@code null} when the layer is not entity-bound or the entity is not available.
     */
    public Rig entityFrameAt(ClipContext context)
    {
        if (this.anchorMode.get() != ANCHOR_ENTITY)
        {
            return null;
        }

        String id = this.anchorEntity.get();

        if (id == null || id.isEmpty())
        {
            return null;
        }

        if (context instanceof CameraClipContext cameraContext)
        {
            IEntity entity = cameraContext.entities.get(id);

            if (entity != null)
            {
                return RigMath.entityFrame(entity.getX(), entity.getY(), entity.getZ(), entity.getYaw(), entity.getPitch(), this.followPitch.get());
            }
        }

        return null;
    }

    /** World pose of the anchor at the context's tick: {@code Reference(t) o Anchor}. */
    public Rig anchorWorld(ClipContext context)
    {
        Rig offset = this.anchorOffset();
        Rig reference = this.entityFrameAt(context);

        return reference == null ? offset : RigMath.compose(reference, offset);
    }

    /** Camera-convention frame of a replay at a film tick, evaluated straight from its curves. */
    public static Rig replayEntityFrame(Replay replay, int tick, boolean followPitch)
    {
        int t = replay.getTick(tick);
        double x = replay.keyframes.x.interpolate(t);
        double y = replay.keyframes.y.interpolate(t);
        double z = replay.keyframes.z.interpolate(t);
        double yaw = replay.keyframes.yaw.interpolate(t);
        double pitch = replay.keyframes.pitch.interpolate(t);

        return RigMath.entityFrame(x, y, z, (float) yaw, (float) pitch, followPitch);
    }

    /* ------------------------------------------------------------ evaluation */

    @Override
    public Position getUnderneath()
    {
        return this.evaluated ? this.underneath : null;
    }

    @Override
    public void applyClip(ClipContext context, Position position)
    {
        float t = context.relativeTick + context.transition;
        Rig anchor = this.anchorWorld(context);

        if (this.additive.get())
        {
            this.underneath.set(position);
            this.evaluated = true;

            /* Additive use: the layer contributes the change of its local keys between t=0 and t,
             * with the offset direction turned by the anchor. Empty channels contribute nothing. */
            double dx = this.delta(this.x, t);
            double dy = this.delta(this.y, t);
            double dz = this.delta(this.z, t);
            Vec3 world = RigMath.vector(anchor, new Vec3(dx, dy, dz));

            position.point.x += world.x;
            position.point.y += world.y;
            position.point.z += world.z;
            position.angle.yaw += (float) this.delta(this.yaw, t);
            position.angle.pitch += (float) this.delta(this.pitch, t);
            position.angle.roll += (float) this.delta(this.roll, t);
            position.angle.fov += (float) this.delta(this.fov, t);

            return;
        }

        this.evaluated = false;

        /* Channels without keys fall back to the underlying camera, pulled back into the layer's
         * local frame — with an identity anchor this is exactly the stock overwrite behaviour. */
        Rig localBase = RigMath.relative(anchor, poseOf(position));
        Position local = new Position();

        local.point.set(localBase.x, localBase.y, localBase.z);
        local.angle.set((float) localBase.yaw, (float) localBase.pitch, (float) localBase.roll, position.angle.fov);

        this.applyLocalChannels(t, local);

        Rig world = RigMath.compose(anchor, poseOf(local));

        position.point.set(world.x, world.y, world.z);
        position.angle.set((float) world.yaw, (float) world.pitch, (float) world.roll, local.angle.fov);
    }

    private double delta(KeyframeChannel<Double> channel, float t)
    {
        if (channel.isEmpty())
        {
            return 0D;
        }

        return channel.interpolate(0F) - channel.interpolate(t);
    }

    /** Evaluates the eight keyframe channels into a local pose; same maths as KeyframeClip. */
    private void applyLocalChannels(float t, Position local)
    {
        if (!this.x.isEmpty()) local.point.x = this.x.interpolate(t);
        if (!this.y.isEmpty()) local.point.y = this.y.interpolate(t);
        if (!this.z.isEmpty()) local.point.z = this.z.interpolate(t);
        if (!this.yaw.isEmpty()) local.angle.yaw = this.yaw.interpolate(t).floatValue();
        if (!this.pitch.isEmpty()) local.angle.pitch = this.pitch.interpolate(t).floatValue();
        if (!this.roll.isEmpty()) local.angle.roll = this.roll.interpolate(t).floatValue();
        if (!this.fov.isEmpty()) local.angle.fov = this.fov.interpolate(t).floatValue();

        if (!this.distance.isEmpty())
        {
            double distance = this.distance.interpolate(t);

            if (distance != 0D)
            {
                Vector3f rotation = Matrices.rotation(
                    MathUtils.toRad(local.angle.pitch),
                    MathUtils.toRad(-local.angle.yaw - 180)
                );

                local.point.x += rotation.x * distance;
                local.point.y += rotation.y * distance;
                local.point.z += rotation.z * distance;
            }
        }
    }

    /**
     * Captures the camera as the layer's first key. A brand-new layer gets its anchor at the
     * camera (zero rotation), so the layer is immediately movable/rotatable about itself; the keys
     * stored are camera minus anchor, which evaluates to the camera itself again.
     */
    @Override
    public void fromCamera(Camera camera)
    {
        Position pos = new Position(camera);
        Rig cam = poseOf(pos);
        Rig anchor = this.anchorWorld(null);

        if (this.anchorMode.get() == ANCHOR_WORLD && anchor.isIdentity())
        {
            this.anchorPos.set(new Point(pos.point.x, pos.point.y, pos.point.z));
            anchor = Rig.position(pos.point.x, pos.point.y, pos.point.z);
        }

        Rig local = RigMath.relative(anchor, cam);

        this.x.insert(0, local.x);
        this.y.insert(0, local.y);
        this.z.insert(0, local.z);
        this.yaw.insert(0, local.yaw);
        this.pitch.insert(0, local.pitch);
        this.roll.insert(0, local.roll);
        this.fov.insert(0, (double) pos.angle.fov);
    }

    /* ------------------------------------------------------------ editing operations */

    /** Writes the anchor pose through the value system (notifies listeners). */
    public void setAnchor(Rig anchor)
    {
        this.anchorPos.set(new Point(anchor.x, anchor.y, anchor.z));
        this.anchorYaw.set(anchor.yaw);
        this.anchorPitch.set(anchor.pitch);
        this.anchorRoll.set(anchor.roll);
    }

    /**
     * Moves the pivot to {@code newAnchorWorld} while keeping the animated world path unchanged at
     * every key: each local key becomes {@code newAnchor^-1 o (oldAnchor o localKey)}.
     *
     * <p>With a pure translation this is exact for the whole curve (a constant shift commutes with
     * interpolation). With rotation the keys are re-expressed with their rotations, which is exact
     * at keys whose channels are aligned — the usual case for keyframed camera paths.</p>
     */
    public void rebaseAnchor(ClipContext context, Rig newAnchorWorld)
    {
        Rig oldAnchor = this.anchorWorld(context);
        @SuppressWarnings("unchecked")
        KeyframeChannel<Double>[] channels = new KeyframeChannel[] {this.x, this.y, this.z, this.yaw, this.pitch, this.roll};

        /* Pass 1 — sample every keyed tick BEFORE touching any key. Sampling after writing would
         * read curves whose auto tangents already depend on the rewritten neighbours. */
        java.util.TreeSet<Float> ticks = new java.util.TreeSet<>();

        for (KeyframeChannel<Double> channel : channels)
        {
            for (int i = 0; i < channel.getKeyframes().size(); i++)
            {
                ticks.add(channel.getKeyframes().get(i).getTick());
            }
        }

        java.util.Map<Float, Rig> rebased = new java.util.LinkedHashMap<>();

        for (float tick : ticks)
        {
            Position sampled = new Position();

            sampled.point.set(valueAt(this.x, tick), valueAt(this.y, tick), valueAt(this.z, tick));
            sampled.angle.set(
                (float) valueAt(this.yaw, tick),
                (float) valueAt(this.pitch, tick),
                (float) valueAt(this.roll, tick),
                this.fov.isEmpty() ? 70F : this.fov.interpolate(tick).floatValue()
            );

            Rig world = RigMath.compose(oldAnchor, poseOf(sampled));

            rebased.put(tick, RigMath.relative(newAnchorWorld, world));
        }

        /* Pass 2 — write the re-expressed keys where a key already exists at that tick. */
        for (java.util.Map.Entry<Float, Rig> entry : rebased.entrySet())
        {
            float tick = entry.getKey();
            Rig local = entry.getValue();

            this.setKeyAt(this.x, tick, local.x);
            this.setKeyAt(this.y, tick, local.y);
            this.setKeyAt(this.z, tick, local.z);
            this.setKeyAt(this.yaw, tick, local.yaw);
            this.setKeyAt(this.pitch, tick, local.pitch);
            this.setKeyAt(this.roll, tick, local.roll);
        }

        this.setAnchor(newAnchorWorld);
        this.anchorMode.set(ANCHOR_WORLD);
        this.anchorSlot.set(0);
    }

    private static double valueAt(KeyframeChannel<Double> channel, float tick)
    {
        return channel.isEmpty() ? 0D : channel.interpolate(tick);
    }

    /** Overwrites the value of an existing key at {@code tick}; never adds a key to a channel that
     * has none there, so per-channel timing survives the rebase untouched. */
    private void setKeyAt(KeyframeChannel<Double> channel, float tick, double value)
    {
        for (int i = 0; i < channel.getKeyframes().size(); i++)
        {
            if (channel.getKeyframes().get(i).getTick() == tick)
            {
                channel.insert(tick, value);

                return;
            }
        }
    }

    @Override
    public void shift(double dx, double dy, double dz)
    {
        /* Moving the film shifts the layer's world anchor; entity-bound layers ride their entity
         * and must not be shifted twice. */
        if (this.anchorMode.get() == ANCHOR_WORLD)
        {
            Point p = this.anchorPos.get();

            this.anchorPos.set(new Point(p.x + dx, p.y + dy, p.z + dz));
        }
    }

    @Override
    public Clip create()
    {
        return new MovableCameraClip();
    }
}
