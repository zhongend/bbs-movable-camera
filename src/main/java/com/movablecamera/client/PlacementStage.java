package com.movablecamera.client;

import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.PlacementMath;
import com.movablecamera.core.Rig;
import com.movablecamera.core.RigMath;
import com.movablecamera.core.Vec3;
import com.movablecamera.preset.MovableCameraSettings;
import com.movablecamera.preset.PresetEntry;
import com.movablecamera.preset.PresetKind;
import com.movablecamera.preset.PresetPrecheck;
import com.movablecamera.preset.ScenePresets;
import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.BBSSettings;
import mchorse.bbs_mod.camera.Camera;
import mchorse.bbs_mod.camera.controller.ICameraController;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.film.BaseFilmController;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.dashboard.UIDashboard;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.utils.Area;
import mchorse.bbs_mod.ui.utils.icons.Icon;
import mchorse.bbs_mod.ui.utils.icons.Icons;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import org.joml.Vector2d;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Non-committal Cities: Skylines-style placement stage for loading a preset.
 *
 * <p>Before confirmation the target film is <b>never</b> touched: bundled characters are rendered
 * from a detached temporary {@link Film} through a {@link StageFilmController} registered on BBS's
 * {@code Films} (with {@code getActors() == null} so server actors are never driven and client actions
 * are skipped), while cameras are drawn as trajectory paths and heading markers. A group translation
 * gizmo moves every preview character and camera by the exact same delta. Clicking Confirm applies the
 * snapshot once through {@link PresetUi#applyWithOptions}; Cancel simply removes the preview.</p>
 */
public final class PlacementStage
{
    private static final double[][] COLORS = {
        {0.20, 0.85, 1.00},
        {1.00, 0.62, 0.20},
        {0.95, 0.42, 0.92},
        {0.40, 1.00, 0.55},
        {0.95, 0.90, 0.35}
    };

    private static PlacementStage current;

    public static PlacementStage get()
    {
        return current;
    }

    public static boolean isActive()
    {
        return current != null && !current.closed;
    }

    public static boolean isActiveFor(UIFilmPanel panel)
    {
        return isActive() && current.filmPanel == panel;
    }

    public final PresetEntry entry;
    public final UIFilmPanel filmPanel;
    public final Film targetFilm;
    public final Film previewFilm;
    public final String stageFilmId;
    public final Vec3 initialPlacement;
    public final int baseTick;
    public final String targetEntityId;
    public final UIDashboard ownerDashboard;

    public Vec3 placement;
    public boolean autoPlayOnConfirm = true;
    private boolean calibrateAfterConfirm;
    public Vec3 initialGroupCenter = new Vec3(0D, 0D, 0D);

    public double orbitYaw;
    public double orbitPitch;
    public double orbitDistance;
    public double viewCenterX;
    public double viewCenterY;
    public double viewCenterZ;

    public boolean previewPlaying = true;
    public float previewFilmTime;

    private final StageFilmController stageController;
    private final StageCameraController cameraController;

    /* Drag state: dragMode 0 none, 1..3 = X/Y/Z axes, 4 = XZ ground plane. */
    public int dragMode;
    public int viewDragMode;
    public int hoverMode;

    private double dragStartParam;
    private Vec3 dragStartHit;
    private Vec3 dragBasePlacement;
    private Vec3 dragAxisOrigin;
    private int lastMouseX;
    private int lastMouseY;
    private long lastFrameNanos;
    private boolean closed;
    private boolean topDownView;
    public UIElement hudCard;

    private PlacementStage(UIFilmPanel filmPanel, PresetEntry entry, String targetEntityId, Vec3 placementOverride)
    {
        this.filmPanel = filmPanel;
        this.targetFilm = filmPanel.getData();
        this.entry = entry.copy();
        this.targetEntityId = targetEntityId == null ? "" : targetEntityId;
        this.initialPlacement = placementOverride != null ? placementOverride : PresetUi.defaultPlacement(filmPanel, this.entry);
        this.placement = this.initialPlacement;
        this.autoPlayOnConfirm = MovableCameraSettings.autoPlay();
        this.baseTick = Math.max(0, filmPanel.getCursor());
        this.previewFilmTime = this.baseTick;
        this.ownerDashboard = this.filmPanel.dashboard;

        this.stageFilmId = "movablecamera_stage_" + Long.toHexString(System.nanoTime());
        this.previewFilm = new Film();
        this.previewFilm.setId(this.stageFilmId);

        this.buildPreviewContent();

        this.stageController = new StageFilmController(this.previewFilm, this);
        this.cameraController = new StageCameraController(this);
        this.lastFrameNanos = System.nanoTime();

        Position view = new Position(filmPanel.getWorldCamera());

        this.orbitYaw = view.angle.yaw;
        this.orbitPitch = MovableCameraSettings.birdEyePitch();
        fitViewInternal();
    }

    public void setCalibrateAfterConfirm(boolean value)
    {
        this.calibrateAfterConfirm = value;
    }

    /** Starts a placement session with default placement. */
    public static PlacementStage start(UIFilmPanel filmPanel, PresetEntry entry, String targetEntityId)
    {
        return start(filmPanel, entry, targetEntityId, null);
    }

    /** Starts a placement session; optional placementOverride seeds the gizmo's starting position. */
    public static PlacementStage start(UIFilmPanel filmPanel, PresetEntry entry, String targetEntityId, Vec3 placementOverride)
    {
        if (isActive())
        {
            current.cancel(false);
        }

        if (filmPanel == null || filmPanel.getData() == null)
        {
            throw new IllegalStateException(MCKeys.BROWSE_NO_FILM.get());
        }

        if (MinecraftClient.getInstance().world == null)
        {
            throw new IllegalStateException(MCKeys.PLACE_NO_WORLD.get());
        }

        PresetPrecheck.Result pre = PresetPrecheck.check(entry);

        if (entry == null || pre.blockingWithoutFilmTarget())
        {
            throw new IllegalStateException(MCKeys.PRECHECK_SLOT_ERROR.get());
        }

        PlacementStage stage = new PlacementStage(filmPanel, entry, targetEntityId, placementOverride);

        current = stage;

        if (filmPanel.isRunning())
        {
            filmPanel.togglePlayback();
        }

        filmPanel.setFlight(false);

        BBSModClient.getFilms().add(stage.stageController);
        BBSModClient.getCameraController().add(stage.cameraController);

        PresetUi.notify(filmPanel.getContext(), false, MCKeys.PLACE_ENTERED_MSG.get());

        return stage;
    }

    public static void cancelCurrent(boolean notifyUser)
    {
        if (isActive())
        {
            current.cancel(notifyUser);
        }
    }

    private void buildPreviewContent()
    {
        List<mchorse.bbs_mod.data.types.MapType> replayMaps = ScenePresets.prepareReplays(this.entry.payload, this.initialPlacement, this.baseTick);
        List<String> previewIds = new ArrayList<>();

        for (mchorse.bbs_mod.data.types.MapType data : replayMaps)
        {
            Replay replay = this.previewFilm.replays.addReplay();

            replay.fromData(data);

            String category = replay.category.get();

            if (category != null && !category.isEmpty())
            {
                this.previewFilm.replayCategories.ensure(category);
            }

            previewIds.add(replay.getId());
        }

        mchorse.bbs_mod.utils.factory.IFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> factory =
            BBSMod.getFactoryCameraClips();
        Vec3 p = this.initialPlacement;

        if (this.entry.kind == PresetKind.CAMERA && this.entry.payload.has("camera", mchorse.bbs_mod.data.types.BaseType.TYPE_MAP))
        {
            ScenePresets.applyCameraTo(factory, this.entry.payload.getMap("camera"), this.previewFilm.camera, p, this.baseTick, this.targetEntityId);
        }
        else if (this.entry.payload.has("cameras", mchorse.bbs_mod.data.types.BaseType.TYPE_LIST))
        {
            for (mchorse.bbs_mod.data.types.BaseType type : this.entry.payload.getList("cameras"))
            {
                if (!type.isMap() || !type.asMap().has("clip", mchorse.bbs_mod.data.types.BaseType.TYPE_MAP))
                {
                    continue;
                }

                mchorse.bbs_mod.data.types.MapType camEntry = type.asMap();
                int cameraTick = this.baseTick + camEntry.getInt("offset_tick", 0);

                ScenePresets.applySceneCameraTo(factory, camEntry.getMap("clip"), camEntry.getInt("bind", -1), previewIds, this.previewFilm.camera, p, cameraTick);
            }
        }

        computeInitialGroupCenter();
    }

    private void computeInitialGroupCenter()
    {
        List<Vec3> samples = new ArrayList<>();

        for (Replay replay : this.previewFilm.replays.getList())
        {
            for (int i = 0; i < 4; i++)
            {
                float t = this.baseTick + i * Math.max(1, this.entry.duration()) / 3F;

                samples.add(new Vec3(replay.keyframes.x.interpolate(t), replay.keyframes.y.interpolate(t), replay.keyframes.z.interpolate(t)));
            }
        }

        for (mchorse.bbs_mod.utils.clips.Clip clip : this.previewFilm.camera.get())
        {
            if (clip instanceof MovableCameraClip mc)
            {
                float dur = mc.duration.get();

                for (int i = 0; i < 6; i++)
                {
                    Rig w = mc.cameraWorldAt(dur * i / 5F, this.previewFilm);

                    samples.add(new Vec3(w.x, w.y, w.z));
                }
            }
        }

        Vec3 center = new Vec3(this.initialPlacement.x, this.initialPlacement.y, this.initialPlacement.z);

        if (!samples.isEmpty())
        {
            double sx = 0D, sy = 0D, sz = 0D;

            for (Vec3 v : samples)
            {
                sx += v.x;
                sy += v.y;
                sz += v.z;
            }

            center = new Vec3(sx / samples.size(), sy / samples.size(), sz / samples.size());
        }

        this.initialGroupCenter = center;
        this.viewCenterX = center.x;
        this.viewCenterY = center.y;
        this.viewCenterZ = center.z;
    }

    /** Recompute only bounding radius for current preview content to fit view. */
    private double estimateRadiusAround(Vec3 center)
    {
        List<Vec3> points = new ArrayList<>();
        float span = Math.max(1, this.entry.duration());

        for (Replay replay : this.previewFilm.replays.getList())
        {
            points.add(new Vec3(replay.keyframes.x.interpolate(this.baseTick), replay.keyframes.y.interpolate(this.baseTick), replay.keyframes.z.interpolate(this.baseTick)));
            points.add(new Vec3(replay.keyframes.x.interpolate(this.baseTick + span), replay.keyframes.y.interpolate(this.baseTick + span), replay.keyframes.z.interpolate(this.baseTick + span)));
        }

        for (mchorse.bbs_mod.utils.clips.Clip clip : this.previewFilm.camera.get())
        {
            if (clip instanceof MovableCameraClip mc)
            {
                for (int i = 0; i <= 6; i++)
                {
                    Rig w = mc.cameraWorldAt(mc.duration.get() * i / 6F, this.previewFilm);

                    points.add(new Vec3(w.x, w.y, w.z));
                }
            }
        }

        return PlacementMath.horizontalRadius(points, center);
    }

    public Vec3 groupDelta()
    {
        return new Vec3(
            this.placement.x - this.initialPlacement.x,
            this.placement.y - this.initialPlacement.y,
            this.placement.z - this.initialPlacement.z
        );
    }

    public Vec3 gizmoOrigin()
    {
        Vec3 d = groupDelta();

        return new Vec3(this.initialGroupCenter.x + d.x, this.initialGroupCenter.y + d.y, this.initialGroupCenter.z + d.z);
    }

    public void setPlacement(double x, double y, double z)
    {
        if (finite(x) && finite(y) && finite(z))
        {
            this.placement = new Vec3(x, y, z);
        }
    }

    private static boolean finite(double v)
    {
        return !Double.isNaN(v) && !Double.isInfinite(v);
    }

    public void placeFromPlayer()
    {
        MinecraftClient mc = MinecraftClient.getInstance();

        if (mc.player != null)
        {
            this.placement = new Vec3(mc.player.getX(), mc.player.getY(), mc.player.getZ());
        }
    }

    public void placeAheadOfView()
    {
        double distance = MovableCameraSettings.placeDistance();
        Rig orientation = new Rig(0D, 0D, 0D, this.orbitYaw, 0D, 0D);
        Vec3 fwd = RigMath.vector(orientation, new Vec3(0D, 0D, -1D));
        double horiz = Math.max(1E-6D, Math.hypot(fwd.x, fwd.z));
        double x = this.viewCenterX + fwd.x / horiz * distance;
        double z = this.viewCenterZ + fwd.z / horiz * distance;

        this.placement = new Vec3(x, this.placement.y, z);
        snapPlacementToGround();
    }

    public void snapPlacementToGround()
    {
        MinecraftClient mc = MinecraftClient.getInstance();
        World world = mc.world;

        if (world == null || mc.player == null)
        {
            return;
        }

        double x = this.placement.x;
        double z = this.placement.z;
        double top = Math.max(this.placement.y + 64D, world.getTopY() + 2D);
        Vec3d start = new Vec3d(x, top, z);
        Vec3d end = new Vec3d(x, top - 256D, z);

        BlockHitResult hit = world.raycast(new RaycastContext(start, end, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, mc.player));

        if (hit != null && hit.getType() != net.minecraft.util.hit.HitResult.Type.MISS)
        {
            this.placement = new Vec3(x, hit.getPos().y, z);
        }
    }

    public void resetPlacement()
    {
        this.placement = this.initialPlacement;
    }

    public void fitView()
    {
        this.topDownView = false;
        fitViewInternal();
    }

    private void fitViewInternal()
    {
        this.viewCenterX = this.gizmoOrigin().x;
        this.viewCenterY = this.gizmoOrigin().y;
        this.viewCenterZ = this.gizmoOrigin().z;
        this.orbitPitch = MovableCameraSettings.birdEyePitch();
        this.orbitDistance = PlacementMath.birdEyeDistance(estimateRadiusAround(this.gizmoOrigin()), MovableCameraSettings.birdEyeDistanceScale());
    }

    public void toggleTopDown()
    {
        this.topDownView = !this.topDownView;
        this.orbitPitch = this.topDownView ? 86D : MovableCameraSettings.birdEyePitch();
    }

    public void centerViewOnGroup()
    {
        Vec3 g = this.gizmoOrigin();

        this.viewCenterX = g.x;
        this.viewCenterY = g.y;
        this.viewCenterZ = g.z;
    }

    public float previewEndTime()
    {
        float end = this.baseTick + Math.max(20, this.entry.duration());

        for (Replay replay : this.previewFilm.replays.getList())
        {
            end = Math.max(end, replay.getLastKeyframeTick() + 1F);
        }

        for (mchorse.bbs_mod.utils.clips.Clip clip : this.previewFilm.camera.get())
        {
            end = Math.max(end, clip.tick.get() + clip.duration.get());
        }

        return end;
    }

    public void cancel(boolean notifyUser)
    {
        if (this.closed)
        {
            return;
        }

        this.closed = true;
        cleanupStageObjects();

        if (notifyUser)
        {
            PresetUi.notify(this.filmPanel.getContext(), false, MCKeys.PLACE_CANCELLED_MSG.get());
        }
    }

    public boolean confirm(boolean openCalibration)
    {
        if (this.closed)
        {
            return false;
        }

        PresetEntry snapshot = this.entry.copy();
        UIFilmPanel panel = this.filmPanel;
        Vec3 finalPlacement = this.placement;
        int tick = this.baseTick;
        String targetId = this.targetEntityId;

        this.closed = true;
        cleanupStageObjects();

        try
        {
            PresetUi.ApplyOptions options = new PresetUi.ApplyOptions();

            options.placement = finalPlacement;
            options.tick = tick;
            options.targetEntityId = targetId;
            options.autoPlay = this.autoPlayOnConfirm;
            options.switchToCameraPov = true;

            PresetUi.ApplyOutcome outcome = PresetUi.applyWithOptions(panel, snapshot, options);

            MovableCameraStore.get().touch(snapshot.id);

            String summary = PresetUi.formatApplySummary(snapshot, outcome);

            PresetUi.notify(panel.getContext(), false, summary);

            if ((openCalibration || this.calibrateAfterConfirm) && outcome.mainClip != null)
            {
                UIContext context = panel.getContext();

                if (context != null)
                {
                    mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay.addOverlay(
                        context, new UICalibrationOverlay(panel, outcome.mainClip), 580, 0.86F
                    );
                }
            }

            return true;
        }
        catch (Exception e)
        {
            MovableCameraClientAddon.LOGGER.error("Placement confirm failed for preset {}: {}", snapshot.id, e.toString(), e);

            String reason = MCKeys.BROWSE_APPLY_FAILED.get() + ": " + PresetUi.errorText(e);

            PresetUi.notify(panel.getContext(), true, reason);

            return false;
        }
    }

    private void cleanupStageObjects()
    {
        BBSModClient.getFilms().remove(this.stageFilmId);
        BBSModClient.getCameraController().remove(this.cameraController);
        this.dragMode = 0;
        this.viewDragMode = 0;
        this.hoverMode = 0;
    }

    /* ------------------------------------------------------------ per-frame update */

    public void update(UIContext context, Area viewport)
    {
        if (this.closed)
        {
            return;
        }

        /* Safety: closing the dashboard screen, switching films or unloading the world cancels cleanly. */
        if (this.ownerDashboard != null && mchorse.bbs_mod.ui.framework.UIScreen.getCurrentMenu() != this.ownerDashboard)
        {
            this.cancel(false);

            return;
        }

        if (this.filmPanel.getData() != this.targetFilm || MinecraftClient.getInstance().world == null)
        {
            this.cancel(false);

            return;
        }

        long now = System.nanoTime();
        float dt = Math.min(0.1F, Math.max(0F, (now - this.lastFrameNanos) / 1E9F));

        this.lastFrameNanos = now;

        if (this.previewPlaying)
        {
            this.previewFilmTime += dt * 20F;

            float end = previewEndTime();

            if (this.previewFilmTime >= end)
            {
                this.previewFilmTime = this.baseTick;
            }
        }

        updateHover(context, viewport);
        updateActiveDrags(context, viewport);

        this.lastMouseX = context.mouseX;
        this.lastMouseY = context.mouseY;
    }

    private Camera rayCamera()
    {
        Camera cam = new Camera();

        cam.position.set(this.filmPanel.getWorldCamera().position);
        cam.view.set(this.filmPanel.lastView);
        cam.projection.set(this.filmPanel.lastProjection);

        return cam;
    }

    private double worldPerPixelAt(Camera cam, Vec3 point, Area viewport)
    {
        Vector4f v = new Vector4f((float) (point.x - cam.position.x), (float) (point.y - cam.position.y), (float) (point.z - cam.position.z), 1F);

        cam.view.transform(v);

        double depth = -v.z;
        float m11 = cam.projection.m11();

        if (!(m11 > 1E-4F))
        {
            m11 = 1.732F;
        }

        if (depth <= 0.05D)
        {
            return -1D;
        }

        return 2D * depth / (Math.max(1, viewport.h) * m11);
    }

    private static double segmentDistance2D(double px, double py, double ax, double ay, double bx, double by)
    {
        double dx = bx - ax;
        double dy = by - ay;
        double len2 = dx * dx + dy * dy;

        if (len2 < 1E-9D)
        {
            return Math.hypot(px - ax, py - ay);
        }

        double t = Math.max(0D, Math.min(1D, ((px - ax) * dx + (py - ay) * dy) / len2));

        return Math.hypot(px - (ax + dx * t), py - (ay + dy * t));
    }

    /** Hit mode: 0 none, 1..3 axis X/Y/Z, 4 ground-plane center handle. */
    private int hitTestGizmo(Camera cam, Area viewport, double mx, double my)
    {
        Vec3 origin = this.gizmoOrigin();
        Vector2d center2 = new Vector2d();

        if (!WorldOverlayDraw.project(origin.x, origin.y, origin.z, cam, viewport, center2))
        {
            return 0;
        }

        double ppw = worldPerPixelAt(cam, origin, viewport);

        if (ppw <= 0D)
        {
            return 0;
        }

        double[][] axes = {{1D, 0D, 0D}, {0D, 1D, 0D}, {0D, 0D, 1D}};
        int bestAxis = 0;
        double bestDist = 11D;

        for (int i = 0; i < 3; i++)
        {
            double[] u = axes[i];
            Vector2d tip = new Vector2d();

            if (WorldOverlayDraw.project(origin.x + u[0] * ppw * 84D, origin.y + u[1] * ppw * 84D, origin.z + u[2] * ppw * 84D, cam, viewport, tip))
            {
                double d = segmentDistance2D(mx, my, center2.x, center2.y, tip.x, tip.y);

                if (d < bestDist)
                {
                    bestDist = d;
                    bestAxis = i + 1;
                }
            }
        }

        if (bestAxis != 0)
        {
            return bestAxis;
        }

        double centerDist = Math.hypot(mx - center2.x, my - center2.y);

        return centerDist <= 17D ? 4 : 0;
    }

    private void updateHover(UIContext context, Area viewport)
    {
        if (this.dragMode != 0)
        {
            return;
        }

        this.hoverMode = viewport.isInside(context) ? hitTestGizmo(rayCamera(), viewport, context.mouseX, context.mouseY) : 0;
    }

    public boolean tryStartGizmo(UIContext context, Area viewport)
    {
        if (this.closed || context.mouseButton != 0 || !viewport.isInside(context))
        {
            return false;
        }

        Camera cam = rayCamera();
        int hit = hitTestGizmo(cam, viewport, context.mouseX, context.mouseY);

        if (hit == 0)
        {
            return false;
        }

        Vector3f offset = new Vector3f();
        Vector3f direction = cam.getMouseRay(context.mouseX, context.mouseY, viewport.x, viewport.y, viewport.w, viewport.h, offset);
        Vec3 rayOrigin = new Vec3(cam.position.x + offset.x, cam.position.y + offset.y, cam.position.z + offset.z);
        Vec3 rayDir = new Vec3(direction.x, direction.y, direction.z);

        Vec3 g = this.gizmoOrigin();
        Vec3 base = this.placement;

        if (hit >= 1 && hit <= 3)
        {
            double[] axis = axisVector(hit);
            Vec3 axisVec = new Vec3(axis[0], axis[1], axis[2]);

            this.dragStartParam = PlacementMath.rayAxisParameter(g, axisVec, rayOrigin, rayDir);
            this.dragAxisOrigin = g;
        }
        else
        {
            Vec3 hitPoint = PlacementMath.rayHorizontalPlane(rayOrigin, rayDir, g.y);

            if (hitPoint == null)
            {
                return false;
            }

            this.dragStartHit = hitPoint;
        }

        this.dragMode = hit;
        this.dragBasePlacement = base;
        this.hoverMode = hit;

        return true;
    }

    public boolean tryStartViewDrag(UIContext context, Area viewport)
    {
        if (this.closed || !viewport.isInside(context))
        {
            return false;
        }

        if (context.mouseButton != 1 && context.mouseButton != 2)
        {
            return false;
        }

        this.viewDragMode = context.mouseButton == 1 ? 1 : 2;
        this.lastMouseX = context.mouseX;
        this.lastMouseY = context.mouseY;

        return true;
    }

    /** Unified click routing called first from MovableCameraTool (before BBS actor pickers). */
    public boolean handleToolClick(UIContext context)
    {
        if (this.closed)
        {
            return false;
        }

        Area viewport = this.filmPanel.preview.getViewport();

        if (viewport == null)
        {
            return true;
        }

        int[] rect = PlacementMath.hudRect(viewport.x, viewport.y, viewport.w, viewport.h);

        if (PlacementMath.pointInRect(rect, context.mouseX, context.mouseY))
        {
            if (this.hudCard != null)
            {
                this.hudCard.mouseClicked(context);
            }

            return true;
        }

        tryStartGizmo(context, viewport);

        if (this.dragMode == 0)
        {
            tryStartViewDrag(context, viewport);
        }

        /* Consume every remaining click during placement so film actor picking never fires. */
        return true;
    }

    public boolean handleToolRelease(UIContext context)
    {
        if (this.closed)
        {
            return false;
        }

        endDrags();

        if (this.hudCard != null)
        {
            this.hudCard.mouseReleased(context);
        }

        return true;
    }

    public boolean handleToolKey(UIContext context)
    {
        if (this.closed)
        {
            return false;
        }

        if (context.isPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE))
        {
            this.cancel(true);

            return true;
        }

        /* All other keys pass so trackpads in the HUD still accept typing. */
        return false;
    }

    public boolean endDrags()
    {
        boolean any = this.dragMode != 0 || this.viewDragMode != 0;

        this.dragMode = 0;
        this.viewDragMode = 0;

        return any;
    }

    public boolean scrollZoom(UIContext context, Area viewport)
    {
        if (this.closed || !viewport.isInside(context))
        {
            return false;
        }

        double factor = Math.exp(-context.mouseWheel * 0.12D);

        this.orbitDistance = Math.max(4D, Math.min(300D, this.orbitDistance * factor));

        return true;
    }

    private void updateActiveDrags(UIContext context, Area viewport)
    {
        if (this.dragMode != 0)
        {
            Camera cam = rayCamera();
            Vector3f offset = new Vector3f();
            Vector3f direction = cam.getMouseRay(context.mouseX, context.mouseY, viewport.x, viewport.y, viewport.w, viewport.h, offset);
            Vec3 rayOrigin = new Vec3(cam.position.x + offset.x, cam.position.y + offset.y, cam.position.z + offset.z);
            Vec3 rayDir = new Vec3(direction.x, direction.y, direction.z);
            double snap = MovableCameraSettings.moveSnap();
            Vec3 next = this.placement;

            if (this.dragMode >= 1 && this.dragMode <= 3)
            {
                double[] axis = axisVector(this.dragMode);
                double nowParam = PlacementMath.rayAxisParameter(this.dragAxisOrigin, new Vec3(axis[0], axis[1], axis[2]), rayOrigin, rayDir);
                double delta = nowParam - this.dragStartParam;

                next = this.dragBasePlacement.add(new Vec3(axis[0] * delta, axis[1] * delta, axis[2] * delta));
            }
            else if (this.dragMode == 4)
            {
                Vec3 hitPoint = PlacementMath.rayHorizontalPlane(rayOrigin, rayDir, this.dragAxisOrigin.y);

                if (hitPoint != null)
                {
                    double dx = hitPoint.x - this.dragStartHit.x;
                    double dz = hitPoint.z - this.dragStartHit.z;

                    next = this.dragBasePlacement.add(new Vec3(dx, 0D, dz));
                }
            }

            if (this.dragMode == 1 || this.dragMode == 4)
            {
                next = new Vec3(PlacementMath.applySnap(next.x, snap), next.y, next.z);
            }
            if (this.dragMode == 2)
            {
                next = new Vec3(next.x, PlacementMath.applySnap(next.y, snap), next.z);
            }
            if (this.dragMode == 3 || this.dragMode == 4)
            {
                next = new Vec3(next.x, next.y, PlacementMath.applySnap(next.z, snap));
            }

            setPlacement(next.x, next.y, next.z);
        }

        if (this.viewDragMode != 0)
        {
            double dx = context.mouseX - this.lastMouseX;
            double dy = context.mouseY - this.lastMouseY;

            if (this.viewDragMode == 1)
            {
                this.orbitYaw += dx * 0.45D;
                this.orbitPitch = Math.max(20D, Math.min(88D, this.orbitPitch + dy * 0.4D));
            }
            else
            {
                Rig orientation = new Rig(0D, 0D, 0D, this.orbitYaw, this.orbitPitch, 0D);
                Vec3 right = RigMath.vector(orientation, new Vec3(1D, 0D, 0D));
                Vec3 up = RigMath.vector(orientation, new Vec3(0D, 1D, 0D));
                double scale = this.orbitDistance * 0.0024D;

                this.viewCenterX += (-right.x * dx + up.x * dy) * scale;
                this.viewCenterY += up.y * dy * scale;
                this.viewCenterZ += (-right.z * dx + up.z * dy) * scale;
            }
        }
    }

    private static double[] axisVector(int mode)
    {
        if (mode == 1)
        {
            return new double[] {1D, 0D, 0D};
        }
        if (mode == 2)
        {
            return new double[] {0D, 1D, 0D};
        }

        return new double[] {0D, 0D, 1D};
    }

    /* ------------------------------------------------------------ world rendering */

    public void renderWorld(WorldRenderContext context)
    {
        if (this.closed)
        {
            return;
        }

        Area viewport = this.filmPanel.preview.getViewport();

        if (viewport == null || viewport.w <= 0 || viewport.h <= 0)
        {
            return;
        }

        WorldOverlayDraw.Batch batch = new WorldOverlayDraw.Batch(context, viewport, this.filmPanel.lastProjection.m11());
        Vec3 delta = groupDelta();
        int index = 0;

        for (mchorse.bbs_mod.utils.clips.Clip clip : this.previewFilm.camera.get())
        {
            if (!(clip instanceof MovableCameraClip mc) || !mc.enabled.get())
            {
                continue;
            }

            double[] color = COLORS[index % COLORS.length];
            index += 1;

            float dur = Math.max(1F, mc.duration.get());
            int samples = Math.min(64, Math.max(12, (int) dur));
            Rig prev = withDelta(mc.cameraWorldAt(0F, this.previewFilm), delta);

            for (int i = 1; i <= samples; i++)
            {
                float localT = dur * i / samples;
                Rig cur = withDelta(mc.cameraWorldAt(localT, this.previewFilm), delta);

                batch.line(prev.x, prev.y, prev.z, cur.x, cur.y, cur.z, 2.4F, (float) color[0], (float) color[1], (float) color[2], 0.9F);
                prev = cur;
            }

            /* Camera start/end anchors. */
            Rig start = withDelta(mc.cameraWorldAt(0F, this.previewFilm), delta);
            Rig end = withDelta(mc.cameraWorldAt(dur, this.previewFilm), delta);

            batch.box(start.x, start.y, start.z, 8F, 0.3F, 1F, 0.45F, 1F);
            batch.box(end.x, end.y, end.z, 8F, 1F, 0.35F, 0.3F, 1F);

            /* Current preview-time camera position and look direction. */
            float localNow = Math.max(0F, Math.min(dur, this.previewFilmTime - mc.tick.get()));
            Rig now = withDelta(mc.cameraWorldAt(localNow, this.previewFilm), delta);
            Vec3 forward = RigMath.vector(now, new Vec3(0D, 0D, -1D));

            batch.box(now.x, now.y, now.z, 13F, 1F, 1F, 1F, 1F);
            batch.line(now.x, now.y, now.z, now.x + forward.x * 2.4D, now.y + forward.y * 2.4D, now.z + forward.z * 2.4D, 3.2F, (float) color[0], (float) color[1], (float) color[2], 1F);
        }

        renderGizmo(batch, viewport);

        batch.finish();
    }

    private static Rig withDelta(Rig r, Vec3 d)
    {
        return new Rig(r.x + d.x, r.y + d.y, r.z + d.z, r.yaw, r.pitch, r.roll);
    }

    private void renderGizmo(WorldOverlayDraw.Batch batch, Area viewport)
    {
        Camera cam = rayCamera();
        Vec3 origin = this.gizmoOrigin();
        double ppw = worldPerPixelAt(cam, origin, viewport);

        if (ppw <= 0D)
        {
            return;
        }

        /* Reference line from initial center to current center so the move vector is visible. */
        batch.line(this.initialGroupCenter.x, this.initialGroupCenter.y, this.initialGroupCenter.z, origin.x, origin.y, origin.z, 2F, 0.75F, 0.78F, 0.82F, 0.7F);

        double[][] axes = {{1D, 0D, 0D}, {0D, 1D, 0D}, {0D, 0D, 1D}};
        float[][] colors = {{1F, 0.25F, 0.25F}, {0.3F, 1F, 0.35F}, {0.3F, 0.6F, 1F}};
        int active = this.dragMode != 0 ? this.dragMode : this.hoverMode;

        for (int i = 0; i < 3; i++)
        {
            double[] u = axes[i];
            boolean highlight = active == i + 1;
            float r = highlight ? 1F : colors[i][0];
            float g = highlight ? 1F : colors[i][1];
            float b = highlight ? 1F : colors[i][2];
            double len = ppw * (highlight ? 94D : 84D);
            double tx = origin.x + u[0] * len;
            double ty = origin.y + u[1] * len;
            double tz = origin.z + u[2] * len;

            batch.line(origin.x, origin.y, origin.z, tx, ty, tz, highlight ? 5F : 3.4F, r, g, b, 1F);
            batch.box(tx, ty, tz, highlight ? 13F : 10F, r, g, b, 1F);
        }

        /* Ground-plane diamond + center handle for Cities Skylines style XZ dragging. */
        double radius = ppw * 30D;
        double[][] ring = {
            {origin.x + radius, origin.z},
            {origin.x, origin.z - radius},
            {origin.x - radius, origin.z},
            {origin.x, origin.z + radius}
        };

        boolean groundActive = active == 4;

        for (int i = 0; i < 4; i++)
        {
            double[] a = ring[i];
            double[] b = ring[(i + 1) % 4];

            batch.line(a[0], origin.y, a[1], b[0], origin.y, b[1], groundActive ? 4F : 2.6F, 1F, groundActive ? 1F : 0.85F, 0.25F, 0.95F);
        }

        batch.box(origin.x, origin.y, origin.z, groundActive ? 20F : 15F, 1F, 0.88F, 0.25F, 1F);
    }

    /* ------------------------------------------------------------ nested controllers */

    /** Visual-only preview controller: renders StubEntity models from keyframes, never drives actors or actions. */
    private static final class StageFilmController extends BaseFilmController
    {
        private final PlacementStage owner;

        StageFilmController(Film film, PlacementStage owner)
        {
            super(film);
            this.owner = owner;
            createEntities();
        }

        @Override
        public java.util.Map<String, Integer> getActors()
        {
            return null;
        }

        @Override
        public void createEntities()
        {
            super.createEntities();

            if (this.owner != null)
            {
                update();
            }
        }

        @Override
        public int getTick()
        {
            return (int) Math.floor(this.owner.previewFilmTime);
        }

        @Override
        public boolean hasFinished()
        {
            return false;
        }

        @Override
        protected void updateEntityAndForm(IEntity entity, int tick)
        {
            if (this.owner.previewPlaying && entity.getForm() != null)
            {
                entity.getForm().update(entity);
            }
        }

        @Override
        protected void applyReplay(Replay replay, int ticks, IEntity entity)
        {
            replay.keyframes.apply(ticks, entity);

            Vec3 d = this.owner.groupDelta();
            double x = entity.getX() + d.x;
            double y = entity.getY() + d.y;
            double z = entity.getZ() + d.z;

            entity.setPosition(x, y, z);
            entity.setPrevX(x);
            entity.setPrevY(y);
            entity.setPrevZ(z);
        }

        @Override
        protected float getTransition(IEntity entity, float transition)
        {
            return this.owner.previewPlaying ? transition : 0F;
        }
    }

    /** High-priority bird's-eye camera controller; removing it restores whatever controller BBS used before. */
    private static final class StageCameraController implements ICameraController
    {
        private final PlacementStage owner;

        StageCameraController(PlacementStage owner)
        {
            this.owner = owner;
        }

        @Override
        public void setup(Camera camera, float transition)
        {
            Rig pose = PlacementMath.birdEyePose(
                this.owner.viewCenterX, this.owner.viewCenterY, this.owner.viewCenterZ,
                this.owner.orbitYaw, this.owner.orbitPitch, this.owner.orbitDistance
            );

            camera.position.set(pose.x, pose.y, pose.z);
            camera.rotation.set(mchorse.bbs_mod.utils.MathUtils.toRad((float) pose.pitch), mchorse.bbs_mod.utils.MathUtils.toRad((float) pose.yaw), 0F);
            camera.fov = BBSSettings.getFov();
            camera.updateView();
        }

        @Override
        public int getPriority()
        {
            return 500;
        }
    }
}
