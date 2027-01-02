package com.movablecamera.clip;

import com.movablecamera.core.CurveFit;
import com.movablecamera.core.LensCalibration;
import com.movablecamera.core.Rig;
import com.movablecamera.core.RigMath;
import com.movablecamera.core.Vec3;
import mchorse.bbs_mod.camera.Camera;
import mchorse.bbs_mod.camera.clips.CameraClipContext;
import mchorse.bbs_mod.camera.clips.overwrite.KeyframeClip;
import mchorse.bbs_mod.camera.data.Point;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.camera.values.ValuePoint;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.settings.values.IValueListener;
import mchorse.bbs_mod.settings.values.base.BaseValue;
import mchorse.bbs_mod.settings.values.core.ValueString;
import mchorse.bbs_mod.settings.values.numeric.ValueBoolean;
import mchorse.bbs_mod.settings.values.numeric.ValueDouble;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.utils.MathUtils;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.ClipContext;
import mchorse.bbs_mod.utils.clips.Clips;
import mchorse.bbs_mod.utils.joml.Matrices;
import mchorse.bbs_mod.utils.keyframes.KeyframeChannel;
import org.joml.Vector3f;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * A keyframe camera layer whose <b>entire motion lives in a movable local frame</b>.
 *
 * <h2>How it differs from the stock keyframe clip</h2>
 * The stock {@code KeyframeClip} stores absolute world coordinates in its x/y/z/yaw/pitch/roll
 * channels, so moving the finished path means editing every key. This clip stores the very same
 * channels in <b>layer-local</b> coordinates and places them into the world through a
 * <b>binding</b>: an anchor pose expressed in some reference frame:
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
 *       preset's own relative data (anchor offset + local keys), evaluated by the same code in
 *       every save after the bundled character is instantiated and this layer is rebound to it.
 *       {@link #anchorEntity} is only the runtime handle inside the current film;
 *       {@link #anchorSlot} records which bundled character slot the layer belongs to.</li>
 * </ul>
 *
 * <h2>Dynamic binding schedule</h2>
 * The base binding above is in effect from the start until the first switch. {@link #segments}
 * holds any number of timed switches: from a segment's start tick onward its own binding (another
 * character, or a fixed world pose) replaces the previous one. Each switch is created with the
 * continuous handoff {@code O_new = E_new(T)^-1 o A_world_old(T)}, so at the switch tick both
 * bindings evaluate to exactly the same world anchor and the camera never jumps.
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

    /** Resolves a character frame by runtime replay id; returns null when unavailable. */
    public interface FrameLookup
    {
        Rig frame(String entityId, boolean followPitch);
    }

    /* Base binding. In world mode it is the layer's world pose; in entity mode it is the constant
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

    /** Timed binding switches, sorted by start tick (see {@link AnchorSegment}). */
    public final AnchorSegments segments = new AnchorSegments("segments");

    /** Draw the camera trajectory in the preview viewport. */
    public final ValueBoolean showPath = new ValueBoolean("show_path", true);
    /** Show the 3D translate/rotate manipulator for the layer's anchor. */
    public final ValueBoolean showGizmo = new ValueBoolean("show_gizmo", true);
    /** Gizmo display mode: 0 move (default), 1 rotate, 2 both. */
    public final ValueInt gizmoMode = new ValueInt("gizmo_mode", 0, 0, 2);

    /* Filled by applyClip() so the additive edit path can ask what the camera was underneath. */
    private final Position underneath = new Position();
    private boolean evaluated;

    /**
     * Explicit additive reference baseline (compatibility scheme for cutting additive layers).
     * Normally disabled: additive delta uses BBS convention {@code channel(0) - channel(t)}.
     * When an additive layer is cut, the right piece's local frame 0 is no longer the original
     * reference frame 0, and {@code channel(0) - channel(0)} would force delta(0)=0. Preserving the
     * original reference value per channel here keeps right's delta identical to the uncut curve.
     */
    public static final class AdditiveReference extends mchorse.bbs_mod.settings.values.core.ValueGroup
    {
        public final ValueBoolean enabled = new ValueBoolean("enabled", false);
        public final ValueDouble x = new ValueDouble("x", 0D);
        public final ValueDouble y = new ValueDouble("y", 0D);
        public final ValueDouble z = new ValueDouble("z", 0D);
        public final ValueDouble yaw = new ValueDouble("yaw", 0D);
        public final ValueDouble pitch = new ValueDouble("pitch", 0D);
        public final ValueDouble roll = new ValueDouble("roll", 0D);
        public final ValueDouble fov = new ValueDouble("fov", 0D);

        public AdditiveReference(String id)
        {
            super(id);

            this.add(this.enabled);
            this.add(this.x);
            this.add(this.y);
            this.add(this.z);
            this.add(this.yaw);
            this.add(this.pitch);
            this.add(this.roll);
            this.add(this.fov);
        }
    }

    public final AdditiveReference additiveRef = new AdditiveReference("additive_ref");

    /** Client-injected provider of live editor context (null on servers / headless). */
    private static volatile java.util.function.Supplier<mchorse.bbs_mod.camera.clips.CameraClipContext> liveContextProvider;

    /** Editor-only overlay; never part of the value tree, copied presets or saved film. */
    public interface AnchorPreview
    {
        Rig offsetFor(ClipContext context, AnchorSegment segment);
    }

    private transient java.lang.ref.WeakReference<AnchorPreview> preview;

    public void beginAnchorPreview(AnchorPreview owner)
    {
        this.preview = new java.lang.ref.WeakReference<>(owner);
    }

    public void endAnchorPreview(AnchorPreview owner)
    {
        if (this.preview != null && this.preview.get() == owner) this.preview = null;
    }

    /** Registers a provider for the active film editor's live clip context; null disables it. */
    public static void setLiveContextProvider(java.util.function.Supplier<mchorse.bbs_mod.camera.clips.CameraClipContext> supplier)
    {
        liveContextProvider = supplier;
    }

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
        this.add(this.segments);
        this.add(this.additiveRef);
        this.add(this.showPath);
        this.add(this.showGizmo);
        this.add(this.gizmoMode);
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

    /** The base anchor expressed in its reference frame ({@code Anchor} of the base binding). */
    public Rig anchorOffset()
    {
        Point p = this.anchorPos.get();

        return new Rig(p.x, p.y, p.z, this.anchorYaw.get(), this.anchorPitch.get(), this.anchorRoll.get());
    }

    /** Writes the base anchor pose in its reference frame. */
    public void setBaseOffset(Rig rig)
    {
        this.anchorPos.set(new Point(rig.x, rig.y, rig.z));
        this.anchorYaw.set(rig.yaw);
        this.anchorPitch.set(rig.pitch);
        this.anchorRoll.set(rig.roll);
    }

    /**
     * The camera-convention frame of the base binding's referenced replay entity at the clip
     * context's tick, or {@code null} when the base binding is not entity-bound or the entity is not
     * available. Schedule segments are ignored here; see {@link #anchorWorld(ClipContext)}.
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

        Rig frame = contextLookup(context).frame(id, this.followPitch.get());

        return frame;
    }

    /** Frame lookup backed by the live entities of a clip context (current tick). */
    public static FrameLookup contextLookup(ClipContext context)
    {
        return (id, followPitch) ->
        {
            if (id == null || id.isEmpty() || !(context instanceof CameraClipContext cameraContext))
            {
                return null;
            }

            IEntity entity = cameraContext.entities.get(id);

            return entity == null ? null : RigMath.entityFrame(entity.getX(), entity.getY(), entity.getZ(), entity.getYaw(), entity.getPitch(), followPitch);
        };
    }

    /**
     * Deterministic lookup for live evaluation and keying: replay curves at the context's exact
     * film tick (fractional transition included, independent of entity cache tick timing or a
     * replay's enabled flag), falling back to live entities when the replay is not in the film.
     */
    public static FrameLookup curveFirstLookup(Film film, ClipContext context)
    {
        FrameLookup live = context == null ? null : contextLookup(context);
        float filmTime = context == null ? 0F : context.ticks + context.transition;

        return (id, followPitch) ->
        {
            if (film != null && id != null && !id.isEmpty())
            {
                Replay replay = film.replays.getById(id);

                if (replay != null)
                {
                    return replayEntityFrame(replay, filmTime, followPitch);
                }
            }

            return live == null ? null : live.frame(id, followPitch);
        };
    }

    /** The Film owning this layer in the value tree, or null when detached / in a bare Clips test container. */
    public Film owningFilm()
    {
        mchorse.bbs_mod.settings.values.base.BaseValue parent = this.getParent();

        while (parent != null)
        {
            if (parent instanceof Film film)
            {
                return film;
            }

            parent = parent.getParent();
        }

        return null;
    }

    /** Frame lookup evaluated from a film's replay curves at a film tick (no live entity needed). */
    public static FrameLookup curveFrames(Film film, float filmTime)
    {
        return (id, followPitch) ->
        {
            if (film == null || id == null || id.isEmpty())
            {
                return null;
            }

            Replay replay = film.replays.getById(id);

            return replay == null ? null : replayEntityFrame(replay, filmTime, followPitch);
        };
    }

    /**
     * World pose of the anchor at a clip-local {@code time}: the active schedule segment's binding
     * if one covers {@code time}, otherwise the base binding.
     *
     * @param leftLimit true to evaluate at {@code time^-} (a switch starting exactly at {@code time}
     *                  is not active yet) — used to compute a jump-free handoff at a switch tick
     * @param frames    character frame lookup (live entities or replay curves)
     */
    public Rig anchorWorldAt(float time, boolean leftLimit, FrameLookup frames)
    {
        return this.anchorWorldAt(time, leftLimit, frames, null);
    }

    /** Only an explicit editor evaluation can see a draft. Offline sampling stays authoritative. */
    public Rig anchorWorldAt(float time, boolean leftLimit, FrameLookup frames, ClipContext editorContext)
    {
        AnchorSegment segment = this.segments.activeAt(time, leftLimit);
        AnchorPreview owner = editorContext == null || this.preview == null ? null : this.preview.get();
        Rig draft = owner == null ? null : owner.offsetFor(editorContext, segment);

        if (segment != null)
        {
            return resolveBinding(segment.mode.get(), segment.entity.get(), draft == null ? segment.offset() : draft, segment.followPitch.get(), frames);
        }

        return draft == null ? this.baseAnchorWorldAt(frames)
            : resolveBinding(this.anchorMode.get(), this.anchorEntity.get(), draft, this.followPitch.get(), frames);
    }

    /** World pose of the base binding's anchor (ignores the schedule). */
    public Rig baseAnchorWorldAt(FrameLookup frames)
    {
        return resolveBinding(this.anchorMode.get(), this.anchorEntity.get(), this.anchorOffset(), this.followPitch.get(), frames);
    }

    private static Rig resolveBinding(int mode, String entity, Rig offset, boolean followPitch, FrameLookup frames)
    {
        if (mode == ANCHOR_ENTITY && entity != null && !entity.isEmpty() && frames != null)
        {
            Rig frame = frames.frame(entity, followPitch);

            if (frame != null)
            {
                return RigMath.compose(frame, offset);
            }
        }

        /* World binding, or an entity binding whose replay is unavailable: the offset is used as a
         * world pose so the layer still evaluates deterministically instead of vanishing. */
        return offset;
    }

    /** World pose of the anchor at the context's tick (schedule-aware). */
    public Rig anchorWorld(ClipContext context)
    {
        float time = context == null ? 0F : context.relativeTick + context.transition;

        return this.anchorWorldAt(time, false, context == null ? null : contextLookup(context));
    }

    /** Wraps a (possibly fractional) tick into [0, looping) preserving its fractional part; non-looping unchanged. */
    public static float wrapLoopTick(float tick, int looping)
    {
        if (looping <= 0 || !LensCalibration.finite(tick))
        {
            return tick;
        }

        float floor = (float) Math.floor(tick);
        int base = Math.floorMod((int) floor, looping);
        float t = base + (tick - floor);

        /* Guard float rounding so a value exactly at the loop length folds to 0. */
        if (t >= looping)
        {
            t -= looping;
        }

        return t < 0F ? 0F : t;
    }

    /** Camera-convention frame of a replay at a (possibly fractional) film tick, from its curves. */
    public static Rig replayEntityFrame(Replay replay, float tick, boolean followPitch)
    {
        float t = wrapLoopTick(tick, replay.looping.get());

        double x = replay.keyframes.x.interpolate(t);
        double y = replay.keyframes.y.interpolate(t);
        double z = replay.keyframes.z.interpolate(t);
        double yaw = replay.keyframes.yaw.interpolate(t);
        double pitch = replay.keyframes.pitch.interpolate(t);

        return RigMath.entityFrame(x, y, z, (float) yaw, (float) pitch, followPitch);
    }

    /** Whole-tick convenience overload. */
    public static Rig replayEntityFrame(Replay replay, int tick, boolean followPitch)
    {
        return replayEntityFrame(replay, (float) tick, followPitch);
    }

    /* ------------------------------------------------------------ local evaluation */

    /** The layer's own keyframes evaluated at local time {@code t} (no anchor, no envelope). */
    public Rig localPoseAt(float t)
    {
        double px = valueAt(this.x, t);
        double py = valueAt(this.y, t);
        double pz = valueAt(this.z, t);
        float yaw = (float) valueAt(this.yaw, t);
        float pitch = (float) valueAt(this.pitch, t);
        float roll = (float) valueAt(this.roll, t);

        if (!this.distance.isEmpty())
        {
            double distance = this.distance.interpolate(t);

            if (distance != 0D)
            {
                Vector3f rotation = Matrices.rotation(
                    MathUtils.toRad(pitch),
                    MathUtils.toRad(-yaw - 180)
                );

                px += rotation.x * distance;
                py += rotation.y * distance;
                pz += rotation.z * distance;
            }
        }

        return new Rig(px, py, pz, yaw, pitch, roll);
    }

    /**
     * Full world camera pose at a clip-local {@code localTime} of a film, evaluated from the clip's
     * keys, schedule and the film's replay curves — side-effect free, used for trajectory drawing
     * and analysis.
     */
    public Rig cameraWorldAt(float localTime, Film film)
    {
        float filmTime = this.tick.get() + localTime;
        Rig anchor = this.anchorWorldAt(localTime, false, curveFrames(film, filmTime));

        return RigMath.compose(anchor, this.localPoseAt(localTime));
    }

    /** World pose using an explicit character frame lookup (preview can combine preview/target films). */
    public Rig cameraWorldAtWithFrames(float localTime, FrameLookup frames)
    {
        Rig anchor = this.anchorWorldAt(localTime, false, frames);

        return RigMath.compose(anchor, this.localPoseAt(localTime));
    }

    /**
     * Full film evaluation of this layer at a clip-local time, mirroring BBS's camera pipeline:
     * lower/equal camera layers are applied in ascending layer order (including additive delta and
     * envelope blending) and the result is read back from the final position. Used for trajectory
     * drawing so the path matches what playback actually evaluates; ordinary non-additive layers
     * with full envelope produce exactly {@link #cameraWorldAt(float, Film)}.
     */
    public Rig evaluatedWorldAt(float localTime, Film film, Position initial)
    {
        if (film == null)
        {
            return this.cameraWorldAtWithFrames(localTime, null);
        }

        return this.evaluatedWorldAtOnSnapshot(localTime, film.camera, this.layer.get(), initial, curveFrames(film, this.tick.get() + localTime));
    }

    /**
     * Container-level evaluation used by the trajectory renderer and plain-JVM tests: applies
     * camera clips in ascending layer order up to (and including) {@code maxLayer}, exactly like
     * BBS's CameraWorkCameraController, then reads the resulting position back. Additive deltas
     * and envelope blending of lower/equal layers are therefore part of the drawn path.
     *
     * <p>Evaluates on a deep-copied {@link CameraPipelineSnapshot} so live clip runtime state
     * ({@code underneath}, {@code evaluated}, {@code DragClip.cached/prevX}, etc.) is never mutated.</p>
     */
    public Rig evaluatedWorldAt(float localTime, Clips clips, int maxLayer, Position initial)
    {
        if (clips == null)
        {
            return this.cameraWorldAtWithFrames(localTime, null);
        }

        float filmTime = this.tick.get() + localTime;
        Film owner = this.owningFilm();
        FrameLookup frames = owner != null ? curveFrames(owner, filmTime) : null;

        return this.evaluatedWorldAtOnSnapshot(localTime, clips, maxLayer, initial, frames);
    }

    private Rig evaluatedWorldAtOnSnapshot(float localTime, Clips clips, int maxLayer, Position initial, FrameLookup frames)
    {
        float[] tf = CameraPipelineSnapshot.ticksAndFraction(this.tick.get(), this.duration.get(), localTime);
        CameraPipelineSnapshot snapshot = new CameraPipelineSnapshot(clips, clips.getFactory());
        Clip selfCopy = snapshot.copyOf(this);

        Position position = snapshot.evaluate((int) tf[0], tf[1], initial, frames, maxLayer, selfCopy);

        return poseOf(position);
    }

    /* ------------------------------------------------------------ character bindings */

    /** True when the base binding or any schedule segment references a character replay. */
    public boolean referencesCharacter()
    {
        if (this.anchorMode.get() == ANCHOR_ENTITY && this.anchorEntity.get() != null && !this.anchorEntity.get().isEmpty())
        {
            return true;
        }

        for (AnchorSegment segment : this.segments.all())
        {
            if (segment.mode.get() == ANCHOR_ENTITY && segment.entity.get() != null && !segment.entity.get().isEmpty())
            {
                return true;
            }
        }

        return false;
    }

    /** Runtime replay ids referenced by the base binding and every schedule segment. */
    public Set<String> referencedCharacterIds()
    {
        Set<String> ids = new LinkedHashSet<>();

        if (this.anchorMode.get() == ANCHOR_ENTITY && this.anchorEntity.get() != null && !this.anchorEntity.get().isEmpty())
        {
            ids.add(this.anchorEntity.get());
        }

        for (AnchorSegment segment : this.segments.all())
        {
            if (segment.mode.get() == ANCHOR_ENTITY && segment.entity.get() != null && !segment.entity.get().isEmpty())
            {
                ids.add(segment.entity.get());
            }
        }

        return ids;
    }

    /** Non-empty referenced replay id when the base binding is character-referenced, else null. */
    public String baseEntityIdOrNull()
    {
        if (this.anchorMode.get() != ANCHOR_ENTITY)
        {
            return null;
        }

        String id = this.anchorEntity.get();

        return id == null || id.isEmpty() ? null : id;
    }

    /** The schedule segment active at {@code time}, or null when the base binding applies. */
    public AnchorSegment segmentAt(float time)
    {
        return this.segments.activeAt(time, false);
    }

    /** Reference tick for no-jump segment editing: cursor tick if cursor is inside the segment, else start. */
    public float segmentReferenceTime(AnchorSegment segment, float cursorLocalTime)
    {
        if (segment == null)
        {
            return cursorLocalTime;
        }

        return cursorLocalTime >= 0F && this.segmentAt(cursorLocalTime) == segment ? cursorLocalTime : segment.start.get();
    }

    /**
     * Solves the offset in {@code entityId}'s frame that keeps {@code oldAnchorWorld} unchanged:
     * {@code O_new = E_new^-1 o A_old}. The new frame comes from {@code frames} with {@code followNew};
     * returns null when {@code entityId} cannot be resolved.
     */
    private static Rig characterOffsetFrom(Rig oldAnchorWorld, FrameLookup frames, String entityId, boolean followNew)
    {
        if (entityId == null || entityId.isEmpty() || frames == null || oldAnchorWorld == null)
        {
            return null;
        }

        Rig newFrame = frames.frame(entityId, followNew);

        return newFrame == null ? null : RigMath.relative(newFrame, oldAnchorWorld);
    }

    /**
     * Shared no-jump base character switch: converts the base binding to {@code entityId} and writes
     * mode, entity, slot and offset in one batched value edit. Returns false without changing anything
     * when the target character frame cannot be resolved.
     */
    public boolean rebindBaseToCharacter(String entityId, FrameLookup frames, boolean followNew)
    {
        Rig offset = characterOffsetFrom(this.baseAnchorWorldAt(frames), frames, entityId, followNew);

        if (offset == null)
        {
            return false;
        }

        BaseValue.edit(this, (c) ->
        {
            this.anchorMode.set(ANCHOR_ENTITY);
            this.anchorEntity.set(entityId);
            this.anchorSlot.set(0);
            this.setBaseOffset(offset);
        });

        return true;
    }

    /** World pose produced by one schedule segment's own binding (ignores which segment is active). */
    public Rig segmentWorldAnchor(AnchorSegment segment, FrameLookup frames)
    {
        if (segment == null)
        {
            return null;
        }

        return resolveBinding(segment.mode.get(), segment.entity.get(), segment.offset(), segment.followPitch.get(), frames);
    }

    /**
     * World anchor of the binding that would be in effect at {@code localTime} if {@code exclude}
     * were not part of the schedule (used to keep a switch continuous when its start time moves).
     */
    public Rig bindingWorldBefore(AnchorSegment exclude, float localTime, FrameLookup frames)
    {
        AnchorSegment active = null;

        for (AnchorSegment segment : this.segments.all())
        {
            /* Strict left limit (< localTime): a switch starting at localTime is not active yet. */
            if (segment != exclude && segment.start.get() < localTime
                && (active == null || segment.start.get() > active.start.get()))
            {
                active = segment;
            }
        }

        if (active != null)
        {
            return this.segmentWorldAnchor(active, frames);
        }

        return this.baseAnchorWorldAt(frames);
    }

    /**
     * Shared no-jump segment character switch: converts {@code segment}'s own world anchor into
     * {@code entityId}'s frame and writes mode, entity and offset in one batched edit. Used by both
     * the segment's character picker and its world-to-character mode switch.
     */
    public boolean rebindSegmentToCharacter(AnchorSegment segment, String entityId, FrameLookup frames, boolean followNew)
    {
        if (segment == null)
        {
            return false;
        }

        Rig oldWorld = this.segmentWorldAnchor(segment, frames);
        Rig offset = characterOffsetFrom(oldWorld, frames, entityId, followNew);

        if (offset == null)
        {
            return false;
        }

        BaseValue.edit(this, (c) ->
        {
            segment.mode.set(ANCHOR_ENTITY);
            segment.entity.set(entityId);
            segment.setOffset(offset);
        });

        return true;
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
        float t = context == null ? 0F : context.relativeTick + context.transition;
        FrameLookup lookup = context == null ? null : curveFirstLookup(owningFilm(), context);
        Rig anchor = this.anchorWorldAt(t, false, lookup, context);

        if (this.additive.get())
        {
            this.underneath.set(position);
            this.evaluated = true;

            /* Additive use: BBS convention (ref - ref(t)) with ref = channel(0) unless an explicit
             * preserved baseline was stored by additive breakdown. */
            boolean custom = this.additiveRef.enabled.get();
            double rx = custom ? this.additiveRef.x.get() : 0D;
            double ry = custom ? this.additiveRef.y.get() : 0D;
            double rz = custom ? this.additiveRef.z.get() : 0D;

            double dx = this.delta(this.x, t, rx);
            double dy = this.delta(this.y, t, ry);
            double dz = this.delta(this.z, t, rz);
            Vec3 world = RigMath.vector(anchor, new Vec3(dx, dy, dz));

            position.point.x += world.x;
            position.point.y += world.y;
            position.point.z += world.z;
            position.angle.yaw += (float) this.delta(this.yaw, t, custom ? this.additiveRef.yaw.get() : 0D);
            position.angle.pitch += (float) this.delta(this.pitch, t, custom ? this.additiveRef.pitch.get() : 0D);
            position.angle.roll += (float) this.delta(this.roll, t, custom ? this.additiveRef.roll.get() : 0D);
            position.angle.fov += (float) this.delta(this.fov, t, custom ? this.additiveRef.fov.get() : 0D);

            return;
        }

        this.evaluated = false;

        /* Empty position/angle channels resolve to local 0, matching localPoseAt(t) so the drawn
         * trajectory and the evaluated lens never diverge on partially keyed layers. FOV without
         * keys keeps the underlying camera's FOV. */
        Position local = new Position();

        local.angle.set(0F, 0F, 0F, position.angle.fov);

        this.applyLocalChannels(t, local);

        Rig world = RigMath.compose(anchor, poseOf(local));

        position.point.set(world.x, world.y, world.z);
        position.angle.set((float) world.yaw, (float) world.pitch, (float) world.roll, local.angle.fov);
    }

    private double delta(KeyframeChannel<Double> channel, float t, double explicitRef)
    {
        if (channel.isEmpty())
        {
            return 0D;
        }

        double ref = this.additiveRef.enabled.get() ? explicitRef : channel.interpolate(0F);

        return ref - channel.interpolate(t);
    }

    /** Additive baseline value for one channel: explicit preserved ref when enabled, else channel(0). */
    public double additiveReferenceOf(KeyframeChannel<Double> channel)
    {
        if (channel == null)
        {
            return 0D;
        }

        if (!this.additiveRef.enabled.get())
        {
            return channel.isEmpty() ? 0D : channel.interpolate(0F);
        }

        if (channel == this.x) return this.additiveRef.x.get();
        if (channel == this.y) return this.additiveRef.y.get();
        if (channel == this.z) return this.additiveRef.z.get();
        if (channel == this.yaw) return this.additiveRef.yaw.get();
        if (channel == this.pitch) return this.additiveRef.pitch.get();
        if (channel == this.roll) return this.additiveRef.roll.get();
        if (channel == this.fov) return this.additiveRef.fov.get();

        return channel.isEmpty() ? 0D : channel.interpolate(0F);
    }

    /** Evaluates the keyframe channels into a local pose (position/angles = 0 fallback, fov inherited). */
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
        mchorse.bbs_mod.camera.clips.CameraClipContext live = liveContextProvider != null ? liveContextProvider.get() : null;

        if (live != null && live.entities != null)
        {
            this.fromCamera(camera, 0F, contextLookup(live));
        }
        else
        {
            this.fromCamera(camera, (FrameLookup) null);
        }
    }

    /**
     * Captures the camera using live entity frames from a clip context (needed when the layer is
     * character-referenced, where a null lookup would treat the anchor offset as world space).
     */
    public void fromCamera(Camera camera, ClipContext context)
    {
        float localTime = context == null ? 0F : context.relativeTick + context.transition;

        this.fromCamera(camera, localTime, context == null ? null : contextLookup(context));
    }

    /** Captures the camera into keyframe 0 with an explicit character frame lookup. */
    public void fromCamera(Camera camera, FrameLookup frames)
    {
        this.fromCamera(camera, 0F, frames);
    }

    /**
     * Captures the camera at clip-local {@code localTime} with an explicit frame lookup. The anchor
     * and the stored local key are evaluated at the same timestamp so character reference cannot
     * skew the local pose.
     */
    public void fromCamera(Camera camera, float localTime, FrameLookup frames)
    {
        if (camera == null)
        {
            return;
        }

        Position pos = new Position(camera);
        Rig cam = poseOf(pos);
        Rig anchor = this.anchorWorldAt(localTime, false, frames);

        if (this.anchorMode.get() == ANCHOR_WORLD && this.segments.all().isEmpty() && anchor.isIdentity())
        {
            this.anchorPos.set(new Point(pos.point.x, pos.point.y, pos.point.z));
            anchor = Rig.position(pos.point.x, pos.point.y, pos.point.z);
        }

        Rig local = RigMath.relative(anchor, cam);

        this.x.insert(localTime, local.x);
        this.y.insert(localTime, local.y);
        this.z.insert(localTime, local.z);
        this.yaw.insert(localTime, local.yaw);
        this.pitch.insert(localTime, local.pitch);
        this.roll.insert(localTime, local.roll);
        this.fov.insert(localTime, (double) pos.angle.fov);
    }

    /* ------------------------------------------------------------ editing operations */

    /** Writes the base anchor pose through the value system (notifies listeners). */
    public void setAnchor(Rig anchor)
    {
        this.setBaseOffset(anchor);
    }

    /**
     * Moves the pivot to {@code newAnchorWorld} while keeping the animated world path unchanged at
     * every key: each local key becomes {@code newAnchor^-1 o (oldAnchor o localKey)}.
     *
     * <p>When the layer has schedule switches, each key's world pose is evaluated under the binding
     * that was active at that key's tick (using the film's replay curves), and the schedule is
     * cleared because the keys are now expressed relative to a single world anchor.</p>
     *
     * <p>With a pure translation this is exact for the whole curve (a constant shift commutes with
     * interpolation). With rotation the keys are re-expressed with their rotations, which is exact
     * at keys whose channels are aligned — the usual case for keyframed camera paths.</p>
     */
    public void rebaseAnchor(Film film, ClipContext context, Rig newAnchorWorld)
    {
        @SuppressWarnings("unchecked")
        KeyframeChannel<Double>[] channels = new KeyframeChannel[] {this.x, this.y, this.z, this.yaw, this.pitch, this.roll};
        boolean hadDistance = !this.distance.isEmpty();
        final boolean hadSchedule = !this.segments.all().isEmpty();
        java.util.TreeSet<Float> ticks = new java.util.TreeSet<>();

        for (KeyframeChannel<Double> channel : channels)
        {
            for (int i = 0; i < channel.getKeyframes().size(); i++)
            {
                ticks.add(channel.getKeyframes().get(i).getTick());
            }
        }

        for (int i = 0; i < this.distance.getKeyframes().size(); i++)
        {
            ticks.add(this.distance.getKeyframes().get(i).getTick());
        }

        float dur = this.duration.get();

        /* Always include 0 and duration even on completely empty channels so sample set is never empty
         * and world pose is preserved at start and end. */
        ticks.add(0F);

        if (dur > 0F)
        {
            ticks.add(dur);

            /* Every integer frame as a base sample keeps adjacent-sample rotation well below 180 deg so
             * multi-turn motion unwraps continuously instead of collapsing to principal Euler angles. */
            double stride = Math.max(1D, Math.ceil(dur / 4096D));

            for (double t = 0D; t <= dur + 1E-6D; t += stride)
            {
                float ft = (float) t;

                if (ft >= 0F && ft <= dur)
                {
                    ticks.add(ft);
                }
            }
        }

        for (AnchorSegment segment : this.segments.all())
        {
            float startTick = segment.start.get();

            if (startTick >= 0F && (dur <= 0F || startTick <= dur))
            {
                ticks.add(startTick);
            }
        }

        if (hadSchedule && dur > 0F)
        {
            ticks.add(dur);
        }

        FrameLookup staticLookup = film == null ? contextLookup(context) : null;
        java.util.function.Function<Float, FrameLookup> lookupAt = film != null
            ? (t) -> curveFrames(film, this.tick.get() + t)
            : (t) -> staticLookup;
        java.util.TreeMap<Float, Rig> principal = new java.util.TreeMap<>();

        for (float tick : ticks)
        {
            principal.put(tick, this.rebasedLocalPoseAt(tick, lookupAt.apply(tick), newAnchorWorld));
        }

        Rig oldBaseAnchor0 = this.anchorWorldAt(0F, false, lookupAt.apply(0F));
        boolean additiveBaseline = this.additiveRef.enabled.get();
        Rig transformedAdditiveRef = null;

        if (additiveBaseline)
        {
            Rig oldRef = new Rig(this.additiveRef.x.get(), this.additiveRef.y.get(), this.additiveRef.z.get(),
                this.additiveRef.yaw.get(), this.additiveRef.pitch.get(), this.additiveRef.roll.get());
            transformedAdditiveRef = RigMath.relative(newAnchorWorld, RigMath.compose(oldBaseAnchor0, oldRef));
        }

        Rig firstPrincipal = principal.get(ticks.first());
        float seedTick = ticks.first();
        double seedYaw = !this.yaw.isEmpty() ? valueAt(this.yaw, seedTick) : firstPrincipal.yaw;
        double seedPitch = !this.pitch.isEmpty() ? valueAt(this.pitch, seedTick) : firstPrincipal.pitch;
        double seedRoll = !this.roll.isEmpty() ? valueAt(this.roll, seedTick) : firstPrincipal.roll;

        /* Unwrap once over sorted samples (never per-key wrap back to (-180,180] on write). */
        java.util.TreeMap<Float, Rig> initial = CurveFit.unwrapContinuous(principal, seedYaw, seedPitch, seedRoll);

        /* CurveFit samples only before writing: target sees original curves and auto tangents. */
        java.util.TreeMap<Float, Rig> rebased = CurveFit.fit(
            initial,
            (t) -> CurveFit.unwrapNearSamples(initial, t, this.rebasedLocalPoseAt(t, lookupAt.apply(t), newAnchorWorld)),
            CurveFit.DEFAULT_POS_TOLERANCE,
            CurveFit.DEFAULT_ANGLE_TOLERANCE_DEG,
            CurveFit.DEFAULT_MAX_DEPTH,
            CurveFit.DEFAULT_MAX_SAMPLES
        );

        this.preNotify(IValueListener.FLAG_UNMERGEABLE);

        try
        {
            boolean writeX = !this.x.isEmpty() || hadDistance || hasNonZeroPosition(rebased, 0);
            boolean writeY = !this.y.isEmpty() || hadDistance || hasNonZeroPosition(rebased, 1);
            boolean writeZ = !this.z.isEmpty() || hadDistance || hasNonZeroPosition(rebased, 2);
            boolean writeYaw = !this.yaw.isEmpty() || hasNonZeroAngle(rebased, 3);
            boolean writePitch = !this.pitch.isEmpty() || hasNonZeroAngle(rebased, 4);
            boolean writeRoll = !this.roll.isEmpty() || hasNonZeroAngle(rebased, 5);
            for (java.util.Map.Entry<Float, Rig> entry : rebased.entrySet())
            {
                float tick = entry.getKey();
                Rig local = entry.getValue();

                if (writeX)
                {
                    this.x.insertInheriting(tick, local.x);
                }
                if (writeY)
                {
                    this.y.insertInheriting(tick, local.y);
                }
                if (writeZ)
                {
                    this.z.insertInheriting(tick, local.z);
                }
                if (writeYaw || writePitch || writeRoll)
                {
                    /* rebased angles are already continuously unwrapped across turns; writing them
                     * directly preserves 0..360, 0..720, 0..-360 and never re-wraps to (-180, 180]. */
                    double yaw = local.yaw;
                    double pitch = local.pitch;
                    double roll = local.roll;

                    if (writeYaw)
                    {
                        this.yaw.insertInheriting(tick, yaw);
                    }
                    if (writePitch)
                    {
                        this.pitch.insertInheriting(tick, pitch);
                    }
                    if (writeRoll)
                    {
                        this.roll.insertInheriting(tick, roll);
                    }
                }
            }

            if (hadDistance)
            {
                this.distance.removeAll();
            }

            if (hadSchedule)
            {
                this.segments.clearSegments();
            }

            if (transformedAdditiveRef != null)
            {
                this.additiveRef.x.set(transformedAdditiveRef.x);
                this.additiveRef.y.set(transformedAdditiveRef.y);
                this.additiveRef.z.set(transformedAdditiveRef.z);
                this.additiveRef.yaw.set(transformedAdditiveRef.yaw);
                this.additiveRef.pitch.set(transformedAdditiveRef.pitch);
                this.additiveRef.roll.set(transformedAdditiveRef.roll);
            }

            this.setAnchor(newAnchorWorld);
            this.anchorEntity.set("");
            this.anchorMode.set(ANCHOR_WORLD);
            this.anchorSlot.set(0);
        }
        finally
        {
            this.postNotify(IValueListener.FLAG_UNMERGEABLE);
        }
    }

    private static boolean hasNonZeroPosition(java.util.TreeMap<Float, Rig> poses, int axis)
    {
        for (Rig rig : poses.values())
        {
            double v = axis == 0 ? rig.x : axis == 1 ? rig.y : rig.z;

            if (Math.abs(v) > 1E-7D)
            {
                return true;
            }
        }

        return false;
    }

    private static boolean hasNonZeroAngle(java.util.TreeMap<Float, Rig> poses, int axis)
    {
        for (Rig rig : poses.values())
        {
            double v = axis == 3 ? rig.yaw : axis == 4 ? rig.pitch : rig.roll;

            if (!LensCalibration.finite(v) || Math.abs(v) > 1E-7D)
            {
                return true;
            }
        }

        return false;
    }

    @Override
    protected void breakDownClip(Clip original, int offset)
    {
        /* Capture additive reference baseline BEFORE super shifts right keys and trims left keys. */
        boolean sourceAdditive = original instanceof MovableCameraClip src && src.additive.get();
        double refX = 0D, refY = 0D, refZ = 0D, refYaw = 0D, refPitch = 0D, refRoll = 0D, refFov = 0D;

        if (sourceAdditive)
        {
            MovableCameraClip src = (MovableCameraClip) original;
            boolean cr = src.additiveRef.enabled.get();

            refX = cr ? src.additiveRef.x.get() : (src.x.isEmpty() ? 0D : src.x.interpolate(0F));
            refY = cr ? src.additiveRef.y.get() : (src.y.isEmpty() ? 0D : src.y.interpolate(0F));
            refZ = cr ? src.additiveRef.z.get() : (src.z.isEmpty() ? 0D : src.z.interpolate(0F));
            refYaw = cr ? src.additiveRef.yaw.get() : (src.yaw.isEmpty() ? 0D : src.yaw.interpolate(0F));
            refPitch = cr ? src.additiveRef.pitch.get() : (src.pitch.isEmpty() ? 0D : src.pitch.interpolate(0F));
            refRoll = cr ? src.additiveRef.roll.get() : (src.roll.isEmpty() ? 0D : src.roll.interpolate(0F));
            refFov = cr ? src.additiveRef.fov.get() : (src.fov.isEmpty() ? 0D : src.fov.interpolate(0F));
        }

        super.breakDownClip(original, offset);

        if (sourceAdditive && this.additive.get())
        {
            /* Left keeps evaluating with its own channel(0) reference (unchanged). Right inherits the
             * original reference baseline so delta_right(t) = ref - ch_orig(offset + t) == delta_orig(offset + t),
             * continuous at local 0 and throughout the cut trajectory. */
            this.additiveRef.preNotify();
            this.additiveRef.x.set(refX);
            this.additiveRef.y.set(refY);
            this.additiveRef.z.set(refZ);
            this.additiveRef.yaw.set(refYaw);
            this.additiveRef.pitch.set(refPitch);
            this.additiveRef.roll.set(refRoll);
            this.additiveRef.fov.set(refFov);
            this.additiveRef.enabled.set(true);
            this.additiveRef.postNotify();
        }

        if (!(original instanceof MovableCameraClip source))
        {
            return;
        }

        java.util.List<AnchorSegment> sourceSegments = new java.util.ArrayList<>(source.segments.all());
        AnchorSegment inherited = null;

        for (AnchorSegment segment : sourceSegments)
        {
            if (segment.start.get() <= offset)
            {
                inherited = segment;
            }
        }

        /* Left side keeps only switches strictly before the cut. */
        source.segments.keepBefore(offset);

        /* Right side inherits the binding active at the cut and shifts later switches to its 0. */
        java.util.List<AnchorSegment> right = new java.util.ArrayList<>();

        if (inherited != null)
        {
            right.add(copySegment(inherited, 0F));
        }

        for (AnchorSegment segment : sourceSegments)
        {
            if (segment.start.get() > offset)
            {
                right.add(copySegment(segment, segment.start.get() - offset));
            }
        }

        this.segments.replaceSegments(right);
    }

    private static AnchorSegment copySegment(AnchorSegment source, float newStart)
    {
        AnchorSegment copy = new AnchorSegment("0");

        copy.start.set(newStart);
        copy.mode.set(source.mode.get());
        copy.entity.set(source.entity.get());
        copy.slot.set(source.slot.get());
        copy.pos.set(new Point(source.pos.get().x, source.pos.get().y, source.pos.get().z));
        copy.yaw.set(source.yaw.get());
        copy.pitch.set(source.pitch.get());
        copy.roll.set(source.roll.get());
        copy.followPitch.set(source.followPitch.get());

        return copy;
    }

    private Rig rebasedLocalPoseAt(float localTime, FrameLookup lookup, Rig newAnchorWorld)
    {
        Rig world = RigMath.compose(this.anchorWorldAt(localTime, false, lookup), this.localPoseAt(localTime));

        return RigMath.relative(newAnchorWorld, world);
    }

    /** Legacy overload (no film curves available): behaves like the film-less path above. */
    public void rebaseAnchor(ClipContext context, Rig newAnchorWorld)
    {
        this.rebaseAnchor(null, context, newAnchorWorld);
    }

    private static double valueAt(KeyframeChannel<Double> channel, float tick)
    {
        return channel.isEmpty() ? 0D : channel.interpolate(tick);
    }

    @Override
    public void shift(double dx, double dy, double dz)
    {
        /* Moving the film shifts world-anchored bindings; entity-bound bindings ride their entity
         * (which the film move shifts on its own) and must not be shifted twice. */
        if (this.anchorMode.get() == ANCHOR_WORLD)
        {
            Point p = this.anchorPos.get();

            this.anchorPos.set(new Point(p.x + dx, p.y + dy, p.z + dz));
        }

        for (AnchorSegment segment : this.segments.all())
        {
            if (segment.mode.get() == ANCHOR_WORLD)
            {
                Point p = segment.pos.get();

                segment.pos.set(new Point(p.x + dx, p.y + dy, p.z + dz));
            }
        }
    }

    @Override
    public Clip create()
    {
        return new MovableCameraClip();
    }
}
