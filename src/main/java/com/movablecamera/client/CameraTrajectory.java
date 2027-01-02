package com.movablecamera.client;

import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.OverlayMath;
import com.movablecamera.core.Rig;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.utils.Area;
import mchorse.bbs_mod.utils.keyframes.KeyframeChannel;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;

import java.util.TreeSet;

/**
 * Draws the selected movable camera layer's full world trajectory in the preview viewport: the
 * sampled path coloured past/future around the cursor, a marker on every keyframe tick, distinct
 * start (green) and end (red) markers and the camera's position at the current cursor tick.
 *
 * <p>Everything is re-evaluated from the live clip data every frame ({@link MovableCameraClip#cameraWorldAt}),
 * so moving/rotating the layer, editing keys, adding a binding switch or dragging the gizmo updates
 * the trajectory immediately. Reuses {@link WorldOverlayDraw} for the 3D rendering.</p>
 */
public final class CameraTrajectory
{
    private static final float[] PAST = {0.36F, 0.55F, 0.75F};
    private static final float[] FUTURE = {0.20F, 0.86F, 1.00F};
    private static final float[] START = {0.30F, 1.00F, 0.45F};
    private static final float[] END = {1.00F, 0.34F, 0.28F};
    private static final float[] KEY = {1.00F, 0.90F, 0.35F};
    private static final float[] CURRENT = {1.00F, 0.42F, 0.95F};

    /* Static trajectory cache: the sampled path only changes when the clip/film data changes.
     * Cursor-only changes evaluate a single fresh pose instead of rebuilding the whole path. */
    private static Film cachedFilm;
    private static MovableCameraClip cachedClip;
    private static long cachedSignature;
    private static com.movablecamera.clip.CameraPipelineSnapshot cachedSnapshot;
    private static mchorse.bbs_mod.utils.clips.Clip cachedSelfCopy;
    private static java.util.List<Float> cachedPathTimes;
    private static TreeSet<Float> cachedKeyTicks;
    private static java.util.Map<Float, Rig> cachedPoses;
    private static AnchorGizmo.Draft cachedDraft;

    private CameraTrajectory()
    {}

    /** Drops the cached snapshot/samples (called on film edit transactions and preset commits). */
    public static void invalidate()
    {
        cachedFilm = null;
        cachedClip = null;
        cachedSnapshot = null;
        cachedSelfCopy = null;
        cachedPathTimes = null;
        cachedKeyTicks = null;
        cachedPoses = null;
        cachedDraft = null;
    }

    private static long signature(UIFilmPanel panel, Film film, MovableCameraClip clip, int duration)
    {
        long h = 1469598103934665603L;
        h = mix(h, System.identityHashCode(film));
        h = mix(h, System.identityHashCode(clip));
        h = mix(h, clip.tick.get());
        h = mix(h, clip.layer.get());
        h = mix(h, duration);
        h = mix(h, Double.doubleToLongBits(clip.anchorYaw.get()));
        h = mix(h, Double.doubleToLongBits(clip.anchorPitch.get()));
        h = mix(h, Double.doubleToLongBits(clip.anchorRoll.get()));
        h = mix(h, Double.doubleToLongBits(clip.anchorPos.get().x));
        h = mix(h, Double.doubleToLongBits(clip.anchorPos.get().y));
        h = mix(h, Double.doubleToLongBits(clip.anchorPos.get().z));
        h = mix(h, clip.anchorMode.get());
        h = mix(h, clip.followPitch.get() ? 1 : 0);
        h = mix(h, clip.additive.get() ? 1 : 0);
        h = mix(h, clip.enabled.get() ? 1 : 0);
        h = mix(h, clip.segments.all().size());
        h = mix(h, film.camera.get().size());
        for (mchorse.bbs_mod.utils.clips.Clip c : film.camera.get())
        {
            h = mix(h, System.identityHashCode(c));
            h = mix(h, c.tick.get());
            h = mix(h, c.layer.get());
            h = mix(h, c.duration.get());
            h = mix(h, c.enabled.get() ? 1 : 0);
            if (c instanceof mchorse.bbs_mod.camera.clips.overwrite.KeyframeClip cc)
            {
                h = mix(h, cc.additive.get() ? 1 : 0);
            }
        }
        for (KeyframeChannel<Double> ch : new KeyframeChannel[] {clip.x, clip.y, clip.z, clip.yaw, clip.pitch, clip.roll, clip.fov, clip.distance})
        {
            int n = ch.getKeyframes().size();
            h = mix(h, n);
            for (int i = 0; i < n; i++)
            {
                h = mix(h, Float.floatToIntBits(ch.getKeyframes().get(i).getTick()));
                Object v = ch.getKeyframes().get(i).getValue();
                h = mix(h, v instanceof Number ? Double.doubleToLongBits(((Number) v).doubleValue()) : 0L);
            }
        }
        return h;
    }

    private static long mix(long h, long v)
    {
        return (h ^ v) * 1099511628211L;
    }

    public static void render(WorldRenderContext context, UIFilmPanel panel, MovableCameraClip clip, float cursorTick)
    {
        if (panel == null || !AnchorGizmo.previewOverlaysAllowed(panel.getController(), panel))
        {
            return;
        }

        Film film = panel.getData();

        if (film == null || clip == null || !OverlayMath.showPath(true, clip.showPath.get()))
        {
            return;
        }

        int duration = clip.duration.get();

        if (duration <= 0)
        {
            return;
        }

        float current = clamp(cursorTick - clip.tick.get(), 0F, duration);
        Area viewport = panel.preview.getViewport();
        WorldOverlayDraw.Batch batch = new WorldOverlayDraw.Batch(context, viewport, panel.getCamera());

        try
        {
            long sig = signature(panel, film, clip, duration);
            AnchorGizmo.Draft draft = AnchorGizmo.draftFor(clip);
            boolean cacheHit = cachedFilm == film && cachedClip == clip && cachedSignature == sig && cachedDraft == draft
                && cachedSnapshot != null && cachedSelfCopy != null && cachedCheck(cachedSelfCopy, clip);

            if (!cacheHit)
            {
                invalidate();

                /* One sample per tick; very long shots capped at 240 samples. All path samples are
                 * evaluated once here on an isolated deep-copied pipeline snapshot. */
                float step = Math.max(1F, duration / (draft == null ? 240F : 96F));
                java.util.List<Float> pathTimes = new java.util.ArrayList<>();

                pathTimes.add(0F);

                for (float t = step; ; t += step)
                {
                    float sampleT = Math.min(t, duration);

                    pathTimes.add(sampleT);

                    if (sampleT >= duration)
                    {
                        break;
                    }
                }

                TreeSet<Float> keyTicks = new TreeSet<>();

                collect(keyTicks, clip.x);
                collect(keyTicks, clip.y);
                collect(keyTicks, clip.z);
                collect(keyTicks, clip.yaw);
                collect(keyTicks, clip.pitch);
                collect(keyTicks, clip.roll);
                collect(keyTicks, clip.fov);
                collect(keyTicks, clip.distance);

                // Thin only the markers actually drawn. Dense keys need not all be passed
                // through the full camera pipeline on every frame of a drag.
                if (keyTicks.size() > 32)
                {
                    int stride = (int) Math.ceil(keyTicks.size() / 24D), index = 0;
                    var it = keyTicks.iterator();
                    while (it.hasNext())
                    {
                        float tick = it.next();
                        if (index++ % stride != 0 && tick > 0 && tick < duration) it.remove();
                    }
                }
                TreeSet<Float> allTimes = new TreeSet<>(pathTimes);
                for (var segment : clip.segments.all())
                {
                    float tick = segment.start.get();
                    if (tick > 0F && tick < duration) allTimes.add(tick);
                }

                for (float tick : keyTicks)
                {
                    if (tick >= 0F && tick <= duration)
                    {
                        allTimes.add(tick);
                    }
                }

                allTimes.add(0F);
                allTimes.add((float) duration);

                com.movablecamera.clip.CameraPipelineSnapshot snapshot =
                    new com.movablecamera.clip.CameraPipelineSnapshot(film.camera, film.camera.getFactory());
                mchorse.bbs_mod.utils.clips.Clip selfCopy = snapshot.copyOf(clip);
                if (draft != null && selfCopy instanceof MovableCameraClip copy && copy != clip) draft.applyToCopy(copy);
                java.util.Map<Float, Rig> poses = new java.util.HashMap<>();

                for (Float tObj : allTimes)
                {
                    float localT = tObj;
                    float[] tf = com.movablecamera.clip.CameraPipelineSnapshot.ticksAndFraction(clip.tick.get(), duration, localT);
                    float filmTime = clip.tick.get() + localT;
                    mchorse.bbs_mod.camera.data.Position pos = snapshot.evaluate(
                        (int) tf[0], tf[1], null, MovableCameraClip.curveFrames(film, filmTime), clip.layer.get(), selfCopy);

                    poses.put(localT, MovableCameraClip.poseOf(pos));
                }

                cachedFilm = film;
                cachedClip = clip;
                cachedSignature = sig;
                cachedSnapshot = snapshot;
                cachedSelfCopy = selfCopy;
                cachedPathTimes = new java.util.ArrayList<>(allTimes);
                cachedKeyTicks = keyTicks;
                cachedPoses = poses;
                cachedDraft = draft;
            }

            java.util.List<Float> pathTimes = cachedPathTimes;
            TreeSet<Float> keyTicks = cachedKeyTicks;
            java.util.Map<Float, Rig> poses = cachedPoses;

            /* Cursor-only change: one fresh evaluation instead of rebuilding the path cache. */
            Rig now = poses.get(current);
            if (now == null)
            {
                float[] tf = com.movablecamera.clip.CameraPipelineSnapshot.ticksAndFraction(clip.tick.get(), duration, current);
                float filmTime = clip.tick.get() + current;
                mchorse.bbs_mod.camera.data.Position pos = cachedSnapshot.evaluate(
                    (int) tf[0], tf[1], null, MovableCameraClip.curveFrames(film, filmTime), clip.layer.get(), cachedSelfCopy);
                now = MovableCameraClip.poseOf(pos);
            }

            /* Sampled curve evaluated through the film camera pipeline (lower layers, additive,
             * envelope) so the drawn path matches actual playback. Past/future split at cursor. */
            Rig previous = poses.get(0F);
            float previousT = 0F;

            for (int i = 1; i < pathTimes.size(); i++)
            {
                float sampleT = pathTimes.get(i);
                Rig sample = poses.get(sampleT);
                float[] color = previousT < current ? PAST : FUTURE;

                if (previousT < current && current < sampleT)
                {
                    batch.line(previous.x, previous.y, previous.z, now.x, now.y, now.z, 2.6F, PAST[0], PAST[1], PAST[2], 0.95F);
                    batch.line(now.x, now.y, now.z, sample.x, sample.y, sample.z, 2.6F, FUTURE[0], FUTURE[1], FUTURE[2], 0.95F);
                }
                else batch.line(previous.x, previous.y, previous.z, sample.x, sample.y, sample.z, 2.6F, color[0], color[1], color[2], 0.95F);

                previous = sample;
                previousT = sampleT;
            }

            /* Keyframe markers: start/end take priority; dense ordinary keys are thinned, never
             * deleted from the actual data. */
            for (float tick : keyTicks)
            {
                boolean isEndpoint = tick <= 0F || tick >= duration;

                if (tick < 0F || tick > duration)
                {
                    continue;
                }

                Rig pose = poses.get(tick);

                batch.box(pose.x, pose.y, pose.z, isEndpoint ? 6F : 5F, KEY[0], KEY[1], KEY[2], 1F);
            }

            /* Start and end of the shot. */
            Rig start = poses.get(0F);

            batch.box(start.x, start.y, start.z, 9F, START[0], START[1], START[2], 1F);

            Rig end = poses.get((float) duration);

            batch.box(end.x, end.y, end.z, 9F, END[0], END[1], END[2], 1F);

            /* Camera position at the cursor tick. */
            batch.box(now.x, now.y, now.z, 11F, CURRENT[0], CURRENT[1], CURRENT[2], 1F);

            /* In orbit/free inspection views the viewport is not looking through the film camera, so
             * draw its look direction and up/right ticks so the shot's heading is visible at a glance. */
            if (panel.getController().getPovMode() != mchorse.bbs_mod.ui.film.controller.UIFilmController.CAMERA_MODE_CAMERA)
            {
                com.movablecamera.core.Vec3 forward = com.movablecamera.core.RigMath.vector(now, new com.movablecamera.core.Vec3(0D, 0D, -1D));
                com.movablecamera.core.Vec3 right = com.movablecamera.core.RigMath.vector(now, new com.movablecamera.core.Vec3(1D, 0D, 0D));
                com.movablecamera.core.Vec3 up = com.movablecamera.core.RigMath.vector(now, new com.movablecamera.core.Vec3(0D, 1D, 0D));
                double fx = now.x + forward.x * 2.2D;
                double fy = now.y + forward.y * 2.2D;
                double fz = now.z + forward.z * 2.2D;

                batch.line(now.x, now.y, now.z, fx, fy, fz, 2.8F, 1.0F, 0.72F, 0.2F, 0.95F);
                batch.line(now.x - right.x * 0.6D, now.y - right.y * 0.6D, now.z - right.z * 0.6D,
                    now.x + right.x * 0.6D, now.y + right.y * 0.6D, now.z + right.z * 0.6D, 2F, 0.5F, 0.85F, 1F, 0.85F);
                batch.line(now.x - up.x * 0.6D, now.y - up.y * 0.6D, now.z - up.z * 0.6D,
                    now.x + up.x * 0.6D, now.y + up.y * 0.6D, now.z + up.z * 0.6D, 2F, 0.5F, 1F, 0.55F, 0.85F);
            }
        }
        catch (RuntimeException e)
        {
            MovableCameraClientAddon.LOGGER.error("Trajectory render failed", e);
        }
        finally
        {
            batch.finish();
        }
    }

    private static boolean cachedCheck(mchorse.bbs_mod.utils.clips.Clip selfCopy, MovableCameraClip clip)
    {
        return selfCopy instanceof MovableCameraClip copy && copy != clip;
    }

    private static void collect(TreeSet<Float> ticks, KeyframeChannel<Double> channel)
    {
        for (int i = 0; i < channel.getKeyframes().size(); i++)
        {
            ticks.add(channel.getKeyframes().get(i).getTick());
        }
    }

    private static float clamp(float value, float min, float max)
    {
        return value < min ? min : Math.min(value, max);
    }
}
