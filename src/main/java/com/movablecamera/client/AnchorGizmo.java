package com.movablecamera.client;

import com.movablecamera.clip.AnchorSegment;
import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.GizmoMath;
import com.movablecamera.core.OverlayMath;
import com.movablecamera.core.Rig;
import com.movablecamera.core.RigMath;
import com.movablecamera.core.Vec3;
import com.movablecamera.preset.MovableCameraSettings;
import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.camera.Camera;
import mchorse.bbs_mod.camera.data.Point;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.settings.values.base.BaseValue;
import mchorse.bbs_mod.ui.dashboard.UIDashboard;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.film.UIFilmPreview;
import mchorse.bbs_mod.ui.film.controller.UIFilmController;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.UIBaseMenu;
import mchorse.bbs_mod.ui.utils.Area;
import mchorse.bbs_mod.utils.clips.Clip;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import org.joml.Vector2d;
import org.joml.Vector3d;

import java.util.Locale;

/**
 * Unified Blender-style 3D manipulator for the selected movable camera layer's root (anchor) in the
 * film preview: three colour-coded world-axis translate arrows with cone heads, a yellow XZ plane
 * handle / centre handle, and three rotation rings drawn with front/back depth cues.
 *
 * <p><b>Shared geometry.</b> Rendering and hit testing use the same pixel-scaled sizes from
 * {@link GizmoMath} and the same projection scale from {@link WorldOverlayDraw#worldPerPixelAt}
 * (perspective and orthographic safe).</p>
 *
 * <p><b>Stable dragging.</b> A drag snapshots the camera matrices, viewport, mouse button, target
 * film/clip/segment and starting world pose. Updates always solve against that snapshot, so a
 * changing live camera can never feed back into the drag; repeated updates at the same mouse
 * position are idempotent. Rotation uses the ray-plane intersection method in 3D (ellipse-correct,
 * multi-turn, no +/-180 jump). A failed character lookup pauses the drag and keeps the original
 * binding instead of silently converting it to world space.</p>
 */
public class AnchorGizmo
{
    private static final int RING_SEGMENTS = 48;
    private static final double[][] AXES = {{1D, 0D, 0D}, {0D, 1D, 0D}, {0D, 0D, 1D}};
    private static java.lang.ref.WeakReference<AnchorGizmo> latest = new java.lang.ref.WeakReference<>(null);

    private final UIFilmController controller;

    private int dragAxis = -1;
    private boolean dragRotate;
    private boolean dragPlane;
    private int dragButton = -1;
    private boolean dragMoved;
    private boolean dragWrote;
    private boolean dragAborted;
    private boolean dragBlockedNotified;
    private int dragStartMouseX;
    private int dragStartMouseY;

    private int hoverAxis = -1;
    private boolean hoverRotate;
    private boolean hoverPlane;

    /* Target + camera snapshot captured at mouse-down. */
    private Film dragFilm;
    private MovableCameraClip dragClip;
    private AnchorSegment dragSegment;
    private float dragTime;
    private Camera dragCamera;
    private Area dragViewport;
    private Rig startWorld;
    private double startT;
    private Vec3 startHit;
    private Vec3 axisWorld;
    private Vec3 lastRotateDir;
    private Vec3 rotateRefDir;
    private Vec3 lastRotateRayOrigin;
    private Vec3 lastRotateRayDir;
    private int lastRotateMouseX;
    private int lastRotateMouseY;
    private boolean dragRotateTangent;
    private double accumulatedTheta;
    private boolean dragHintIsRotate;
    private double hintDx;
    private double hintDy;
    private double hintDz;
    private double hintAngle;

    /* Original binding values for Esc restore. */
    private int savedMode;
    private String savedEntity = "";
    private int savedSlot;
    private Rig savedOffset;
    private boolean savedFollow;
    /* Uncommitted undo cache before this drag started, restored verbatim on cancel/no-op. */
    private Object undoSnapshotBeforeDrag;

    private final Vector2d project2 = new Vector2d();
    private final Vector2d tmp2 = new Vector2d();
    private final Vector2d center2 = new Vector2d();
    private final Vector2d corner2 = new Vector2d();
    private final double[] hitXs = new double[4];
    private final double[] hitYs = new double[4];
    private final double[][] hitAxisData = new double[3][4];
    private final boolean[] hitAxisValid = new boolean[3];
    private final double[] hitWorld = new double[3];

    public AnchorGizmo(UIFilmController controller)
    {
        this.controller = controller;
    }

    /* ------------------------------------------------------------ context helpers */

    private UIFilmPanel panel()
    {
        return this.controller == null ? null : this.controller.panel;
    }

    public boolean isDragging()
    {
        return this.dragAxis >= 0 || this.dragPlane || this.dragRotate;
    }

    public boolean isRotateDrag()
    {
        return this.dragRotate && this.isDragging();
    }

    /**
     * The movable camera layer eligible for preview overlays at all, or null when overlays must
     * stay hidden (playback, paused playback preview, actor first-person, recording/export,
     * flying or hidden camera timeline). Deliberately independent of {@code showGizmo} and
     * {@code showPath} so the two overlays are toggled independently.
     */
    public MovableCameraClip activeClip()
    {
        UIFilmPanel panel = this.panel();

        if (panel == null || !this.overlaysAllowed() || panel.cameraEditor == null || !panel.cameraEditor.isVisible() || panel.getData() == null)
        {
            return null;
        }

        Clip clip = panel.cameraEditor.getClip();

        if (clip instanceof MovableCameraClip movable && movable.enabled.get())
        {
            return movable;
        }

        return null;
    }

    /** True when the current view state is an editable preview that permits tool overlays. */
    public boolean overlaysAllowed()
    {
        return previewOverlaysAllowed(this.controller, this.panel());
    }

    /** Shared BBS-state mapping for the pure {@link OverlayMath#allowOverlays} rule. */
    public static boolean previewOverlaysAllowed(UIFilmController controller, UIFilmPanel panel)
    {
        if (controller == null || panel == null || panel.getData() == null)
        {
            return false;
        }

        /* Hide on the pending export/screenshot frame too, before recording state flips on. */
        if (ExportGuard.suppressesEditingOverlays())
        {
            return false;
        }

        int pov = controller.getPovMode();

        return OverlayMath.allowOverlays(
            panel.isFlying(),
            panel.isRunning(),
            controller.isPlaying(),
            pov == UIFilmController.CAMERA_MODE_FIRST_PERSON,
            controller.isRecording(),
            panel.recorder != null && panel.recorder.isRecording(),
            panel.recorder != null && panel.recorder.isExporting()
        );
    }

    /** The layer whose manipulator handles may currently be drawn and clicked. */
    private MovableCameraClip activeGizmoClip()
    {
        if (!UIBaseMenu.shouldRenderAxes())
        {
            return null;
        }

        MovableCameraClip clip = this.activeClip();

        return clip != null && OverlayMath.showGizmo(this.overlaysAllowed(), clip.showGizmo.get()) ? clip : null;
    }

    private float localTimeAtCursor(MovableCameraClip clip)
    {
        float cursor = this.panel().getKeyframeCursor(0F);
        float t = cursor - clip.tick.get();

        return Math.max(0F, Math.min(t, clip.duration.get()));
    }

    private Rig anchorWorldAt(MovableCameraClip clip, float localTime)
    {
        Film film = this.panel().getData();

        return clip.anchorWorldAt(localTime, false, MovableCameraClip.curveFrames(film, clip.tick.get() + localTime));
    }

    private Camera buildCamera(UIFilmPanel panel)
    {
        Camera cam = new Camera();
        Camera src = panel.getCamera();

        if (src != null)
        {
            cam.copy(src);
        }

        cam.position.set(panel.getWorldCamera().position);
        cam.view.set(panel.lastView);
        cam.projection.set(panel.lastProjection);

        return cam;
    }

    private static double scaleFor(Area viewport)
    {
        int w = viewport == null ? 0 : viewport.w;
        int h = viewport == null ? 0 : viewport.h;

        return GizmoMath.effectiveScale(MovableCameraSettings.gizmoScale(), w, h);
    }

    private static int gizmoMode(MovableCameraClip clip)
    {
        int mode = clip.gizmoMode.get();

        return mode < 0 || mode > 2 ? GizmoMath.GIZMO_MODE_MOVE : mode;
    }

    /* ------------------------------------------------------------ shared geometry */

    /** World point of the axis endpoint (tip) for the drawing/hit scale at the anchor. */
    private static void axisPoints(Rig anchor, double ppw, double scale, int axis, boolean rotate, double[] out)
    {
        double[] u = AXES[axis];
        double length = (rotate ? GizmoMath.RING_RADIUS_PX : GizmoMath.axisLength(scale)) * ppw * (rotate ? 1D : 1D);

        if (!rotate)
        {
            length = GizmoMath.axisLength(scale) * ppw;
        }

        out[0] = anchor.x + u[0] * length;
        out[1] = anchor.y + u[1] * length;
        out[2] = anchor.z + u[2] * length;
    }

    private static void ringWorld(double cx, double cy, double cz, double radius, int axis, double theta, double[] out)
    {
        double[] u = AXES[(axis + 1) % 3];
        double[] v = AXES[(axis + 2) % 3];
        double c = Math.cos(theta);
        double s = Math.sin(theta);

        out[0] = cx + radius * (c * u[0] + s * v[0]);
        out[1] = cy + radius * (c * u[1] + s * v[1]);
        out[2] = cz + radius * (c * u[2] + s * v[2]);
    }

    private boolean project(double x, double y, double z, Camera cam, Area viewport, Vector2d out)
    {
        return WorldOverlayDraw.project(x, y, z, cam, viewport, out);
    }

    /* ------------------------------------------------------------ hit testing */

    public static final class Hit
    {
        public int axis = -1;
        public boolean rotate;
        public boolean plane;
        public double distance = Double.MAX_VALUE;
        public final Vector2d center = new Vector2d();
    }

    private Hit hitTest(MovableCameraClip clip, Camera cam, Area viewport, double mouseX, double mouseY)
    {
        if (cam == null || viewport == null || viewport.w <= 0 || viewport.h <= 0)
        {
            return new Hit();
        }

        float localTime = this.localTimeAtCursor(clip);
        Rig anchor = this.anchorWorldAt(clip, localTime);

        return this.hitTestAtPose(anchor, cam, viewport, gizmoMode(clip), mouseX, mouseY);
    }

    /** Pure handle/ring geometry hit test for a known anchor pose; shared by live input and headless tests. */
    public Hit hitTestAtPose(Rig anchor, Camera cam, Area viewport, int mode, double mouseX, double mouseY)
    {
        Hit hit = new Hit();

        if (anchor == null || cam == null || viewport == null || viewport.w <= 0 || viewport.h <= 0)
        {
            return hit;
        }

        Vector3d p = new Vector3d(anchor.x, anchor.y, anchor.z);
        WorldOverlayDraw.Projector proj = new WorldOverlayDraw.Projector(cam, viewport);

        if (!proj.project(p.x, p.y, p.z, hit.center))
        {
            return hit;
        }

        double ppw = WorldOverlayDraw.worldPerPixelAt(cam, p, viewport);

        if (!(ppw > 0D))
        {
            return hit;
        }

        double scale = scaleFor(viewport);
        boolean allowMove = mode == GizmoMath.GIZMO_MODE_MOVE || mode == GizmoMath.GIZMO_MODE_BOTH;
        boolean allowRotate = mode == GizmoMath.GIZMO_MODE_ROTATE || mode == GizmoMath.GIZMO_MODE_BOTH;
        double centerRadius = GizmoMath.centerRadius(scale);
        double tolerance = GizmoMath.hitTolerance(scale);

        /* 1. Center handle / XZ plane handle: exclusive dedicated area. */
        if (allowMove)
        {
            if (GizmoMath.centerHit(mouseX, mouseY, hit.center.x, hit.center.y, centerRadius, tolerance))
            {
                hit.axis = 4;
                hit.plane = true;
                return hit;
            }

            double planeRadius = GizmoMath.PLANE_TWO_AXIS_PX * scale * ppw;
            double[][] corners = {
                {anchor.x + planeRadius, anchor.z},
                {anchor.x, anchor.z - planeRadius},
                {anchor.x - planeRadius, anchor.z},
                {anchor.x, anchor.z + planeRadius}
            };
            boolean ok = true;

            for (int i = 0; i < 4; i++)
            {
                if (!proj.project(corners[i][0], anchor.y, corners[i][1], this.corner2))
                {
                    ok = false;
                    break;
                }

                this.hitXs[i] = this.corner2.x;
                this.hitYs[i] = this.corner2.y;
            }

            if (ok && GizmoMath.pointInPolygon(mouseX, mouseY, this.hitXs, this.hitYs, 4))
            {
                hit.axis = 4;
                hit.plane = true;
                return hit;
            }
        }

        if (allowMove)
        {
            double axisLen = GizmoMath.axisLength(scale) * ppw;
            double arrowLen = GizmoMath.arrowLength(scale) * ppw;
            double arrowRadius = GizmoMath.arrowRadius(scale);
            double[][] data = this.hitAxisData; // tipX, tipY, baseX, baseY
            boolean[] valid = this.hitAxisValid;

            java.util.Arrays.fill(valid, false);

            for (int a = 0; a < 3; a++)
            {
                double[] u = AXES[a];

                if (proj.project(anchor.x + u[0] * axisLen, anchor.y + u[1] * axisLen, anchor.z + u[2] * axisLen, this.tmp2))
                {
                    data[a][0] = this.tmp2.x;
                    data[a][1] = this.tmp2.y;

                    if (proj.project(anchor.x + u[0] * (axisLen - arrowLen), anchor.y + u[1] * (axisLen - arrowLen), anchor.z + u[2] * (axisLen - arrowLen), this.tmp2))
                    {
                        data[a][2] = this.tmp2.x;
                        data[a][3] = this.tmp2.y;
                        valid[a] = GizmoMath.axisProjectable(hit.center.x, hit.center.y, data[a][0], data[a][1]);
                    }
                }
            }

            /* 3. Arrow heads first. */
            for (int a = 0; a < 3; a++)
            {
                if (!valid[a])
                {
                    continue;
                }

                double score = GizmoMath.arrowHitScore(mouseX, mouseY, hit.center.x, hit.center.y,
                    data[a][2], data[a][3], data[a][0], data[a][1], arrowRadius, tolerance);

                if (score < hit.distance)
                {
                    hit.axis = a;
                    hit.rotate = false;
                    hit.plane = false;
                    hit.distance = score;
                }
            }

            if (hit.axis >= 0)
            {
                return hit;
            }

            /* 4. Axis shafts. */
            for (int a = 0; a < 3; a++)
            {
                if (!valid[a])
                {
                    continue;
                }

                if (GizmoMath.shaftHit(mouseX, mouseY, hit.center.x, hit.center.y,
                    data[a][2], data[a][3], data[a][0], data[a][1], tolerance, scale))
                {
                    double d = GizmoMath.segmentDistance(mouseX, mouseY, hit.center.x, hit.center.y, data[a][2], data[a][3]);

                    if (d < hit.distance)
                    {
                        hit.axis = a;
                        hit.rotate = false;
                        hit.plane = false;
                        hit.distance = d;
                    }
                }
            }

            if (hit.axis >= 0)
            {
                return hit;
            }
        }

        /* 5. Rotation rings. */
        if (allowRotate)
        {
            double ringWorldRadius = GizmoMath.ringRadius(scale) * ppw;
            double[] world = this.hitWorld;
            double ringTolerance = tolerance + 1.5D * scale;
            boolean orthoCam = WorldOverlayDraw.isOrthographic(cam);
            com.movablecamera.core.Vec3 parallelToCam = com.movablecamera.core.OverlayMath.orthoCameraDirection(cam.view.m02(), cam.view.m12(), cam.view.m22());

            for (int a = 0; a < 3; a++)
            {
                double min = Double.MAX_VALUE;
                boolean hasPrev = false;
                double prevX = 0D, prevY = 0D;

                for (int i = 0; i <= RING_SEGMENTS; i++)
                {
                    double theta = (i % RING_SEGMENTS) * (Math.PI * 2D / RING_SEGMENTS);

                    ringWorld(p.x, p.y, p.z, ringWorldRadius, a, theta, world);

                    boolean projected = proj.project(world[0], world[1], world[2], this.tmp2);

                    if (projected)
                    {
                        if (hasPrev)
                        {
                            double d = GizmoMath.segmentDistance(mouseX, mouseY, prevX, prevY, this.tmp2.x, this.tmp2.y);

                            if (d < min)
                            {
                                min = d;
                            }
                        }

                        prevX = this.tmp2.x;
                        prevY = this.tmp2.y;
                        hasPrev = true;
                    }
                    else
                    {
                        hasPrev = false;
                    }
                }

                double planeSin;
                Vec3 axisVec = new Vec3(AXES[a][0], AXES[a][1], AXES[a][2]);

                if (orthoCam)
                {
                    planeSin = GizmoMath.planeRaySin(parallelToCam, axisVec);
                }
                else
                {
                    planeSin = GizmoMath.planeRaySin(new Vec3(cam.position.x - p.x, cam.position.y - p.y, cam.position.z - p.z), axisVec);
                }

                double scored = min * GizmoMath.ringEdgeOnPriorityPenalty(planeSin);

                if (min <= ringTolerance && scored < hit.distance)
                {
                    hit.axis = a;
                    hit.rotate = true;
                    hit.plane = false;
                    hit.distance = scored;
                }
            }
        }

        return hit;
    }

    /* ------------------------------------------------------------ input hooks */

    public boolean click(UIContext context)
    {
        if (context.mouseButton != 0 || !UIBaseMenu.shouldRenderAxes())
        {
            return false;
        }

        UIFilmPanel panel = this.panel();
        MovableCameraClip clip = this.activeGizmoClip();

        if (panel == null || clip == null || panel.preview == null)
        {
            return false;
        }

        Camera cam = this.buildCamera(panel);
        Area viewport = panel.preview.getViewport();

        if (cam == null || viewport == null || !viewport.isInside(context))
        {
            return false;
        }

        Hit hit = this.hitTest(clip, cam, viewport, context.mouseX, context.mouseY);

        if (hit.axis < 0)
        {
            return false;
        }

        float localTime = this.localTimeAtCursor(clip);
        Rig anchor = this.anchorWorldAt(clip, localTime);
        Vector3d p = new Vector3d(anchor.x, anchor.y, anchor.z);

        /* Full drag snapshot: deep-copied camera matrices + viewport; never keep live references. */
        Camera snapCam = new Camera();

        snapCam.copy(cam);

        Area snapViewport = new Area();

        snapViewport.copy(viewport);

        this.dragCamera = snapCam;
        this.dragViewport = snapViewport;
        this.dragAxis = hit.axis;
        this.dragRotate = hit.rotate;
        this.dragPlane = hit.plane;
        this.dragButton = context.mouseButton;
        this.dragStartMouseX = context.mouseX;
        this.dragStartMouseY = context.mouseY;
        this.dragMoved = false;
        this.dragWrote = false;
        this.dragAborted = false;
        this.dragBlockedNotified = false;
        this.dragFilm = panel.getData();
        this.dragClip = clip;
        this.dragSegment = clip.segmentAt(localTime);
        this.dragTime = localTime;
        this.startWorld = anchor;
        this.startT = 0D;
        this.startHit = null;
        this.axisWorld = null;
        this.lastRotateDir = null;
        this.rotateRefDir = null;
        this.lastRotateRayOrigin = null;
        this.lastRotateRayDir = null;
        this.lastRotateMouseX = context.mouseX;
        this.lastRotateMouseY = context.mouseY;
        this.dragRotateTangent = false;
        this.accumulatedTheta = 0D;
        this.hintDx = this.hintDy = this.hintDz = this.hintAngle = 0D;

        this.snapshotBinding(clip, this.dragSegment);
        this.undoSnapshotBeforeDrag = PresetUi.snapshotPendingUndo(panel);

        double ppw = WorldOverlayDraw.worldPerPixelAt(snapCam, p, snapViewport);

        if (this.dragPlane)
        {
            Vec3 origin = this.rayOrigin(snapCam, context.mouseX, context.mouseY, snapViewport);
            Vec3 dir = this.rayDirection(snapCam, context.mouseX, context.mouseY, snapViewport);

            this.startHit = PlacementMathRay.rayHorizontalPlane(origin, dir, anchor.y);

            if (this.startHit == null)
            {
                this.endDragInternal();
                return false;
            }
        }
        else if (this.dragRotate)
        {
            this.axisWorld = new Vec3(AXES[hit.axis][0], AXES[hit.axis][1], AXES[hit.axis][2]);
            Vec3 origin = this.rayOrigin(snapCam, context.mouseX, context.mouseY, snapViewport);
            Vec3 dir = this.rayDirection(snapCam, context.mouseX, context.mouseY, snapViewport);
            Vec3 planePoint = new Vec3(anchor.x, anchor.y, anchor.z);
            double sin0 = GizmoMath.planeRaySin(dir, this.axisWorld);
            Vec3 hitPoint = sin0 >= GizmoMath.PLANE_PARALLEL_LOW_SIN ? GizmoMath.rayPlane(origin, dir, planePoint, this.axisWorld) : null;

            this.lastRotateDir = hitPoint == null ? null : GizmoMath.unitFrom(planePoint, hitPoint);
            this.rotateRefDir = this.lastRotateDir != null ? this.lastRotateDir : GizmoMath.planeFallbackDirection(dir, this.axisWorld, null);
            this.lastRotateRayOrigin = origin;
            this.lastRotateRayDir = dir;
            this.lastRotateMouseX = context.mouseX;
            this.lastRotateMouseY = context.mouseY;
            this.dragRotateTangent = sin0 < GizmoMath.PLANE_PARALLEL_HIGH_SIN;
        }
        else
        {
            double[] u = AXES[hit.axis];
            Vec3 origin = this.rayOrigin(snapCam, context.mouseX, context.mouseY, snapViewport);
            Vec3 dir = this.rayDirection(snapCam, context.mouseX, context.mouseY, snapViewport);

            this.axisWorld = new Vec3(u[0], u[1], u[2]);
            this.startT = com.movablecamera.core.PlacementMath.rayAxisParameter(new Vec3(anchor.x, anchor.y, anchor.z), this.axisWorld, origin, dir);
        }

        this.hoverAxis = hit.axis;
        this.hoverRotate = hit.rotate;
        this.hoverPlane = hit.plane;
        latest = new java.lang.ref.WeakReference<>(this);

        return true;
    }

    public boolean release(UIContext context)
    {
        if (!this.isDragging())
        {
            return false;
        }

        if (context.mouseButton != this.dragButton)
        {
            /* Only the button that started the drag may finish it. */
            return true;
        }

        UIFilmPanel panel = this.panel();
        boolean targetValid = this.dragTargetIdentityValid();
        boolean netChanged = this.bindingNetChangedFromSnapshot();

        /* One complete undo only for an actual net change on the same live target; commit immediately
         * and mark the NEW entry noMerging so future edits never merge into this drag. */
        if (GizmoMath.shouldCommitDragUndo(this.dragMoved, this.dragWrote, netChanged, targetValid) && panel != null)
        {
            panel.flushUndo();

            if (panel.cameraEditor != null)
            {
                panel.cameraEditor.markLastUndoNoMerging();
            }
        }
        else if (panel != null && (this.dragWrote || !targetValid))
        {
            /* No-op (moved then returned to start) or stale target: restore the pre-drag cache so
             * unrelated pending edits are never discarded. */
            PresetUi.restorePendingUndo(panel, this.undoSnapshotBeforeDrag);

            if (this.undoSnapshotBeforeDrag == null)
            {
                PresetUi.discardPendingUndo(panel);
            }
        }

        this.endDragInternal();

        return true;
    }

    public void cancel()
    {
        if (this.isDragging())
        {
            this.cancelDragRestore();
        }

        this.endDragInternal();
        this.hoverAxis = -1;
        this.hoverRotate = false;
        this.hoverPlane = false;

        if (latest.get() == this)
        {
            latest.clear();
        }
    }

    /** Esc while dragging restores the pre-drag binding values (identity-checked) and leaves no undo step. */
    public boolean cancelDragRestore()
    {
        if (!this.isDragging())
        {
            return false;
        }

        MovableCameraClip clip = this.dragClip;
        AnchorSegment segment = this.dragSegment;

        if (clip != null && !this.dragAborted && this.dragWrote && this.dragTargetIdentityValid())
        {
            applyBindingRestore(clip, segment, this.savedOffset, this.savedMode, this.savedEntity, this.savedSlot, this.savedFollow);
        }

        UIFilmPanel cancelPanel = this.panel();

        if (cancelPanel != null)
        {
            /* Restore exactly the pre-drag cache: removes drag writes while preserving unrelated
             * pending undo data that existed before this drag started. */
            PresetUi.restorePendingUndo(cancelPanel, this.undoSnapshotBeforeDrag);

            if (this.undoSnapshotBeforeDrag == null)
            {
                PresetUi.discardPendingUndo(cancelPanel);
            }
        }

        this.endDragInternal();

        return true;
    }

    private void endDragInternal()
    {
        this.dragAxis = -1;
        this.dragRotate = false;
        this.dragPlane = false;
        this.dragButton = -1;
        this.dragMoved = false;
        this.dragWrote = false;
        this.dragAborted = false;
        this.dragBlockedNotified = false;
        this.dragFilm = null;
        this.dragClip = null;
        this.dragSegment = null;
        this.dragCamera = null;
        this.dragViewport = null;
        this.startWorld = null;
        this.startHit = null;
        this.axisWorld = null;
        this.undoSnapshotBeforeDrag = null;
        this.lastRotateDir = null;
        this.rotateRefDir = null;
        this.lastRotateRayOrigin = null;
        this.lastRotateRayDir = null;
        this.lastRotateMouseX = 0;
        this.lastRotateMouseY = 0;
        this.dragRotateTangent = false;
    }

    /* ------------------------------------------------------------ drag math */

    public static Vec3 rayOrigin(Camera cam, int mouseX, int mouseY, Area viewport)
    {
        org.joml.Vector3f offset = new org.joml.Vector3f();
        cam.getMouseRay(mouseX, mouseY, viewport.x, viewport.y, viewport.w, viewport.h, offset);

        return new Vec3(cam.position.x + offset.x, cam.position.y + offset.y, cam.position.z + offset.z);
    }

    public static Vec3 rayDirection(Camera cam, int mouseX, int mouseY, Area viewport)
    {
        org.joml.Vector3f offset = new org.joml.Vector3f();
        org.joml.Vector3f dir = cam.getMouseRay(mouseX, mouseY, viewport.x, viewport.y, viewport.w, viewport.h, offset);

        return new Vec3(dir.x, dir.y, dir.z);
    }

    /** Called every GUI frame while the preview renders. */
    public void update(UIContext context)
    {
        UIFilmPanel panel = this.panel();
        MovableCameraClip clip = this.activeGizmoClip();

        if (panel == null || clip == null)
        {
            this.cancel();

            return;
        }

        latest = new java.lang.ref.WeakReference<>(this);

        if (!this.isDragging())
        {
            Camera cam = this.buildCamera(panel);
            Area viewport = panel.preview == null ? null : panel.preview.getViewport();

            if (cam == null || viewport == null || !viewport.isInside(context))
            {
                this.hoverAxis = -1;
                this.hoverRotate = false;
                this.hoverPlane = false;

                return;
            }

            Hit hit = this.hitTest(clip, cam, viewport, context.mouseX, context.mouseY);

            this.hoverAxis = hit.axis;
            this.hoverRotate = hit.rotate;
            this.hoverPlane = hit.plane;

            return;
        }

        if (this.dragAborted || !this.dragTargetStillValid())
        {
            /* Target replaced/deleted: never write or restore into a new instance; clear stale cached undo. */
            if (this.dragWrote && this.dragTargetIdentityValid())
            {
                this.restoreSavedBinding();
            }

            PresetUi.discardPendingUndo(panel);
            this.endDragInternal();

            return;
        }

        if (!this.dragMoved)
        {
            if (!GizmoMath.exceedsDragThreshold(this.dragStartMouseX, this.dragStartMouseY, context.mouseX, context.mouseY))
            {
                return;
            }

            this.dragMoved = true;
        }

        Camera cam = this.dragCamera;
        Area viewport = this.dragViewport;
        Rig start = this.startWorld;

        if (cam == null || viewport == null || start == null)
        {
            return;
        }

        Rig target;

        if (this.dragPlane)
        {
            Vec3 origin = this.rayOrigin(cam, context.mouseX, context.mouseY, viewport);
            Vec3 dir = this.rayDirection(cam, context.mouseX, context.mouseY, viewport);
            Vec3 hit = PlacementMathRay.rayHorizontalPlane(origin, dir, start.y);

            if (hit == null || this.startHit == null)
            {
                return;
            }

            double dx = hit.x - this.startHit.x;
            double dz = hit.z - this.startHit.z;

            target = start.translate(dx, 0D, dz);
            this.hintDx = dx;
            this.hintDy = 0D;
            this.hintDz = dz;
            this.dragHintIsRotate = false;
        }
        else if (this.dragRotate)
        {
            if (this.axisWorld == null)
            {
                return;
            }

            Vec3 center = new Vec3(start.x, start.y, start.z);
            Vec3 origin = this.rayOrigin(cam, context.mouseX, context.mouseY, viewport);
            Vec3 dir = this.rayDirection(cam, context.mouseX, context.mouseY, viewport);
            double sinCur = GizmoMath.planeRaySin(dir, this.axisWorld);
            Vec3 curDirPlane = sinCur >= GizmoMath.PLANE_PARALLEL_LOW_SIN ? GizmoMath.rayPlane(origin, dir, center, this.axisWorld) : null;
            Vec3 curUnit = curDirPlane != null ? GizmoMath.unitFrom(center, curDirPlane) : null;
            Vec3 prevUnit = this.lastRotateDir;

            double delta3D = 0D;

            if (prevUnit != null && curUnit != null && this.lastRotateRayDir != null
                && GizmoMath.planeRaySin(this.lastRotateRayDir, this.axisWorld) >= GizmoMath.PLANE_PARALLEL_LOW_SIN)
            {
                /* Reliable 3D signed angle between consecutive projected plane directions. */
                delta3D = GizmoMath.signedAngleDelta(prevUnit, curUnit, this.axisWorld);
            }

            /* Screen-tangent fallback (projection-calibrated) used near parallel plane views. */
            Vec3 uRef = curUnit != null ? curUnit : (this.rotateRefDir != null ? this.rotateRefDir
                : GizmoMath.planeFallbackDirection(dir, this.axisWorld, null));
            Vec3 tWorld = GizmoMath.rotationTangentWorld(this.axisWorld, uRef);

            double ringWorldR = GizmoMath.ringRadius(scaleFor(viewport)) * WorldOverlayDraw.worldPerPixelAt(cam, center, viewport);
            Vec3 pointA = new Vec3(center.x + uRef.x * ringWorldR, center.y + uRef.y * ringWorldR, center.z + uRef.z * ringWorldR);
            Vec3 pointB = GizmoMath.rotateAround(pointA, center, this.axisWorld, 0.1D);
            double deltaTangent = 0D;

            if (ringWorldR > 0D
                && WorldOverlayDraw.project(pointA.x, pointA.y, pointA.z, cam, viewport, this.project2)
                && WorldOverlayDraw.project(pointB.x, pointB.y, pointB.z, cam, viewport, this.tmp2))
            {
                double tanSx = this.tmp2.x - this.project2.x;
                double tanSy = this.tmp2.y - this.project2.y;
                double mouseDx = context.mouseX - this.lastRotateMouseX;
                double mouseDy = context.mouseY - this.lastRotateMouseY;

                deltaTangent = GizmoMath.tangentRotationDelta(mouseDx, mouseDy, tanSx, tanSy, 0.1D);
            }

            double delta = GizmoMath.blendedRotationDelta(delta3D, deltaTangent, sinCur);

            if (!Double.isFinite(delta))
            {
                return;
            }

            this.dragRotateTangent = sinCur < GizmoMath.PLANE_PARALLEL_HIGH_SIN;
            this.lastRotateDir = curUnit != null ? curUnit : this.lastRotateDir;
            this.rotateRefDir = uRef;
            this.lastRotateRayOrigin = origin;
            this.lastRotateRayDir = dir;
            this.lastRotateMouseX = context.mouseX;
            this.lastRotateMouseY = context.mouseY;

            this.accumulatedTheta += delta;
            target = rotateRigAroundWorldAxis(start, AXES[this.dragAxis], this.accumulatedTheta);
            this.hintAngle = Math.toDegrees(this.accumulatedTheta);
            this.dragHintIsRotate = true;
        }
        else
        {
            if (this.axisWorld == null)
            {
                return;
            }

            Vec3 origin = this.rayOrigin(cam, context.mouseX, context.mouseY, viewport);
            Vec3 dir = this.rayDirection(cam, context.mouseX, context.mouseY, viewport);
            double now = com.movablecamera.core.PlacementMath.rayAxisParameter(
                new Vec3(start.x, start.y, start.z), this.axisWorld, origin, dir
            );
            double delta = now - this.startT;

            if (!Double.isFinite(delta))
            {
                return;
            }

            double[] u = AXES[this.dragAxis];

            target = start.translate(u[0] * delta, u[1] * delta, u[2] * delta);
            this.hintDx = target.x - start.x;
            this.hintDy = target.y - start.y;
            this.hintDz = target.z - start.z;
            this.dragHintIsRotate = false;
        }

        /* Only seal previous pending undo before an actual write, not on no-op mouse coordinates. */
        int ok = this.applyWorldAnchor(this.dragClip, this.dragSegment, this.dragTime, target);

        if (ok == APPLY_FAILED)
        {
            this.dragAborted = true;

            if (!this.dragBlockedNotified)
            {
                this.dragBlockedNotified = true;
                PresetUi.notify(panel.getContext(), true, MCKeys.GIZMO_DRAG_BLOCKED.get());
            }

            /* Revert any partial writes from this drag and drop its pending undo snapshots. */
            if (this.dragWrote && this.dragTargetIdentityValid())
            {
                this.restoreSavedBinding();
            }

            PresetUi.discardPendingUndo(panel);
            this.endDragInternal();
        }
        else if (ok == APPLY_CHANGED)
        {
            this.dragWrote = true;
        }
    }

    private boolean dragTargetStillValid()
    {
        UIFilmPanel panel = this.panel();

        if (panel == null || !GizmoMath.sameTarget(this.dragFilm, panel.getData()) || !GizmoMath.sameTarget(this.dragClip, panel.cameraEditor == null ? null : panel.cameraEditor.getClip()))
        {
            return false;
        }

        if (panel.isRunning() || panel.isFlying() || controller == null || controller.isRecording()
            || controller.isPlaying() || (panel.recorder != null && (panel.recorder.isRecording() || panel.recorder.isExporting())))
        {
            return false;
        }

        if (panel.cameraEditor == null || panel.cameraEditor.getClip() != this.dragClip)
        {
            return false;
        }

        if (!GizmoMath.containsIdentity(this.dragFilm.camera.get(), this.dragClip))
        {
            return false;
        }

        if (this.dragSegment != null && !GizmoMath.containsIdentity(this.dragClip.segments.all(), this.dragSegment))
        {
            return false;
        }

        return true;
    }

    /** Pure reference-identity target validity (independent of playback state; never uses equals()). */
    private boolean dragTargetIdentityValid()
    {
        UIFilmPanel panel = this.panel();

        if (panel == null)
        {
            return false;
        }

        return this.restoreTargetMatches(panel.getData(), panel.cameraEditor != null,
            panel.cameraEditor != null ? panel.cameraEditor.getClip() : null);
    }

    /** Identity-only target validity predicate for restoring a drag snapshot. */
    public boolean restoreTargetMatches(Object currentFilm, boolean hasEditor, Object selectedClip)
    {
        return bindingIdentityMatches(this.dragFilm, currentFilm, this.dragFilm == null ? null : this.dragFilm.camera.get(),
            this.dragClip, hasEditor, selectedClip, this.dragSegment, this.dragClip == null ? null : this.dragClip.segments.all());
    }

    /** Pure identity checks used by restoreTargetMatches (no UI or film instantiation needed). */
    public static boolean bindingIdentityMatches(Object dragFilm, Object currentFilm, java.util.List<?> filmClips,
        MovableCameraClip dragClip, boolean hasEditor, Object selectedClip, AnchorSegment dragSegment, java.util.List<?> clipSegments)
    {
        if (dragFilm == null || currentFilm != dragFilm || dragClip == null)
        {
            return false;
        }

        if (filmClips == null || !GizmoMath.containsIdentity(filmClips, dragClip))
        {
            return false;
        }

        if (hasEditor && selectedClip != dragClip)
        {
            return false;
        }

        if (dragSegment != null && (clipSegments == null || !GizmoMath.containsIdentity(clipSegments, dragSegment)))
        {
            return false;
        }

        return true;
    }

    /** Exact binding/base-anchor restore write shared by Escape cancel and headless regression tests. */
    public static void applyBindingRestore(MovableCameraClip clip, AnchorSegment segment, Rig offset,
        int savedMode, String savedEntity, int savedSlot, boolean savedFollow)
    {
        if (clip == null)
        {
            return;
        }

        BaseValue.edit(clip, (c) ->
        {
            if (segment != null)
            {
                if (offset != null)
                {
                    segment.setOffset(offset);
                }
                segment.mode.set(savedMode);
                segment.entity.set(savedEntity);
                segment.slot.set(savedSlot);
                segment.followPitch.set(savedFollow);
            }
            else
            {
                if (offset != null)
                {
                    clip.setBaseOffset(offset);
                }
                clip.anchorMode.set(savedMode);
                clip.anchorEntity.set(savedEntity);
                clip.anchorSlot.set(savedSlot);
                clip.followPitch.set(savedFollow);
            }
        });
    }

    public void snapshotBinding(MovableCameraClip clip, AnchorSegment segment)
    {
        if (segment != null)
        {
            this.savedMode = segment.mode.get();
            this.savedEntity = segment.entity.get() == null ? "" : segment.entity.get();
            this.savedSlot = segment.slot.get();
            this.savedFollow = segment.followPitch.get();
            this.savedOffset = segment.offset();
        }
        else
        {
            this.savedMode = clip.anchorMode.get();
            this.savedEntity = clip.anchorEntity.get() == null ? "" : clip.anchorEntity.get();
            this.savedSlot = clip.anchorSlot.get();
            this.savedFollow = clip.followPitch.get();
            this.savedOffset = clip.anchorOffset();
        }
    }

    /** Rotates a rig's orientation around a world-space axis through its own position. */
    private static Rig rotateRigAroundWorldAxis(Rig rig, double[] axis, double theta)
    {
        double c = Math.cos(theta);
        double s = Math.sin(theta);
        double t = 1D - c;
        double x = axis[0], y = axis[1], z = axis[2];

        double[] r = {
            t * x * x + c, t * x * y - s * z, t * x * z + s * y,
            t * x * y + s * z, t * y * y + c, t * y * z - s * x,
            t * x * z - s * y, t * y * z + s * x, t * z * z + c
        };

        double[] b = RigMath.basis(rig.yaw, rig.pitch, rig.roll);
        double[] nb = new double[9];

        for (int row = 0; row < 3; row++)
        {
            for (int col = 0; col < 3; col++)
            {
                nb[row * 3 + col] = r[row * 3] * b[col] + r[row * 3 + 1] * b[3 + col] + r[row * 3 + 2] * b[6 + col];
            }
        }

        double[] view = {nb[0], nb[3], nb[6], nb[1], nb[4], nb[7], nb[2], nb[5], nb[8]};
        double[] angles = RigMath.eulerFromView(view);

        return new Rig(rig.x, rig.y, rig.z, angles[0], angles[1], angles[2]);
    }

    /**
     * Writes the desired world anchor pose into the drag's captured binding. A character binding that
     * cannot be resolved leaves the original entity/slot/mode untouched and aborts this update so a
     * single drag can never silently destroy the binding.
     */
    private static final int APPLY_FAILED = 0;
    private static final int APPLY_CHANGED = 1;
    private static final int APPLY_UNCHANGED = 2;

    private boolean bindingNetChangedFromSnapshot()
    {
        UIFilmPanel panel = this.panel();

        if (panel == null || this.dragClip == null)
        {
            return false;
        }

        Rig currentOffset;
        int mode;
        String entity;
        int slot;
        boolean follow;

        if (this.dragSegment != null && GizmoMath.containsIdentity(this.dragClip.segments.all(), this.dragSegment))
        {
            currentOffset = this.dragSegment.offset();
            mode = this.dragSegment.mode.get();
            entity = this.dragSegment.entity.get();
            slot = this.dragSegment.slot.get();
            follow = this.dragSegment.followPitch.get();
        }
        else if (this.dragSegment == null)
        {
            currentOffset = this.dragClip.anchorOffset();
            mode = this.dragClip.anchorMode.get();
            entity = this.dragClip.anchorEntity.get();
            slot = this.dragClip.anchorSlot.get();
            follow = this.dragClip.followPitch.get();
        }
        else
        {
            return false;
        }

        String curEntity = entity == null ? "" : entity;
        String savedEnt = this.savedEntity == null ? "" : this.savedEntity;

        return GizmoMath.rigDiffers(currentOffset, this.savedOffset, 1E-9D)
            || mode != this.savedMode || !curEntity.equals(savedEnt) || slot != this.savedSlot || follow != this.savedFollow;
    }

    private void restoreSavedBinding()
    {
        MovableCameraClip clip = this.dragClip;
        AnchorSegment segment = this.dragSegment;

        if (clip == null)
        {
            return;
        }

        Rig offset = this.savedOffset;

        BaseValue.edit(clip, (c) ->
        {
            if (segment != null && GizmoMath.containsIdentity(clip.segments.all(), segment))
            {
                if (offset != null) segment.setOffset(offset);
                segment.mode.set(this.savedMode);
                segment.entity.set(this.savedEntity);
                segment.slot.set(this.savedSlot);
                segment.followPitch.set(this.savedFollow);
            }
            else if (segment == null)
            {
                if (offset != null) clip.setBaseOffset(offset);
                clip.anchorMode.set(this.savedMode);
                clip.anchorEntity.set(this.savedEntity);
                clip.anchorSlot.set(this.savedSlot);
                clip.followPitch.set(this.savedFollow);
            }
        });
    }

    private int applyWorldAnchor(MovableCameraClip clip, AnchorSegment segment, float localTime, Rig targetWorld)
    {
        if (clip == null || this.dragFilm == null || !this.dragTargetIdentityValid())
        {
            return APPLY_FAILED;
        }

        int mode = segment != null ? segment.mode.get() : clip.anchorMode.get();
        String entityId = segment != null ? segment.entity.get() : clip.anchorEntity.get();
        boolean follow = segment != null ? segment.followPitch.get() : clip.followPitch.get();
        Rig reference = null;

        if (segment != null && !GizmoMath.containsIdentity(clip.segments.all(), segment))
        {
            return APPLY_FAILED;
        }

        if (mode == MovableCameraClip.ANCHOR_ENTITY)
        {
            if (entityId == null || entityId.isEmpty())
            {
                return APPLY_FAILED;
            }

            Replay replay = this.dragFilm.replays.getById(entityId);

            if (replay == null)
            {
                return APPLY_FAILED;
            }

            reference = MovableCameraClip.replayEntityFrame(replay, clip.tick.get() + localTime, follow);

            if (reference == null)
            {
                return APPLY_FAILED;
            }
        }

        Rig offset = reference == null ? targetWorld : RigMath.relative(reference, targetWorld);
        Rig currentOffset = segment != null ? segment.offset() : clip.anchorOffset();

        if (!GizmoMath.rigDiffers(currentOffset, offset, 1E-9D))
        {
            /* Identical target value: skip redundant writes & notifications so 100 same-mouse updates don't drift. */
            return APPLY_UNCHANGED;
        }

        UIFilmPanel panel = this.panel();

        if (!this.dragWrote && panel != null)
        {
            /* First real write: seal previous unrelated undo first so it cannot merge with this drag. */
            panel.flushUndo();
        }

        BaseValue.edit(clip, (c) ->
        {
            if (segment != null)
            {
                segment.setOffset(offset);
            }
            else
            {
                clip.setBaseOffset(offset);
            }
        });

        return APPLY_CHANGED;
    }

    /* ------------------------------------------------------------ rendering */

    public void render(WorldRenderContext context, MovableCameraClip clip)
    {
        UIFilmPanel panel = this.panel();

        if (panel == null || clip == null || !UIBaseMenu.shouldRenderAxes()
            || !OverlayMath.showGizmo(this.overlaysAllowed(), clip.showGizmo.get()))
        {
            return;
        }

        if (mchorse.bbs_mod.client.BBSRendering.isIrisShadowPass())
        {
            return;
        }

        Camera cam = this.buildCamera(panel);
        Area viewport = panel.preview == null ? null : panel.preview.getViewport();

        if (viewport == null || viewport.w <= 0 || viewport.h <= 0)
        {
            return;
        }

        float localTime = this.localTimeAtCursor(clip);
        Rig anchor = this.anchorWorldAt(clip, localTime);
        Vector3d p = new Vector3d(anchor.x, anchor.y, anchor.z);
        double ppw = WorldOverlayDraw.worldPerPixelAt(cam, p, viewport);

        if (!(ppw > 0D))
        {
            return;
        }

        latest = new java.lang.ref.WeakReference<>(this);

        double scale = scaleFor(viewport);
        int mode = gizmoMode(clip);
        boolean allowMove = mode == GizmoMath.GIZMO_MODE_MOVE || mode == GizmoMath.GIZMO_MODE_BOTH;
        boolean allowRotate = mode == GizmoMath.GIZMO_MODE_ROTATE || mode == GizmoMath.GIZMO_MODE_BOTH;
        double axisLen = GizmoMath.axisLength(scale) * ppw;
        double ringR = GizmoMath.ringRadius(scale) * ppw;
        double arrowLen = GizmoMath.arrowLength(scale) * ppw;
        double arrowRadius = GizmoMath.arrowRadius(scale) * ppw;
        double centerRadius = GizmoMath.centerRadius(scale) * ppw;
        WorldOverlayDraw.Batch batch = new WorldOverlayDraw.Batch(context, viewport, cam);
        boolean dragging = this.isDragging();
        int activeAxis = dragging ? this.dragAxis : this.hoverAxis;
        boolean activeRotate = dragging ? this.dragRotate : this.hoverRotate;
        boolean activePlane = dragging ? this.dragPlane : this.hoverPlane;

        try
        {
            if (allowRotate)
            {
                double camX = context.camera().getPos().x;
                double camY = context.camera().getPos().y;
                double camZ = context.camera().getPos().z;
                double[] world = new double[3];

                for (int a = 0; a < 3; a++)
                {
                    boolean highlight = activeAxis == a && activeRotate;
                    boolean dim = dragging && !highlight && activeRotate;
                    float[] base = a == 0 ? GizmoMath.COLOR_X : a == 1 ? GizmoMath.COLOR_Y : GizmoMath.COLOR_Z;
                    float[] tint = highlight ? GizmoMath.COLOR_HIGHLIGHT : base;
                    float dimFactor = dim ? 0.30F : 1F;
                    double prevX = 0D, prevY = 0D, prevZ = 0D;
                    boolean hasPrev = false;

                    for (int i = 0; i <= RING_SEGMENTS; i++)
                    {
                        double theta = (i % RING_SEGMENTS) * (Math.PI * 2D / RING_SEGMENTS);

                        ringWorld(p.x, p.y, p.z, ringR, a, theta, world);

                        double dot;

                        if (WorldOverlayDraw.isOrthographic(cam))
                        {
                            com.movablecamera.core.Vec3 toCam = com.movablecamera.core.OverlayMath.orthoCameraDirection(
                                cam.view.m02(), cam.view.m12(), cam.view.m22());

                            dot = (world[0] - p.x) * toCam.x + (world[1] - p.y) * toCam.y + (world[2] - p.z) * toCam.z;
                        }
                        else
                        {
                            dot = (world[0] - p.x) * (camX - p.x) + (world[1] - p.y) * (camY - p.y) + (world[2] - p.z) * (camZ - p.z);
                        }

                        float alpha = dot >= 0D ? 0.95F : 0.34F;

                        alpha *= dimFactor;

                        if (hasPrev)
                        {
                            float width = (highlight ? 3.2F : 2.0F) * (float) scale;

                            batch.line(prevX, prevY, prevZ, world[0], world[1], world[2], width + 1.8F * (float) scale, 0.09F, 0.125F, 0.165F, alpha * 0.55F);
                            batch.line(prevX, prevY, prevZ, world[0], world[1], world[2], width, tint[0], tint[1], tint[2], alpha);
                        }

                        prevX = world[0];
                        prevY = world[1];
                        prevZ = world[2];
                        hasPrev = true;
                    }
                }
            }

            if (allowMove)
            {
                double planeRadius = GizmoMath.PLANE_TWO_AXIS_PX * scale * ppw;
                float[] planeColor = activePlane ? GizmoMath.COLOR_HIGHLIGHT : GizmoMath.COLOR_XZ_PLANE;
                double[][] ring = {
                    {p.x + planeRadius, p.z},
                    {p.x, p.z - planeRadius},
                    {p.x - planeRadius, p.z},
                    {p.x, p.z + planeRadius}
                };

                batch.quad(
                    ring[0][0], p.y, ring[0][1], ring[1][0], p.y, ring[1][1],
                    ring[2][0], p.y, ring[2][1], ring[3][0], p.y, ring[3][1],
                    planeColor[0], planeColor[1], planeColor[2], activePlane ? 0.22F : 0.08F
                );

                for (int i = 0; i < 4; i++)
                {
                    double[] a = ring[i];
                    double[] b = ring[(i + 1) % 4];

                    batch.line(a[0], p.y, a[1], b[0], p.y, b[1], (activePlane ? 2.4F : 1.6F) * (float) scale,
                        planeColor[0], planeColor[1], planeColor[2], activePlane ? 1F : 0.8F);
                }

                for (int a = 0; a < 3; a++)
                {
                    double[] u = AXES[a];
                    boolean highlight = activeAxis == a && !activeRotate;
                    boolean dim = dragging && !highlight;
                    float[] base = a == 0 ? GizmoMath.COLOR_X : a == 1 ? GizmoMath.COLOR_Y : GizmoMath.COLOR_Z;
                    float[] color = highlight ? GizmoMath.COLOR_HIGHLIGHT : base;
                    float alpha = dim ? 0.30F : highlight ? 1F : 0.95F;
                    double tipX = p.x + u[0] * axisLen;
                    double tipY = p.y + u[1] * axisLen;
                    double tipZ = p.z + u[2] * axisLen;
                    double baseX = p.x + u[0] * (axisLen - arrowLen);
                    double baseY = p.y + u[1] * (axisLen - arrowLen);
                    double baseZ = p.z + u[2] * (axisLen - arrowLen);
                    float width = (float) ((highlight ? GizmoMath.HIGHLIGHT_LINE_WIDTH_PX : GizmoMath.LINE_WIDTH_PX) * scale);

                    /* Dim axes whose screen projection collapses (nearly along view). */
                    if (!this.project(p.x, p.y, p.z, cam, viewport, this.center2))
                    {
                        continue;
                    }

                    if (!this.project(tipX, tipY, tipZ, cam, viewport, this.tmp2))
                    {
                        continue;
                    }

                    if (!highlight && !GizmoMath.axisProjectable(this.center2.x, this.center2.y, this.tmp2.x, this.tmp2.y))
                    {
                        alpha *= 0.5F;
                    }

                    batch.line(p.x, p.y, p.z, baseX, baseY, baseZ, width + 2F * (float) scale, 0.09F, 0.125F, 0.165F, alpha * 0.85F);
                    batch.line(p.x, p.y, p.z, baseX, baseY, baseZ, width, color[0], color[1], color[2], alpha);
                    batch.cone(tipX, tipY, tipZ, baseX, baseY, baseZ, arrowRadius * 1.22D, 12, 0.09F, 0.125F, 0.165F, alpha * 0.85F);
                    batch.cone(tipX, tipY, tipZ, baseX, baseY, baseZ, arrowRadius, 12, color[0], color[1], color[2], alpha);
                }

                float[] centerColor = activePlane ? GizmoMath.COLOR_HIGHLIGHT : GizmoMath.COLOR_CENTER;

                batch.disc(p, centerRadius * 1.22D, 18, 0.09F, 0.125F, 0.165F, 0.9F);
                batch.disc(p, centerRadius, 18, centerColor[0], centerColor[1], centerColor[2], 1F);
            }
        }
        catch (RuntimeException e)
        {
            MovableCameraClientAddon.LOGGER.error("Anchor gizmo render failed", e);
        }
        finally
        {
            batch.finish();
        }
    }

    /* ------------------------------------------------------------ GUI overlay (labels + drag hint) */

    /**
     * Called by the preview overlay in the GUI pass: draws axis letters and the drag value hint for
     * the active manipulator. Text is rendered in the GUI channel, never as huge world geometry.
     */
    public static void renderGuiOverlay(UIContext context, UIFilmPreview preview)
    {
        AnchorGizmo gizmo = latest.get();

        if (gizmo == null || context == null || preview == null)
        {
            return;
        }

        UIFilmPanel panel = gizmo.panel();

        if (panel == null || !panel.hasParent() || panel.preview != preview || panel.getData() == null)
        {
            latest.clear();

            return;
        }

        MovableCameraClip clip = gizmo.activeGizmoClip();

        if (clip == null || !UIBaseMenu.shouldRenderAxes())
        {
            latest.clear();

            return;
        }

        Area viewport = panel.preview.getViewport();

        if (viewport == null || viewport.w <= 0 || viewport.h <= 0)
        {
            return;
        }

        if (gizmo.isDragging() && gizmo.dragMoved && MovableCameraSettings.showGizmoDragValues())
        {
            String hint;

            if (gizmo.dragHintIsRotate)
            {
                if (gizmo.dragRotateTangent)
                {
                    hint = String.format(Locale.ROOT, MCKeys.GIZMO_DRAG_TANGENT_FMT.get(), gizmo.hintAngle);
                }
                else
                {
                    String axisName = gizmo.dragAxis == 0 ? "X" : gizmo.dragAxis == 1 ? "Y" : "Z";

                    hint = String.format(Locale.ROOT, MCKeys.GIZMO_DRAG_ROT_FMT.get(), axisName, gizmo.hintAngle);
                }
            }
            else
            {
                hint = String.format(Locale.ROOT, MCKeys.GIZMO_DRAG_MOVE_FMT.get(), gizmo.hintDx, gizmo.hintDy, gizmo.hintDz);
            }

            context.batcher.textShadow(hint, context.mouseX + 14, context.mouseY - 12, 0xFFFFFFFF);
        }

        if (!MovableCameraSettings.showGizmoLabels() || viewport.w < 280 || viewport.h < 160)
        {
            return;
        }

        Camera cam = gizmo.buildCamera(panel);

        if (cam == null)
        {
            return;
        }

        float localTime = gizmo.localTimeAtCursor(clip);
        Rig anchor = gizmo.anchorWorldAt(clip, localTime);
        double ppw = WorldOverlayDraw.worldPerPixelAt(cam, anchor.x, anchor.y, anchor.z, viewport);

        if (!(ppw > 0D))
        {
            return;
        }

        int mode = gizmoMode(clip);
        boolean allowMove = mode == GizmoMath.GIZMO_MODE_MOVE || mode == GizmoMath.GIZMO_MODE_BOTH;
        boolean allowRotate = mode == GizmoMath.GIZMO_MODE_ROTATE || mode == GizmoMath.GIZMO_MODE_BOTH;
        double scale = scaleFor(viewport);
        double lenPx = allowMove ? GizmoMath.axisLength(scale) : GizmoMath.ringRadius(scale);
        String[] labels = {MCKeys.GIZMO_LABEL_X.get(), MCKeys.GIZMO_LABEL_Y.get(), MCKeys.GIZMO_LABEL_Z.get()};
        int[] colors = {0xFFFF5252, 0xFF58D86B, 0xFF4285FF};
        double[] xs = new double[3];
        double[] ys = new double[3];
        boolean[] ok = new boolean[3];
        Vector2d p = new Vector2d();

        for (int a = 0; a < 3; a++)
        {
            double[] u = AXES[a];

            if (!WorldOverlayDraw.project(anchor.x + u[0] * lenPx * ppw, anchor.y + u[1] * lenPx * ppw, anchor.z + u[2] * lenPx * ppw, cam, viewport, p))
            {
                continue;
            }

            double x = p.x + 5D;
            double y = p.y - 4D;

            if (x < viewport.x + 2 || x > viewport.x + viewport.w - 12 || y < viewport.y + 2 || y > viewport.y + viewport.h - 12)
            {
                continue;
            }

            boolean overlap = false;

            for (int j = 0; j < 3; j++)
            {
                if (ok[j] && Math.hypot(x - xs[j], y - ys[j]) < 14D)
                {
                    overlap = true;
                    break;
                }
            }

            if (overlap)
            {
                continue;
            }

            xs[a] = x;
            ys[a] = y;
            ok[a] = true;
            context.batcher.textShadow(labels[a], (float) x, (float) y, colors[a]);
        }
    }

    /** Tiny indirection so the pure ray/horizontal-plane helper stays in one place. */
    private static final class PlacementMathRay
    {
        static Vec3 rayHorizontalPlane(Vec3 origin, Vec3 dir, double planeY)
        {
            return com.movablecamera.core.PlacementMath.rayHorizontalPlane(origin, dir, planeY);
        }
    }
}
