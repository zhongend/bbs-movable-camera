package com.movablecamera.core;

/**
 * Pure Gizmo math shared by both the layer manipulator and the placement stage: screen-pixel sizes
 * in logical GUI pixels, projection-agnostic world-per-pixel, shared hit tolerances, grid-snapped
 * drag increments and plane-based rotation angles. No BBS/Minecraft/JOML types, so plain-JVM
 * tests exercise the exact same methods the renderer and hit-testers call.
 */
public final class GizmoMath
{
    /* Default sizes in logical GUI pixels (all multiplied by the user size scale). */
    public static final double AXIS_LENGTH_PX = 72D;
    public static final double RING_RADIUS_PX = 52D;
    public static final double LINE_WIDTH_PX = 2.5D;
    public static final double HIGHLIGHT_LINE_WIDTH_PX = 4D;
    public static final double ARROW_LENGTH_PX = 14D;
    public static final double ARROW_RADIUS_PX = 7D;
    public static final double CENTER_RADIUS_PX = 9D;
    public static final double HIT_TOLERANCE_PX = 7D;
    public static final double DRAG_THRESHOLD_PX = 3D;
    public static final double PLANE_TWO_AXIS_PX = 26D;

    /* Default colours from the unified visual language. */
    public static final float[] COLOR_X = {1F, 0.322F, 0.322F};
    public static final float[] COLOR_Y = {0.345F, 0.847F, 0.420F};
    public static final float[] COLOR_Z = {0.259F, 0.522F, 1.000F};
    public static final float[] COLOR_CENTER = {0.961F, 0.961F, 0.961F};
    public static final float[] COLOR_HIGHLIGHT = {1F, 0.835F, 0.310F};
    public static final float[] COLOR_OUTLINE = {0.090F, 0.125F, 0.165F};
    public static final float[] COLOR_XZ_PLANE = {1F, 0.835F, 0.310F};

    public static final int GIZMO_MODE_MOVE = 0;
    public static final int GIZMO_MODE_ROTATE = 1;
    public static final int GIZMO_MODE_BOTH = 2;

    private GizmoMath()
    {}

    /** Clamps the user size scale into its supported range (0.5 .. 1.5). */
    public static double clampScale(double scale)
    {
        if (Double.isNaN(scale) || Double.isInfinite(scale))
        {
            return 1D;
        }

        return Math.max(0.5D, Math.min(1.5D, scale));
    }

    /**
     * Effective Gizmo scale for a viewport: the user scale with a continuous shrink on small
     * viewports (below 260px) so handles never swallow the whole frame. The curve is continuous
     * at 260px (factor 1.0) and bottoms out at factor 0.45 on tiny viewports.
     */
    public static double effectiveScale(double userScale, int viewportWidth, int viewportHeight)
    {
        double scale = clampScale(userScale);
        int min = Math.min(Math.max(0, viewportWidth), Math.max(0, viewportHeight));

        if (min > 0 && min < 260)
        {
            scale *= Math.max(0.45D, min / 260D);
        }

        return scale;
    }

    public static double axisLength(double scale)
    {
        return AXIS_LENGTH_PX * clampScale(scale);
    }

    public static double ringRadius(double scale)
    {
        return RING_RADIUS_PX * clampScale(scale);
    }

    public static double arrowLength(double scale)
    {
        return ARROW_LENGTH_PX * clampScale(scale);
    }

    public static double arrowRadius(double scale)
    {
        return ARROW_RADIUS_PX * clampScale(scale);
    }

    public static double centerRadius(double scale)
    {
        return CENTER_RADIUS_PX * clampScale(scale);
    }

    public static double hitTolerance(double scale)
    {
        return Math.max(4D, HIT_TOLERANCE_PX * clampScale(scale));
    }

    /** Drag only begins after the mouse has moved this many logical pixels from the press point. */
    public static boolean exceedsDragThreshold(int startX, int startY, int mouseX, int mouseY)
    {
        double dx = mouseX - startX;
        double dy = mouseY - startY;

        return dx * dx + dy * dy >= DRAG_THRESHOLD_PX * DRAG_THRESHOLD_PX;
    }

    /**
     * Whether an axis projected segment is long enough to drag reliably. Nearly view-aligned axes
     * collapse to a dot on screen and cannot produce stable motion.
     */
    public static boolean axisProjectable(double centerX, double centerY, double tipX, double tipY)
    {
        double dx = tipX - centerX;
        double dy = tipY - centerY;

        return dx * dx + dy * dy >= 36D;
    }

    /** Screen-space point-to-segment distance. */
    public static double segmentDistance(double px, double py, double ax, double ay, double bx, double by)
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

    /** Even-odd point-in-polygon for a projected convex/concave polygon. */
    public static boolean pointInPolygon(double px, double py, double[] xs, double[] ys, int count)
    {
        if (xs == null || ys == null || count < 3)
        {
            return false;
        }

        boolean inside = false;

        for (int i = 0, j = count - 1; i < count; j = i++)
        {
            double xi = xs[i], yi = ys[i];
            double xj = xs[j], yj = ys[j];

            boolean intersects = ((yi > py) != (yj > py))
                && (px < (xj - xi) * (py - yi) / (yj - yi + 0.0D) + xi);

            if (intersects)
            {
                inside = !inside;
            }
        }

        return inside;
    }

    /**
     * New placement after a drag: {@code base + snap(delta)}. Grid snapping never re-quantises the
     * original precise base coordinate, so clicking without moving keeps the exact starting value
     * and a snapped drag stays relative to the untouched precise position.
     */
    public static double snappedPlacement(double base, double rawDelta, double step)
    {
        return base + PlacementMath.applySnap(rawDelta, step);
    }

    public static Vec3 snappedPlacement(Vec3 base, Vec3 rawDelta, double snapStep, boolean[] axes)
    {
        double dx = axes == null || axes[0] ? PlacementMath.applySnap(rawDelta.x, snapStep) : 0D;
        double dy = axes == null || axes[1] ? PlacementMath.applySnap(rawDelta.y, snapStep) : 0D;
        double dz = axes == null || axes[2] ? PlacementMath.applySnap(rawDelta.z, snapStep) : 0D;

        return new Vec3(base.x + dx, base.y + dy, base.z + dz);
    }

    /**
     * Intersects a ray with an arbitrary plane through {@code planePoint} whose unit normal is
     * {@code normal}. Returns null when the ray is parallel or the hit lies behind the origin.
     */
    public static Vec3 rayPlane(Vec3 rayOrigin, Vec3 rayDir, Vec3 planePoint, Vec3 normal)
    {
        if (rayOrigin == null || rayDir == null || planePoint == null || normal == null)
        {
            return null;
        }

        double denom = rayDir.x * normal.x + rayDir.y * normal.y + rayDir.z * normal.z;

        if (Math.abs(denom) < 1E-5D)
        {
            return null;
        }

        double px = planePoint.x - rayOrigin.x;
        double py = planePoint.y - rayOrigin.y;
        double pz = planePoint.z - rayOrigin.z;
        double t = (px * normal.x + py * normal.y + pz * normal.z) / denom;

        if (t < 0D || !LensCalibration.finite(t))
        {
            return null;
        }

        return new Vec3(rayOrigin.x + rayDir.x * t, rayOrigin.y + rayDir.y * t, rayOrigin.z + rayDir.z * t);
    }

    /** Unit direction from {@code center} to {@code point}; null when degenerate. */
    public static Vec3 unitFrom(Vec3 center, Vec3 point)
    {
        if (center == null || point == null)
        {
            return null;
        }

        double x = point.x - center.x;
        double y = point.y - center.y;
        double z = point.z - center.z;
        double len = Math.sqrt(x * x + y * y + z * z);

        if (!(len > 1E-8D) || !LensCalibration.finite(len))
        {
            return null;
        }

        return new Vec3(x / len, y / len, z / len);
    }

    /**
     * Signed rotation delta (radians) taking {@code previous} to {@code current} around {@code axis}
     * (right-handed, unit axis): {@code atan2(dot(axis, cross(prev, cur)), dot(prev, cur))}.
     * Always in {@code (-PI, PI]}; continuous across the +/-180 degree seam.
     */
    public static double signedAngleDelta(Vec3 previous, Vec3 current, Vec3 axis)
    {
        if (previous == null || current == null || axis == null)
        {
            return 0D;
        }

        double cx = previous.y * current.z - previous.z * current.y;
        double cy = previous.z * current.x - previous.x * current.z;
        double cz = previous.x * current.y - previous.y * current.x;
        double dotCross = axis.x * cx + axis.y * cy + axis.z * cz;
        double dot = previous.x * current.x + previous.y * current.y + previous.z * current.z;
        double angle = Math.atan2(dotCross, dot);

        return LensCalibration.finite(angle) ? angle : 0D;
    }

    /**
     * Rotation angle of a hit point around a rotation axis relative to a start direction, using the
     * 3D plane method: both directions are projections of the hit points onto the rotation plane.
     * Supports multi-turn accumulation via {@link #signedAngleDelta} called per mouse move.
     */
    public static double rotationDelta(Vec3 center, Vec3 axis, Vec3 previousHit, Vec3 currentHit)
    {
        Vec3 prev = unitFrom(center, previousHit);
        Vec3 cur = unitFrom(center, currentHit);

        if (prev == null || cur == null || axis == null)
        {
            return 0D;
        }

        return signedAngleDelta(prev, cur, axis);
    }

    /** Rotates a point around the given axis through {@code center} (Rodrigues). */
    public static Vec3 rotateAround(Vec3 point, Vec3 center, Vec3 axis, double angle)
    {
        double x = point.x - center.x;
        double y = point.y - center.y;
        double z = point.z - center.z;
        double c = Math.cos(angle);
        double s = Math.sin(angle);
        double ax = axis.x, ay = axis.y, az = axis.z;
        double dot = ax * x + ay * y + az * z;

        double rx = x * c + (ay * z - az * y) * s + ax * dot * (1D - c);
        double ry = y * c + (az * x - ax * z) * s + ay * dot * (1D - c);
        double rz = z * c + (ax * y - ay * x) * s + az * dot * (1D - c);

        return new Vec3(center.x + rx, center.y + ry, center.z + rz);
    }

    /**
     * Score for an axis arrow hit: smaller is nearer; {@link Double#MAX_VALUE} when the axis is not
     * pickable (parallel to view / collapse) or the mouse is outside the head/shaft tolerance.
     * Production hit tests call this so drawing-scale, tolerance and priority are one rule.
     */
    public static double arrowHitScore(double mx, double my, double cx, double cy, double baseX, double baseY, double tipX, double tipY, double arrowRadius, double tolerance)
    {
        if (!axisProjectable(cx, cy, tipX, tipY))
        {
            return Double.MAX_VALUE;
        }

        double dTip = Math.hypot(mx - tipX, my - tipY);
        double dHead = segmentDistance(mx, my, baseX, baseY, tipX, tipY);

        if (dTip > arrowRadius + tolerance * 0.5D && dHead > arrowRadius * 0.8D + tolerance * 0.35D)
        {
            return Double.MAX_VALUE;
        }

        return Math.min(dTip, dHead) - 2D;
    }

    /** Whether the mouse is on the axis shaft (projectable axis only). */
    public static boolean shaftHit(double mx, double my, double cx, double cy, double baseX, double baseY, double tipX, double tipY, double tolerance, double scale)
    {
        if (!axisProjectable(cx, cy, tipX, tipY))
        {
            return false;
        }

        return segmentDistance(mx, my, cx, cy, baseX, baseY) <= tolerance + 1.5D * scale;
    }

    /** Dedicated center-handle hit area. */
    public static boolean centerHit(double mx, double my, double cx, double cy, double centerRadius, double tolerance)
    {
        return Math.hypot(mx - cx, my - cy) <= centerRadius + tolerance * 0.75D;
    }

    /** Placement XZ drag result: {@code base + snapped(current - start)} (snap 0 = free move). */
    public static Vec3 horizontalDrag(Vec3 base, Vec3 startHit, Vec3 currentHit, double snapStep)
    {
        if (base == null || startHit == null || currentHit == null)
        {
            return base == null ? new Vec3(0D, 0D, 0D) : new Vec3(base.x, base.y, base.z);
        }

        double dx = PlacementMath.applySnap(currentHit.x - startHit.x, snapStep);
        double dz = PlacementMath.applySnap(currentHit.z - startHit.z, snapStep);

        return new Vec3(base.x + dx, base.y, base.z + dz);
    }

    /** Identity check used by drag target locking (recorded object must still be the live target). */
    public static boolean sameTarget(Object recorded, Object current)
    {
        return recorded != null && recorded == current;
    }

    /** Identity (==) membership check — never relies on value equals() for replaced instances. */
    public static boolean containsIdentity(java.util.List<?> list, Object target)
    {
        if (list == null || target == null)
        {
            return false;
        }

        for (Object item : list)
        {
            if (item == target)
            {
                return true;
            }
        }

        return false;
    }

    /**
     * Pure handle hit/start gate: F8 visibility, viewport containment and HUD exclusion in one rule.
     * When axesVisible (F8 / hold-hide) is false, Gizmo is never pickable.
     */
    public static boolean handleHitAllowed(boolean axesVisible, boolean insideViewport, boolean insideHud)
    {
        return axesVisible && insideViewport && !insideHud;
    }

    /** Pure undo commit decision for a Gizmo drag release. */
    public static boolean shouldCommitDragUndo(boolean dragMoved, boolean dragWrote, boolean netChanged, boolean targetValid)
    {
        return dragMoved && dragWrote && netChanged && targetValid;
    }

    /** Whether two Rig poses differ beyond eps in position or angle (used to skip redundant writes). */
    public static boolean rigDiffers(Rig a, Rig b, double eps)
    {
        if (a == null || b == null)
        {
            return a != b;
        }

        return Math.abs(a.x - b.x) > eps || Math.abs(a.y - b.y) > eps || Math.abs(a.z - b.z) > eps
            || Math.abs(a.yaw - b.yaw) > eps || Math.abs(a.pitch - b.pitch) > eps || Math.abs(a.roll - b.roll) > eps;
    }

    /* Rotation plane near-parallel handling constants. */
    public static final double PLANE_PARALLEL_LOW_SIN = 0.12D;
    public static final double PLANE_PARALLEL_HIGH_SIN = 0.25D;
    public static final double TANGENT_MAX_STEP_RAD = 0.8D;
    public static final double ROTATION_SAFETY_STEP_RAD = 1.2D;

    /** Absolute normalized dot product between ray direction and plane normal: sine of angle to plane. */
    public static double planeRaySin(Vec3 rayDir, Vec3 planeNormal)
    {
        if (rayDir == null || planeNormal == null)
        {
            return 0D;
        }

        double rl = Math.sqrt(rayDir.x * rayDir.x + rayDir.y * rayDir.y + rayDir.z * rayDir.z);
        double nl = Math.sqrt(planeNormal.x * planeNormal.x + planeNormal.y * planeNormal.y + planeNormal.z * planeNormal.z);

        if (!(rl > 1E-9D) || !(nl > 1E-9D) || !LensCalibration.finite(rl) || !LensCalibration.finite(nl))
        {
            return 0D;
        }

        double dot = Math.abs(rayDir.x * planeNormal.x + rayDir.y * planeNormal.y + rayDir.z * planeNormal.z) / (rl * nl);

        return LensCalibration.finite(dot) ? Math.min(1D, dot) : 0D;
    }

    /**
     * Projection-corrected screen-tangent rotation increment (radians) for near-parallel rays.
     * tanScreenX/Y is the projected screen direction of positive world rotation about the axis at
     * the reference point; mouse delta along that tangent divided by ring screen radius gives
     * positive right-hand rotation. Clamped and NaN-safe so parallel views never explode or jump.
     */
    public static double tangentRotationDelta(double mouseDx, double mouseDy, double tanScreenX, double tanScreenY, double referenceRadians)
    {
        if (!LensCalibration.finite(mouseDx) || !LensCalibration.finite(mouseDy)
            || !LensCalibration.finite(tanScreenX) || !LensCalibration.finite(tanScreenY)
            || !LensCalibration.finite(referenceRadians) || referenceRadians <= 0D)
        {
            return 0D;
        }

        double tLen = Math.hypot(tanScreenX, tanScreenY);

        if (tLen < 1E-4D)
        {
            return 0D;
        }

        double unitTx = tanScreenX / tLen;
        double unitTy = tanScreenY / tLen;
        double delta = ((mouseDx * unitTx + mouseDy * unitTy) / tLen) * referenceRadians;

        if (!LensCalibration.finite(delta))
        {
            return 0D;
        }

        return Math.max(-TANGENT_MAX_STEP_RAD, Math.min(TANGENT_MAX_STEP_RAD, delta));
    }

    /** Unit direction in rotation plane from view ray projected perpendicular to axis (fallback ref). */
    public static Vec3 planeFallbackDirection(Vec3 rayDir, Vec3 axis, Vec3 fallback)
    {
        if (rayDir != null && axis != null)
        {
            double dot = rayDir.x * axis.x + rayDir.y * axis.y + rayDir.z * axis.z;
            double vx = rayDir.x - axis.x * dot;
            double vy = rayDir.y - axis.y * dot;
            double vz = rayDir.z - axis.z * dot;
            double len = Math.sqrt(vx * vx + vy * vy + vz * vz);

            if (len > 1E-6D && LensCalibration.finite(len))
            {
                return new Vec3(vx / len, vy / len, vz / len);
            }
        }

        if (fallback != null)
        {
            return fallback;
        }

        /* Axis-parallel view ray degenerate safety: any perpendicular basis vector. */
        double ax = Math.abs(axis == null ? 0D : axis.x);
        Vec3 other = ax < 0.9D ? new Vec3(1D, 0D, 0D) : new Vec3(0D, 1D, 0D);
        Vec3 ref = fallback != null ? fallback : other;
        if (axis == null)
        {
            return ref;
        }

        double d2 = ref.x * axis.x + ref.y * axis.y + ref.z * axis.z;
        double x2 = ref.x - axis.x * d2, y2 = ref.y - axis.y * d2, z2 = ref.z - axis.z * d2;
        double l2 = Math.max(1E-9D, Math.sqrt(x2 * x2 + y2 * y2 + z2 * z2));

        return new Vec3(x2 / l2, y2 / l2, z2 / l2);
    }

    /** Unit axis cross product: positive right-hand tangent direction for rotating uRef around axis. */
    public static Vec3 rotationTangentWorld(Vec3 axis, Vec3 uRef)
    {
        if (axis == null || uRef == null)
        {
            return new Vec3(0D, 0D, 1D);
        }

        Vec3 t = new Vec3(
            axis.y * uRef.z - axis.z * uRef.y,
            axis.z * uRef.x - axis.x * uRef.z,
            axis.x * uRef.y - axis.y * uRef.x
        );
        double len = t.length();

        return len > 1E-9D ? t.scale(1D / len) : new Vec3(0D, 0D, 1D);
    }

    /** Smoothly blends reliable 3D plane delta with tangent fallback delta by plane-ray sine. */
    public static double blendedRotationDelta(double delta3D, double deltaTangent, double sinCur)
    {
        double d3 = LensCalibration.finite(delta3D) ? delta3D : 0D;
        double dt = LensCalibration.finite(deltaTangent) ? deltaTangent : 0D;
        double t = (sinCur - PLANE_PARALLEL_LOW_SIN) / (PLANE_PARALLEL_HIGH_SIN - PLANE_PARALLEL_LOW_SIN);

        t = Math.max(0D, Math.min(1D, t));
        double w = t * t * (3D - 2D * t); /* smoothstep */

        double combined = w * d3 + (1D - w) * dt;

        if (!LensCalibration.finite(combined))
        {
            return 0D;
        }

        return Math.max(-ROTATION_SAFETY_STEP_RAD, Math.min(ROTATION_SAFETY_STEP_RAD, combined));
    }

    /** Lowers pick priority (increases effective hit distance) for edge-on rotation rings. */
    public static double ringEdgeOnPriorityPenalty(double planeRaySinValue)
    {
        double s = Math.max(0D, Math.min(1D, planeRaySinValue));

        if (s >= 0.15D)
        {
            return 1D;
        }

        return 1D + (0.15D - s) / 0.15D;
    }

    /** Whether two colors differ mainly by alpha/emphasis (helper for renderers). */
    public static float scaleChannel(float value, float factor)
    {
        return Math.max(0F, Math.min(1F, value * factor));
    }

    /**
     * Pure perspective screen projection matching BBS's view matrix {@code Rz(roll)*Rx(pitch)*Ry(yaw)}
     * and JOML {@code perspective(fov, vpW/vpH, ...)} followed by NDC-to-viewport mapping used by
     * {@code WorldOverlayDraw.project}. Returns {@code {screenX, screenY, viewDepth}} or null when the
     * point is at/behind the camera plane or parameters are invalid.
     */
    public static double[] projectPerspective(Vec3 point, Vec3 camPos, double yawDeg, double pitchDeg, double rollDeg,
        double fovDeg, int vpX, int vpY, int vpW, int vpH)
    {
        if (point == null || camPos == null || vpW <= 0 || vpH <= 0 || !(fovDeg > 1D && fovDeg < 179D))
        {
            return null;
        }

        double[] r = RigMath.view(yawDeg, pitchDeg, rollDeg);
        double dx = point.x - camPos.x;
        double dy = point.y - camPos.y;
        double dz = point.z - camPos.z;
        double vx = r[0] * dx + r[1] * dy + r[2] * dz;
        double vy = r[3] * dx + r[4] * dy + r[5] * dz;
        double vz = r[6] * dx + r[7] * dy + r[8] * dz;
        double depth = -vz;

        if (!(depth > 1E-3D) || !LensCalibration.finite(depth))
        {
            return null;
        }

        double m11 = 1D / Math.tan(Math.toRadians(fovDeg) * 0.5D);
        double m00 = m11 * vpH / (double) vpW;
        double nx = vx * m00 / depth;
        double ny = vy * m11 / depth;

        return new double[] {vpX + (nx * 0.5D + 0.5D) * vpW, vpY + (0.5D - ny * 0.5D) * vpH, depth};
    }

    /** Number of doubles per part in the array returned by {@link #footprintParts}: x, y, w, h, kind. */
    public static final int PART_STRIDE = 5;

    public static final int PART_HANDLE = 1;
    public static final int PART_SHAFT = 2;
    public static final int PART_LABEL = 3;

    /**
     * Builds the Gizmo's actual 2D screen footprint from the same projected points used by drawing
     * and hit-testing. Covers center handle, XYZ shafts, arrowheads, diamond plane bounds and optional
     * axis labels plus their pick tolerances. Flat array with stride {@link #PART_STRIDE}; elements 0..3
     * are {x, y, w, h} and element 4 is the part kind. Zero-size entries are skipped by consumers.
     */
    public static double[] footprintParts(double cx, double cy,
        double[] tipX, double[] tipY, boolean[] tipOk,
        double[] baseX, double[] baseY,
        double[] diamondX, double[] diamondY, int diamondCount, boolean diamondOk,
        double scale, boolean labels, int viewportWidth, int viewportHeight)
    {
        double sc = clampScale(scale);
        double tol = hitTolerance(scale);
        double cr = centerRadius(scale);
        double ar = arrowRadius(scale);
        double lw = LINE_WIDTH_PX * sc;

        double rCenter = Math.max(cr * 1.22D, cr + tol * 0.75D) + 2D;
        double padShaft = Math.max(lw * 0.5D + 1.5D * sc, tol + 1.5D * sc) + 2D;
        double rHead = Math.max(ar * 1.22D, ar + tol * 0.5D) + 2D;
        boolean drawLabels = labels && viewportWidth >= 280 && viewportHeight >= 160;

        /* Worst case: center (1) + 3 shafts (3) + 3 heads (3) + 3 labels (3) + diamond (1) = 11 parts. */
        double[] out = new double[11 * PART_STRIDE];
        int n = 0;

        n = writePart(out, n, cx - rCenter, cy - rCenter, 2D * rCenter, 2D * rCenter, PART_HANDLE);

        if (tipX != null && baseX != null && tipY != null && baseY != null)
        {
            int len = Math.min(tipX.length, Math.min(baseX.length, Math.min(tipY.length, baseY.length)));

            for (int i = 0; i < Math.min(3, len); i++)
            {
                if (tipOk != null && i < tipOk.length && !tipOk[i])
                {
                    continue;
                }

                double x0 = cx;
                double y0 = cy;
                double x1 = baseX[i];
                double y1 = baseY[i];

                n = writePart(out, n, Math.min(x0, x1) - padShaft, Math.min(y0, y1) - padShaft,
                    Math.abs(x1 - x0) + 2D * padShaft, Math.abs(y1 - y0) + 2D * padShaft, PART_SHAFT);
            }

            for (int i = 0; i < Math.min(3, len); i++)
            {
                if (tipOk != null && i < tipOk.length && !tipOk[i])
                {
                    continue;
                }

                n = writePart(out, n, tipX[i] - rHead, tipY[i] - rHead, 2D * rHead, 2D * rHead, PART_HANDLE);

                if (drawLabels)
                {
                    n = writePart(out, n, tipX[i] + 3D, tipY[i] - 5D, 11D, 12D, PART_LABEL);
                }
            }
        }

        if (diamondOk && diamondX != null && diamondY != null && diamondCount >= 3)
        {
            int count = Math.min(diamondCount, Math.min(diamondX.length, diamondY.length));
            double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;

            for (int i = 0; i < count; i++)
            {
                minX = Math.min(minX, diamondX[i]);
                maxX = Math.max(maxX, diamondX[i]);
                minY = Math.min(minY, diamondY[i]);
                maxY = Math.max(maxY, diamondY[i]);
            }

            if (count >= 3 && minX <= maxX)
            {
                n = writePart(out, n, minX - 2D, minY - 2D, (maxX - minX) + 4D, (maxY - minY) + 4D, PART_SHAFT);
            }
        }

        if (n == out.length)
        {
            return out;
        }

        double[] trimmed = new double[n];
        System.arraycopy(out, 0, trimmed, 0, n);

        return trimmed;
    }

    private static int writePart(double[] out, int offset, double x, double y, double w, double h, int kind)
    {
        if (offset + PART_STRIDE > out.length)
        {
            return offset;
        }

        out[offset] = x;
        out[offset + 1] = y;
        out[offset + 2] = w;
        out[offset + 3] = h;
        out[offset + 4] = kind;

        return offset + PART_STRIDE;
    }

    /**
     * Pure pose-based Gizmo footprint (perspective): computes exact 3D axis/diamond world offsets from
     * world-per-pixel at the Gizmo origin, projects them and delegates to {@link #footprintParts}.
     * Used by kernel tests; production placement projects via the rendered view/projection matrices
     * and calls {@link #footprintParts} directly.
     */
    public static double[] footprintForPose(Vec3 origin, Vec3 camPos, double yawDeg, double pitchDeg, double fovDeg,
        int vpX, int vpY, int vpW, int vpH, double userScale, boolean labels)
    {
        if (origin == null || camPos == null || vpW <= 0 || vpH <= 0)
        {
            return new double[0];
        }

        double[] c = projectPerspective(origin, camPos, yawDeg, pitchDeg, 0D, fovDeg, vpX, vpY, vpW, vpH);

        if (c == null)
        {
            return new double[0];
        }

        double scale = effectiveScale(userScale, vpW, vpH);
        double m11 = 1D / Math.tan(Math.toRadians(fovDeg) * 0.5D);
        double ppw = OverlayMath.worldPerPixel(c[2], vpH, m11, false);

        if (!(ppw > 0D))
        {
            return new double[0];
        }

        double axisLen = axisLength(scale);
        double arrowLen = arrowLength(scale);
        double[] tipX = new double[3], tipY = new double[3], baseX = new double[3], baseY = new double[3];
        boolean[] tipOk = new boolean[3];
        double[][] dirs = {{1D, 0D, 0D}, {0D, 1D, 0D}, {0D, 0D, 1D}};

        for (int i = 0; i < 3; i++)
        {
            double[] u = dirs[i];
            Vec3 tipW = new Vec3(origin.x + u[0] * ppw * axisLen, origin.y + u[1] * ppw * axisLen, origin.z + u[2] * ppw * axisLen);
            Vec3 baseW = new Vec3(origin.x + u[0] * ppw * (axisLen - arrowLen), origin.y + u[1] * ppw * (axisLen - arrowLen), origin.z + u[2] * ppw * (axisLen - arrowLen));
            double[] t = projectPerspective(tipW, camPos, yawDeg, pitchDeg, 0D, fovDeg, vpX, vpY, vpW, vpH);
            double[] b = projectPerspective(baseW, camPos, yawDeg, pitchDeg, 0D, fovDeg, vpX, vpY, vpW, vpH);

            if (t != null && b != null)
            {
                tipX[i] = t[0];
                tipY[i] = t[1];
                baseX[i] = b[0];
                baseY[i] = b[1];
                tipOk[i] = true;
            }
        }

        double pr = ppw * PLANE_TWO_AXIS_PX * scale;
        Vec3[] corners = {
            new Vec3(origin.x + pr, origin.y, origin.z),
            new Vec3(origin.x, origin.y, origin.z - pr),
            new Vec3(origin.x - pr, origin.y, origin.z),
            new Vec3(origin.x, origin.y, origin.z + pr)
        };
        double[] dx = new double[4], dy = new double[4];
        boolean diamondOk = true;

        for (int i = 0; i < 4; i++)
        {
            double[] p = projectPerspective(corners[i], camPos, yawDeg, pitchDeg, 0D, fovDeg, vpX, vpY, vpW, vpH);

            if (p == null)
            {
                diamondOk = false;
                break;
            }

            dx[i] = p[0];
            dy[i] = p[1];
        }

        return footprintParts(c[0], c[1], tipX, tipY, tipOk, baseX, baseY, dx, dy, 4, diamondOk, scale, labels, vpW, vpH);
    }
}
