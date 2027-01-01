package com.movablecamera.clip;

import com.movablecamera.core.LensCalibration;
import com.movablecamera.core.Rig;
import com.movablecamera.core.RigMath;
import mchorse.bbs_mod.camera.clips.CameraClip;
import mchorse.bbs_mod.camera.clips.overwrite.KeyframeClip;
import mchorse.bbs_mod.settings.values.IValueListener;
import mchorse.bbs_mod.utils.MathUtils;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.Clips;
import mchorse.bbs_mod.utils.joml.Matrices;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Adapts {@link LensCalibration} to live {@link MovableCameraClip} objects.
 *
 * <p>All external dependencies (container, character frame curves, replay tick spans, character
 * track shifter) are injected, so the complete inspect → apply → verify loop runs on a plain JVM
 * in {@code storeTest} without a game client.</p>
 */
public final class LensCalibrator
{
    /** Evaluates a character's frame at a film tick (production: replay curves; tests: lambda). */
    public interface EntityFrameAt
    {
        Rig frame(String entityId, float filmTime, boolean followPitch);
    }

    /** Shifts a film replay's tracks in time; returns true when applied. */
    public interface CharacterTimeShifter
    {
        boolean shift(String entityId, float deltaTicks);
    }

    public static final class Session
    {
        public MovableCameraClip clip;
        public Clips cameraClips;
        public EntityFrameAt entityFrames;
        public Function<String, float[]> replayTickSpan;
        public CharacterTimeShifter characterTimeShifter;
        public float cursorFilmTick;
        public boolean lensPov = true;
        public boolean flying;
        public boolean running;
        public Rig viewportPose;
    }

    public static final class ApplyResult
    {
        public final List<String> changes = new ArrayList<>();
        public LensCalibration.Verification verification = LensCalibration.Verification.notRun();
        public LensCalibration.Report afterReport;
        public boolean rejected;
        public String rejectReason = "";
    }

    private LensCalibrator()
    {}

    /** Side-effect-free world pose of the layer at local time using the injected entity frames. */
    public static Rig worldPoseAt(MovableCameraClip clip, float localTime, EntityFrameAt frames)
    {
        float filmTime = clip.tick.get() + localTime;
        MovableCameraClip.FrameLookup lookup = frameLookupAt(frames, filmTime);

        return RigMath.compose(clip.anchorWorldAt(localTime, false, lookup), clip.localPoseAt(localTime));
    }

    public static LensCalibration.Input inspectInput(Session session)
    {
        LensCalibration.Input input = new LensCalibration.Input();

        if (session == null || session.clip == null)
        {
            input.enabled = false;
            input.baseEntityBound = true;
            input.baseBindingResolved = false;

            return input;
        }

        MovableCameraClip clip = session.clip;
        Clips clips = resolveContainer(session);

        input.enabled = clip.enabled.get();
        input.additive = clip.additive.get();
        input.lensPov = session.lensPov;
        input.flying = session.flying;
        input.running = session.running;
        input.cursorFilmTick = session.cursorFilmTick;
        input.clipStartTick = clip.tick.get();
        input.clipDuration = clip.duration.get();

        int blocking = 0;
        int highestBlockingLayer = -1;

        if (clips != null)
        {
            int cursorInt = Math.max(0, Math.round(session.cursorFilmTick));

            for (Clip candidate : clips.getClips(cursorInt))
            {
                if (candidate == clip || !(candidate instanceof CameraClip) || !candidate.enabled.get())
                {
                    continue;
                }

                if (candidate instanceof KeyframeClip keyframe && keyframe.additive.get())
                {
                    continue;
                }

                float factor = candidate.envelope.factorEnabled(candidate.duration.get(), session.cursorFilmTick - candidate.tick.get());

                if (factor <= 0F)
                {
                    continue;
                }

                if (candidate.layer.get() > clip.layer.get())
                {
                    blocking += 1;
                    highestBlockingLayer = Math.max(highestBlockingLayer, candidate.layer.get());
                }
            }
        }

        input.higherOverwriteCount = blocking;
        input.highestBlockingLayer = highestBlockingLayer;

        boolean baseEntity = clip.anchorMode.get() == MovableCameraClip.ANCHOR_ENTITY;
        float referenceFilmTime = referenceFilmTime(session, clip.tick.get());

        input.baseEntityBound = baseEntity;
        input.baseBindingResolved = !baseEntity || bindingResolved(clip.anchorEntity.get(), clip.followPitch.get(), session, referenceFilmTime);

        int brokenSegments = 0;

        for (AnchorSegment segment : clip.segments.all())
        {
            if (segment.mode.get() == MovableCameraClip.ANCHOR_ENTITY
                && !bindingResolved(segment.entity.get(), segment.followPitch.get(), session, clip.tick.get() + segment.start.get()))
            {
                brokenSegments += 1;
            }
        }

        input.brokenSegmentCount = brokenSegments;

        LensCalibration.MotionSpan span = LensCalibration.motionSpan(samplePoses(clip, session.entityFrames, 33));

        input.positionSpan = span.maxTranslation;
        input.angleSpan = span.maxAngleDeg;
        input.characterOverlapRatio = characterOverlapRatio(input, clip, session);

        return input;
    }

    public static LensCalibration.Report inspect(Session session)
    {
        return LensCalibration.analyze(inspectInput(session));
    }

    /** Samples world poses uniformly over the clip duration including both endpoints. */
    public static List<Rig> samplePoses(MovableCameraClip clip, EntityFrameAt frames, int count)
    {
        List<Rig> out = new ArrayList<>();
        int n = Math.max(2, count);
        float duration = Math.max(1F, clip.duration.get());

        for (int i = 0; i < n; i++)
        {
            float localTime = duration * i / (float) (n - 1);

            out.add(worldPoseAt(clip, localTime, frames));
        }

        return out;
    }

    /**
     * Applies the selected data-level calibration items and verifies the result.
     * Invalid or unresolvable requests are rejected up front with zero partial writes.
     */
    public static ApplyResult apply(Session session, LensCalibration.Plan plan)
    {
        ApplyResult result = new ApplyResult();

        if (session == null || session.clip == null || plan == null)
        {
            return reject(result, "missing");
        }

        MovableCameraClip clip = session.clip;
        Clips clips = resolveContainer(session);

        if (clips != null && !clips.get().contains(clip))
        {
            return reject(result, "detached");
        }

        if (plan.alignAnchorPosition && (!LensCalibration.finite(plan.targetX) || !LensCalibration.finite(plan.targetY) || !LensCalibration.finite(plan.targetZ)))
        {
            return reject(result, "non_finite_target");
        }

        final int effectiveStartTick = plan.alignClipStartToCursor
            ? Math.max(0, Math.round(session.cursorFilmTick))
            : clip.tick.get();
        final float checkLocalTime = Math.max(0F, Math.min(session.cursorFilmTick - effectiveStartTick, Math.max(0F, clip.duration.get())));

        boolean bindingReadyForAlign = activeBindingFrameAvailableAt(clip, checkLocalTime, effectiveStartTick, session)
            || plan.repairBrokenBindingsToWorld;

        if (plan.alignAnchorPosition && !bindingReadyForAlign)
        {
            return reject(result, "binding_frame_unavailable");
        }

        if (plan.bakePoseAtCursor && !LensCalibration.finite(session.viewportPose))
        {
            return reject(result, "viewport_pose_unavailable");
        }

        if (plan.alignCharacterTime && !characterTimeAlignable(clip, session))
        {
            return reject(result, "character_time_unavailable");
        }

        final boolean canCheckCurveInvariant = !plan.alignAnchorPosition && !plan.bakePoseAtCursor
            && !plan.alignCharacterTime && !plan.alignClipStartToCursor && !willRepairBinding(clip, session, plan);
        final List<Rig> beforeSamples = canCheckCurveInvariant ? samplePoses(clip, session.entityFrames, 33) : null;

        final float[] appliedLocal = new float[1];

        /* Determine the final character/camera time relation FIRST: aligning character time
         * after spatial solving would make the solved offset evaluate against stale curves. */
        if (plan.alignCharacterTime)
        {
            String entityId = clip.baseEntityIdOrNull();

            if (entityId != null)
            {
                float[] span = session.replayTickSpan.apply(entityId);
                float targetStart = plan.alignClipStartToCursor ? Math.max(0, Math.round(session.cursorFilmTick)) : clip.tick.get();
                float delta = targetStart - span[0];

                if (Math.abs(delta) > 1E-4F && session.characterTimeShifter.shift(entityId, delta))
                {
                    result.changes.add("character_time");
                }
            }
        }

        clip.preNotify(IValueListener.FLAG_UNMERGEABLE);

        try
        {
            if (plan.enableLayer && !clip.enabled.get())
            {
                clip.enabled.set(true);
                result.changes.add("enable");
            }

            if (plan.disableAdditive && clip.additive.get())
            {
                clip.additive.set(false);
                result.changes.add("disable_additive");
            }

            if (plan.alignClipStartToCursor)
            {
                int targetTick = Math.max(0, Math.round(session.cursorFilmTick));

                if (clip.tick.get() != targetTick)
                {
                    clip.tick.set(targetTick);
                    result.changes.add("align_start");
                }
            }

            if (clips != null && plan.liftAboveOccluders)
            {
                int targetLayer = computeLiftTargetLayer(clips, clip);

                if (clip.layer.get() != targetLayer)
                {
                    clip.layer.set(targetLayer);
                    clips.sync();
                    result.changes.add("lift_layer");
                }
            }

            if (plan.repairBrokenBindingsToWorld)
            {
                repairBrokenBindings(clip, session, result.changes);
            }

            float writeLocalTime = referenceLocalTime(clip, session.cursorFilmTick);
            float writeFilmTime = clip.tick.get() + writeLocalTime;

            appliedLocal[0] = writeLocalTime;

            if (plan.alignAnchorPosition)
            {
                applyAnchorPosition(clip, session, plan, writeLocalTime, writeFilmTime);
                result.changes.add("anchor_position");
            }

            if (plan.bakePoseAtCursor)
            {
                /* Baking an absolute framing key is meaningful only in overwrite (non-additive) mode. */
                if (clip.additive.get())
                {
                    clip.additive.set(false);
                    result.changes.add("disable_additive");
                }

                applyBakedPose(clip, session, writeLocalTime, writeFilmTime);
                result.changes.add("bake_pose");
            }
        }
        finally
        {
            clip.postNotify(IValueListener.FLAG_UNMERGEABLE);
        }

        result.afterReport = inspect(session);

        if (plan.alignAnchorPosition)
        {
            Rig afterAnchor = anchorWorldAtLocal(clip, appliedLocal[0], session.entityFrames);

            result.verification.applicableTarget = true;
            result.verification.positionError = Math.sqrt(
                sq(afterAnchor.x - plan.targetX) + sq(afterAnchor.y - plan.targetY) + sq(afterAnchor.z - plan.targetZ)
            );
            result.verification.angleErrorDeg = 0D;
            result.verification.passed = result.verification.positionError <= LensCalibration.TARGET_POSITION_TOLERANCE;
        }
        else if (plan.bakePoseAtCursor)
        {
            Rig actual = worldPoseAt(clip, appliedLocal[0], session.entityFrames);

            result.verification = LensCalibration.verifyTarget(session.viewportPose, actual);
        }
        else if (canCheckCurveInvariant)
        {
            result.verification = LensCalibration.verifyInvariant(beforeSamples, samplePoses(clip, session.entityFrames, 33));
        }

        return result;
    }

    private static double sq(double v)
    {
        return v * v;
    }

    private static ApplyResult reject(ApplyResult result, String reason)
    {
        result.rejected = true;
        result.rejectReason = reason;

        return result;
    }

    private static Clips resolveContainer(Session session)
    {
        if (session.cameraClips != null)
        {
            return session.cameraClips;
        }

        return session.clip.getParent() instanceof Clips parentClips ? parentClips : null;
    }

    private static float referenceFilmTime(Session session, float fallback)
    {
        if (session.clip == null)
        {
            return fallback;
        }

        float min = session.clip.tick.get();
        float max = min + Math.max(1, session.clip.duration.get());

        return Math.max(min, Math.min(max, session.cursorFilmTick));
    }

    private static float referenceLocalTime(MovableCameraClip clip, float cursorFilmTick)
    {
        float local = cursorFilmTick - clip.tick.get();
        float duration = Math.max(0F, clip.duration.get());

        return Math.max(0F, Math.min(local, duration));
    }

    private static boolean bindingResolved(String entityId, boolean followPitch, Session session, float filmTime)
    {
        if (entityId == null || entityId.isEmpty())
        {
            return false;
        }

        return session.entityFrames == null || session.entityFrames.frame(entityId, filmTime, followPitch) != null;
    }

    private static double characterOverlapRatio(LensCalibration.Input input, MovableCameraClip clip, Session session)
    {
        if (!input.baseEntityBound || !input.baseBindingResolved || session.replayTickSpan == null)
        {
            return -1D;
        }

        String id = clip.anchorEntity.get();
        float[] span = id == null || id.isEmpty() ? null : session.replayTickSpan.apply(id);

        if (span == null || span.length < 2 || !Float.isFinite(span[0]) || !Float.isFinite(span[1]))
        {
            return -1D;
        }

        if (span[1] - span[0] < 1F)
        {
            return 1D;
        }

        double clipStart = clip.tick.get();
        double clipEnd = clipStart + Math.max(1, clip.duration.get());
        double overlap = Math.max(0D, Math.min(span[1], clipEnd) - Math.max(span[0], clipStart));

        return overlap / Math.max(1D, clipEnd - clipStart);
    }

    private static boolean activeBindingFrameAvailableAt(MovableCameraClip clip, float localTime, int startTick, Session session)
    {
        AnchorSegment segment = clip.segmentAt(localTime);
        int mode = segment != null ? segment.mode.get() : clip.anchorMode.get();

        if (mode != MovableCameraClip.ANCHOR_ENTITY)
        {
            return true;
        }

        String entityId = segment != null ? segment.entity.get() : clip.anchorEntity.get();
        boolean follow = segment != null ? segment.followPitch.get() : clip.followPitch.get();

        return bindingResolved(entityId, follow, session, startTick + localTime);
    }

    private static boolean willRepairBinding(MovableCameraClip clip, Session session, LensCalibration.Plan plan)
    {
        if (!plan.repairBrokenBindingsToWorld)
        {
            return false;
        }

        if (clip.anchorMode.get() == MovableCameraClip.ANCHOR_ENTITY
            && !bindingResolved(clip.anchorEntity.get(), clip.followPitch.get(), session, referenceFilmTime(session, clip.tick.get())))
        {
            return true;
        }

        for (AnchorSegment segment : clip.segments.all())
        {
            if (segment.mode.get() == MovableCameraClip.ANCHOR_ENTITY
                && !bindingResolved(segment.entity.get(), segment.followPitch.get(), session, clip.tick.get() + segment.start.get()))
            {
                return true;
            }
        }

        return false;
    }

    private static void repairBrokenBindings(MovableCameraClip clip, Session session, List<String> changes)
    {
        if (clip.anchorMode.get() == MovableCameraClip.ANCHOR_ENTITY
            && !bindingResolved(clip.anchorEntity.get(), clip.followPitch.get(), session, referenceFilmTime(session, clip.tick.get())))
        {
            clip.anchorMode.set(MovableCameraClip.ANCHOR_WORLD);
            clip.anchorEntity.set("");
            clip.anchorSlot.set(0);
            changes.add("repair_base");
        }

        int repairedSegments = 0;

        for (AnchorSegment segment : clip.segments.all())
        {
            if (segment.mode.get() == MovableCameraClip.ANCHOR_ENTITY
                && !bindingResolved(segment.entity.get(), segment.followPitch.get(), session, clip.tick.get() + segment.start.get()))
            {
                segment.mode.set(MovableCameraClip.ANCHOR_WORLD);
                segment.entity.set("");
                segment.slot.set(0);
                repairedSegments += 1;
            }
        }

        if (repairedSegments > 0)
        {
            changes.add("repair_segments");
        }
    }

    private static void applyAnchorPosition(MovableCameraClip clip, Session session, LensCalibration.Plan plan, float localTime, float filmTime)
    {
        AnchorSegment segment = clip.segmentAt(localTime);
        int mode = segment != null ? segment.mode.get() : clip.anchorMode.get();
        Rig oldAnchor = clip.anchorWorldAt(localTime, false, frameLookupAt(session.entityFrames, filmTime));
        Rig targetWorld = new Rig(plan.targetX, plan.targetY, plan.targetZ, oldAnchor.yaw, oldAnchor.pitch, oldAnchor.roll);

        if (mode == MovableCameraClip.ANCHOR_ENTITY)
        {
            String entityId = segment != null ? segment.entity.get() : clip.anchorEntity.get();
            boolean follow = segment != null ? segment.followPitch.get() : clip.followPitch.get();
            Rig reference = session.entityFrames.frame(entityId, filmTime, follow);

            writeOffset(clip, segment, RigMath.relative(reference, targetWorld));
        }
        else
        {
            writeOffset(clip, segment, targetWorld);
        }
    }

    private static void applyBakedPose(MovableCameraClip clip, Session session, float localTime, float filmTime)
    {
        Rig anchor = anchorWorldAtLocal(clip, localTime, session.entityFrames);
        Rig local = RigMath.relative(anchor, session.viewportPose);
        double px = local.x;
        double py = local.y;
        double pz = local.z;

        if (!clip.distance.isEmpty())
        {
            double distance = clip.distance.interpolate(localTime);

            if (distance != 0D)
            {
                Vector3f rotation = Matrices.rotation(MathUtils.toRad((float) local.pitch), MathUtils.toRad((float) (-local.yaw - 180)));

                px -= rotation.x * distance;
                py -= rotation.y * distance;
                pz -= rotation.z * distance;
            }
        }

        clip.x.insertInheriting(localTime, px);
        clip.y.insertInheriting(localTime, py);
        clip.z.insertInheriting(localTime, pz);

        double nearYaw = clip.yaw.isEmpty() ? local.yaw : clip.yaw.interpolate(localTime);
        double nearRoll = clip.roll.isEmpty() ? local.roll : clip.roll.interpolate(localTime);

        clip.yaw.insertInheriting(localTime, LensCalibration.unwrapAngleNear(local.yaw, nearYaw));
        clip.pitch.insertInheriting(localTime, local.pitch);
        clip.roll.insertInheriting(localTime, LensCalibration.unwrapAngleNear(local.roll, nearRoll));
    }

    private static void writeOffset(MovableCameraClip clip, AnchorSegment segment, Rig offset)
    {
        if (segment != null)
        {
            segment.setOffset(offset);
        }
        else
        {
            clip.setBaseOffset(offset);
        }
    }

    private static MovableCameraClip.FrameLookup frameLookupAt(EntityFrameAt frames, float filmTime)
    {
        return frames == null ? null : (id, followPitch) -> frames.frame(id, filmTime, followPitch);
    }

    private static Rig anchorWorldAtLocal(MovableCameraClip clip, float localTime, EntityFrameAt frames)
    {
        float filmTime = clip.tick.get() + localTime;

        return clip.anchorWorldAt(localTime, false, frameLookupAt(frames, filmTime));
    }

    /** Current layer when already above every overlapping non-additive camera layer, else the lowest layer above them. */
    public static int computeLiftTargetLayer(Clips clips, MovableCameraClip clip)
    {
        int topOverlapping = -1;
        float a1 = clip.tick.get();
        float a2 = a1 + Math.max(1, clip.duration.get());

        for (Clip other : clips.get())
        {
            if (other == clip || !(other instanceof CameraClip) || !other.enabled.get())
            {
                continue;
            }

            if (other instanceof KeyframeClip keyframe && keyframe.additive.get())
            {
                continue;
            }

            float b1 = other.tick.get();
            float b2 = b1 + Math.max(1, other.duration.get());

            if (a1 < b2 && b1 < a2)
            {
                topOverlapping = Math.max(topOverlapping, other.layer.get());
            }
        }

        return clip.layer.get() > topOverlapping ? clip.layer.get() : topOverlapping + 1;
    }

    private static boolean characterTimeAlignable(MovableCameraClip clip, Session session)
    {
        String entityId = clip.baseEntityIdOrNull();

        return entityId != null && session.replayTickSpan != null && session.characterTimeShifter != null
            && session.replayTickSpan.apply(entityId) != null;
    }
}
