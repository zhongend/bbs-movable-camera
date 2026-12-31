package com.movablecamera.client;

import com.movablecamera.clip.AnchorSegment;
import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.OverlayMath;
import com.movablecamera.core.Rig;
import com.movablecamera.core.RigMath;
import mchorse.bbs_mod.camera.Camera;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.settings.values.base.BaseValue;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.film.controller.UIFilmController;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.utils.Area;
import mchorse.bbs_mod.utils.clips.Clip;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import org.joml.Vector2d;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Blender-style 3D manipulator for the selected movable camera layer's root (anchor) in the film
 * preview: three world-axis translate arrows and three rotation rings around the anchor, drawn in
 * the world pass and hit-tested in screen space.
 *
 * <p><b>What is edited.</b> The manipulator always shows the anchor's world pose at the cursor tick
 * — the binding active there (base binding, or a binding switch if the cursor is inside one). A
 * translate drag adds along the world axis; a rotate drag turns the anchor's orientation around the
 * world axis through its own position. The desired world pose is then converted back into the
 * active binding's reference frame ({@code Offset = E(t)^-1 o World} for character bindings, the
 * world pose itself for world bindings), so dragging works identically in every reference mode and
 * the layer stays continuous.</p>
 */
public class AnchorGizmo
{
    private static final double HIT_RADIUS = 9.0D;
    private static final float AXIS_PIXELS = 72F;
    private static final float RING_PIXELS = 52F;
    private static final int RING_SEGMENTS = 48;

    private static final double[][] AXES = {{1D, 0D, 0D}, {0D, 1D, 0D}, {0D, 0D, 1D}};
    private static final float[][] COLORS = {
        {0.95F, 0.25F, 0.25F},
        {0.30F, 0.90F, 0.35F},
        {0.30F, 0.55F, 1.00F}
    };

    private final UIFilmController controller;

    private int dragAxis = -1;
    private boolean dragRotate;
    private int hoverAxis = -1;
    private boolean hoverRotate;

    /* Drag anchors (set at mouse-down; every update recomputes the target from these). */
    private Rig startWorld;
    private double startT;
    private double startAngle;
    private double lastAngle;
    private double accumulatedTheta;
    private double angleSign = 1D;
    private float dragTime;

    private final Vector2d project2 = new Vector2d();
    private final Vector2d tmp2 = new Vector2d();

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
        return this.dragAxis >= 0;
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
        MovableCameraClip clip = this.activeClip();

        return clip != null && OverlayMath.showGizmo(this.overlaysAllowed(), clip.showGizmo.get()) ? clip : null;
    }

    private float localTimeAtCursor(MovableCameraClip clip)
    {
        float t = this.panel().getCursor() - clip.tick.get();

        return Math.max(0F, Math.min(t, clip.duration.get()));
    }

    private Rig anchorWorldAt(MovableCameraClip clip, float localTime)
    {
        Film film = this.panel().getData();

        return clip.anchorWorldAt(localTime, false, MovableCameraClip.curveFrames(film, clip.tick.get() + localTime));
    }

    /* ------------------------------------------------------------ projection helpers */

    private boolean project(Vector3d world, Camera cam, Area viewport, Vector2d out)
    {
        return WorldOverlayDraw.project(world.x, world.y, world.z, cam, viewport, out);
    }

    /** World units per screen pixel at the given world point, or -1 when it is behind the camera. */
    private double pixelsToWorldAt(Vector3d point, Camera cam, Area viewport)
    {
        if (cam == null || viewport == null || viewport.w <= 0 || viewport.h <= 0)
        {
            return -1D;
        }

        Vector4f view = new Vector4f(
            (float) (point.x - cam.position.x),
            (float) (point.y - cam.position.y),
            (float) (point.z - cam.position.z),
            1F
        );

        cam.view.transform(view);

        double depth = -view.z;

        if (depth <= 0.05D)
        {
            return -1D;
        }

        float m11 = cam.projection.m11();

        if (!(m11 > 1E-4F))
        {
            m11 = 1.732F;
        }

        return 2D * depth / (viewport.h * m11);
    }

    private static double segmentDistance(double px, double py, double ax, double ay, double bx, double by)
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

    /* ------------------------------------------------------------ ring geometry */

    /** The two basis vectors spanning the rotation plane of an axis (right-handed: u -> v). */
    private static double[] ringU(int axis)
    {
        return AXES[(axis + 1) % 3];
    }

    private static double[] ringV(int axis)
    {
        return AXES[(axis + 2) % 3];
    }

    private static Vector3d ringPoint(Vector3d center, double radius, int axis, double theta)
    {
        double[] u = ringU(axis);
        double[] v = ringV(axis);
        double c = Math.cos(theta);
        double s = Math.sin(theta);

        return new Vector3d(
            center.x + radius * (c * u[0] + s * v[0]),
            center.y + radius * (c * u[1] + s * v[1]),
            center.z + radius * (c * u[2] + s * v[2])
        );
    }

    /* ------------------------------------------------------------ hit testing */

    /** Result of a screen-space hit test against the manipulator handles. */
    private static final class Hit
    {
        int axis = -1;
        boolean rotate;
        double distance = HIT_RADIUS;
        final Vector2d center = new Vector2d();
    }

    private Hit hitTest(MovableCameraClip clip, Camera cam, Area viewport, double mouseX, double mouseY)
    {
        Hit hit = new Hit();

        if (cam == null || viewport == null || viewport.w <= 0)
        {
            return hit;
        }

        float localTime = this.localTimeAtCursor(clip);
        Rig anchor = this.anchorWorldAt(clip, localTime);
        Vector3d p = new Vector3d(anchor.x, anchor.y, anchor.z);

        if (!this.project(p, cam, viewport, hit.center))
        {
            return hit;
        }

        double ppw = this.pixelsToWorldAt(p, cam, viewport);

        if (ppw <= 0D)
        {
            return hit;
        }

        /* Axis arrows. */
        for (int a = 0; a < 3; a++)
        {
            double[] u = AXES[a];
            Vector3d tip = new Vector3d(p.x + u[0] * ppw * AXIS_PIXELS, p.y + u[1] * ppw * AXIS_PIXELS, p.z + u[2] * ppw * AXIS_PIXELS);

            if (this.project(tip, cam, viewport, this.tmp2))
            {
                double d = segmentDistance(mouseX, mouseY, hit.center.x, hit.center.y, this.tmp2.x, this.tmp2.y);

                if (d < hit.distance)
                {
                    hit.distance = d;
                    hit.axis = a;
                    hit.rotate = false;
                }
            }
        }

        /* Rotation rings: distance to the projected closed polyline. */
        double ringWorld = ppw * RING_PIXELS;

        for (int a = 0; a < 3; a++)
        {
            Vector2d prev = null;
            double min = Double.MAX_VALUE;

            for (int i = 0; i <= RING_SEGMENTS; i++)
            {
                double theta = (i % RING_SEGMENTS) * (Math.PI * 2D / RING_SEGMENTS);
                Vector3d ringPoint = ringPoint(p, ringWorld, a, theta);
                Vector2d s = new Vector2d();

                if (this.project(ringPoint, cam, viewport, s))
                {
                    if (prev != null)
                    {
                        double d = segmentDistance(mouseX, mouseY, prev.x, prev.y, s.x, s.y);

                        if (d < min)
                        {
                            min = d;
                        }
                    }

                    prev = s;
                }
                else
                {
                    prev = null;
                }
            }

            if (min < hit.distance)
            {
                hit.distance = min;
                hit.axis = a;
                hit.rotate = true;
            }
        }

        return hit;
    }

    /* ------------------------------------------------------------ input hooks */

    public boolean click(UIContext context)
    {
        if (context.mouseButton != 0)
        {
            return false;
        }

        UIFilmPanel panel = this.panel();
        MovableCameraClip clip = this.activeGizmoClip();

        if (panel == null || clip == null)
        {
            return false;
        }

        Camera cam = panel.getCamera();
        Area viewport = panel.preview.getViewport();
        Hit hit = this.hitTest(clip, cam, viewport, context.mouseX, context.mouseY);

        if (hit.axis < 0)
        {
            return false;
        }

        float localTime = this.localTimeAtCursor(clip);
        Rig anchor = this.anchorWorldAt(clip, localTime);
        Vector3d p = new Vector3d(anchor.x, anchor.y, anchor.z);
        double ppw = this.pixelsToWorldAt(p, cam, viewport);

        panel.flushUndo();

        this.dragAxis = hit.axis;
        this.dragRotate = hit.rotate;
        this.dragTime = localTime;
        this.startWorld = anchor;

        if (!hit.rotate)
        {
            this.startT = this.axisParameter(p, AXES[hit.axis], context.mouseX, context.mouseY, cam, viewport, ppw);
        }
        else
        {
            this.startAngle = Math.atan2(context.mouseY - hit.center.y, context.mouseX - hit.center.x);
            this.lastAngle = this.startAngle;
            this.accumulatedTheta = 0D;
            this.angleSign = this.rotationScreenSign(p, ppw * RING_PIXELS, hit.axis, cam, viewport, hit.center);
        }

        this.hoverAxis = hit.axis;
        this.hoverRotate = hit.rotate;

        return true;
    }

    public boolean release(UIContext context)
    {
        if (!this.isDragging())
        {
            return false;
        }

        this.dragAxis = -1;
        this.startWorld = null;

        UIFilmPanel panel = this.panel();

        if (panel != null && panel.cameraEditor != null)
        {
            panel.cameraEditor.markLastUndoNoMerging();
        }

        return true;
    }

    public void cancel()
    {
        this.dragAxis = -1;
        this.startWorld = null;
        this.hoverAxis = -1;
    }

    /** Called every GUI frame while the preview renders. */
    public void update(UIContext context)
    {
        UIFilmPanel panel = this.panel();
        MovableCameraClip clip = this.activeGizmoClip();

        if (panel == null || clip == null || (this.isDragging() && panel.isRunning()))
        {
            this.cancel();

            return;
        }

        Camera cam = panel.getCamera();
        Area viewport = panel.preview.getViewport();

        if (!this.isDragging())
        {
            Hit hit = this.hitTest(clip, cam, viewport, context.mouseX, context.mouseY);

            this.hoverAxis = hit.axis;
            this.hoverRotate = hit.rotate;

            return;
        }

        if (cam == null || viewport == null || this.startWorld == null)
        {
            return;
        }

        Vector3d startPos = new Vector3d(this.startWorld.x, this.startWorld.y, this.startWorld.z);
        double ppw = this.pixelsToWorldAt(startPos, cam, viewport);

        if (ppw <= 0D)
        {
            return;
        }

        Rig target;

        if (!this.dragRotate)
        {
            double[] u = AXES[this.dragAxis];
            double now = this.axisParameter(startPos, u, context.mouseX, context.mouseY, cam, viewport, ppw);
            double delta = now - this.startT;

            target = this.startWorld.translate(u[0] * delta, u[1] * delta, u[2] * delta);
        }
        else
        {
            if (!this.project(startPos, cam, viewport, this.project2))
            {
                return;
            }

            double angle = Math.atan2(context.mouseY - this.project2.y, context.mouseX - this.project2.x);
            double step = Math.atan2(Math.sin(angle - this.lastAngle), Math.cos(angle - this.lastAngle));

            this.lastAngle = angle;
            this.accumulatedTheta += step * this.angleSign;

            target = rotateRigAroundWorldAxis(this.startWorld, AXES[this.dragAxis], this.accumulatedTheta);
        }

        this.applyWorldAnchor(clip, this.dragTime, target);
    }

    /* ------------------------------------------------------------ drag math */

    /**
     * World parameter t (distance along {@code axis} from {@code origin}) of the point on the axis
     * line closest to the mouse ray. Falls back to the projected axis when the axis is almost
     * parallel to the view direction.
     */
    private double axisParameter(Vector3d origin, double[] axis, int mouseX, int mouseY, Camera cam, Area viewport, double ppw)
    {
        Vector3f offset = new Vector3f();
        Vector3f direction = cam.getMouseRay(mouseX, mouseY, viewport.x, viewport.y, viewport.w, viewport.h, offset);

        double ox = cam.position.x + offset.x;
        double oy = cam.position.y + offset.y;
        double oz = cam.position.z + offset.z;

        double wx = origin.x - ox;
        double wy = origin.y - oy;
        double wz = origin.z - oz;

        double dx = direction.x;
        double dy = direction.y;
        double dz = direction.z;

        double b = axis[0] * dx + axis[1] * dy + axis[2] * dz;
        double d = axis[0] * wx + axis[1] * wy + axis[2] * wz;
        double e = dx * wx + dy * wy + dz * wz;
        double denom = 1D - b * b;

        if (denom > 1E-4D)
        {
            return (e * b - d) / denom;
        }

        /* Axis nearly along the view ray: use screen projection of the axis instead. */
        double len = ppw * AXIS_PIXELS;
        Vector3d tip = new Vector3d(origin.x + axis[0] * len, origin.y + axis[1] * len, origin.z + axis[2] * len);
        Vector2d s0 = new Vector2d();
        Vector2d s1 = new Vector2d();

        if (!this.project(origin, cam, viewport, s0) || !this.project(tip, cam, viewport, s1))
        {
            return 0D;
        }

        double sx = s1.x - s0.x;
        double sy = s1.y - s0.y;
        double l2 = sx * sx + sy * sy;

        if (l2 < 1E-6D)
        {
            return 0D;
        }

        double frac = ((mouseX - s0.x) * sx + (mouseY - s0.y) * sy) / l2;

        return frac * len;
    }

    /**
     * Whether increasing the world rotation angle about {@code axis} increases or decreases the
     * screen-space angle around the projected centre (screen Y points down).
     */
    private double rotationScreenSign(Vector3d center, double radiusWorld, int axis, Camera cam, Area viewport, Vector2d center2)
    {
        Vector3d a = ringPoint(center, radiusWorld, axis, 0D);
        Vector3d b = ringPoint(center, radiusWorld, axis, 0.2D);
        Vector2d sa = new Vector2d();
        Vector2d sb = new Vector2d();

        if (!this.project(a, cam, viewport, sa) || !this.project(b, cam, viewport, sb))
        {
            return 1D;
        }

        double cross = (sa.x - center2.x) * (sb.y - center2.y) - (sa.y - center2.y) * (sb.x - center2.x);

        return cross >= 0D ? 1D : -1D;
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
     * Writes the desired world anchor pose into whichever binding is active at {@code localTime}:
     * for character bindings the offset becomes {@code E(t)^-1 o target}, for world bindings the
     * target itself.
     */
    private void applyWorldAnchor(MovableCameraClip clip, float localTime, Rig targetWorld)
    {
        UIFilmPanel panel = this.panel();
        Film film = panel == null ? null : panel.getData();
        AnchorSegment segment = clip.segmentAt(localTime);
        int mode = segment != null ? segment.mode.get() : clip.anchorMode.get();
        String entityId = segment != null ? segment.entity.get() : clip.anchorEntity.get();
        boolean follow = segment != null ? segment.followPitch.get() : clip.followPitch.get();
        Rig reference = null;

        if (mode == MovableCameraClip.ANCHOR_ENTITY && entityId != null && !entityId.isEmpty() && film != null)
        {
            Replay replay = film.replays.getById(entityId);

            if (replay != null)
            {
                reference = MovableCameraClip.replayEntityFrame(replay, clip.tick.get() + localTime, follow);
            }
        }

        Rig offset = reference == null ? targetWorld : RigMath.relative(reference, targetWorld);
        boolean fallbackWorld = mode == MovableCameraClip.ANCHOR_ENTITY && reference == null;

        BaseValue.edit(clip, (c) ->
        {
            if (segment != null)
            {
                if (fallbackWorld)
                {
                    segment.mode.set(MovableCameraClip.ANCHOR_WORLD);
                    segment.entity.set("");
                    segment.slot.set(0);
                }

                segment.setOffset(offset);
            }
            else
            {
                if (fallbackWorld)
                {
                    clip.anchorMode.set(MovableCameraClip.ANCHOR_WORLD);
                    clip.anchorEntity.set("");
                    clip.anchorSlot.set(0);
                }

                clip.setBaseOffset(offset);
            }
        });
    }

    /* ------------------------------------------------------------ rendering */

    public void render(WorldRenderContext context, MovableCameraClip clip)
    {
        UIFilmPanel panel = this.panel();

        if (panel == null || clip == null || !OverlayMath.showGizmo(this.overlaysAllowed(), clip.showGizmo.get()))
        {
            return;
        }

        Camera cam = new Camera();

        cam.position.set(context.camera().getPos().x, context.camera().getPos().y, context.camera().getPos().z);
        cam.view.set(panel.lastView);
        cam.projection.set(panel.lastProjection);

        Area viewport = panel.preview.getViewport();

        if (viewport == null)
        {
            return;
        }

        float localTime = this.localTimeAtCursor(clip);
        Rig anchor = this.anchorWorldAt(clip, localTime);
        Vector3d p = new Vector3d(anchor.x, anchor.y, anchor.z);
        double ppw = this.pixelsToWorldAt(p, cam, viewport);

        if (ppw <= 0D)
        {
            return;
        }

        double axisLen = ppw * AXIS_PIXELS;
        double ringR = ppw * RING_PIXELS;
        WorldOverlayDraw.Batch batch = new WorldOverlayDraw.Batch(context, viewport, panel.lastProjection.m11());
        boolean dragging = this.isDragging();

        /* Rotation rings first, so axis handles draw over them. */
        for (int a = 0; a < 3; a++)
        {
            boolean highlight = dragging ? (this.dragRotate && this.dragAxis == a) : (this.hoverRotate && this.hoverAxis == a);
            float[] color = COLORS[a];
            float bright = highlight ? 1.0F : 0.55F;
            float width = highlight ? 3.4F : 2.2F;
            Vector3d prev = null;

            for (int i = 0; i <= RING_SEGMENTS; i++)
            {
                double theta = (i % RING_SEGMENTS) * (Math.PI * 2D / RING_SEGMENTS);
                Vector3d point = ringPoint(p, ringR, a, theta);

                if (prev != null)
                {
                    batch.line(prev, point, width, color[0] * bright, color[1] * bright, color[2] * bright, 0.95F);
                }

                prev = point;
            }
        }

        /* Translate arrows: shaft plus a box head at the tip. */
        for (int a = 0; a < 3; a++)
        {
            double[] u = AXES[a];
            boolean highlight = dragging ? (!this.dragRotate && this.dragAxis == a) : (this.hoverAxis == a && !this.hoverRotate);
            float[] color = COLORS[a];
            float bright = highlight ? 1.0F : 0.85F;
            float width = highlight ? 4.0F : 3.0F;
            Vector3d tip = new Vector3d(p.x + u[0] * axisLen, p.y + u[1] * axisLen, p.z + u[2] * axisLen);

            batch.line(p, tip, width, color[0] * bright, color[1] * bright, color[2] * bright, 1F);
            batch.box(tip, highlight ? 11F : 9F, color[0] * bright, color[1] * bright, color[2] * bright, 1F);
        }

        /* Pivot dot. */
        batch.box(p, 6F, 1F, 1F, 1F, 0.95F);
        batch.finish();
    }
}
