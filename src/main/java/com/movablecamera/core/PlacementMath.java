package com.movablecamera.core;

import java.util.List;

/**
 * Pure placement-stage geometry: ray/axis closest-point parameters, ray/ground-plane intersections,
 * step snapping and bird's-eye camera poses. Free of BBS/Minecraft types for plain-JVM tests.
 */
public final class PlacementMath
{
    private PlacementMath()
    {}

    /**
     * Parameter {@code t} along an axis line {@code O + t*A} ({@code A} unit) closest to the mouse ray
     * {@code R + s*D} ({@code D} unit). Falls back to projecting the ray origin onto the axis when
     * the axis is nearly parallel to the view ray or the closest ray point lies behind the origin.
     */
    public static double rayAxisParameter(Vec3 axisOrigin, Vec3 axisDir, Vec3 rayOrigin, Vec3 rayDir)
    {
        if (axisOrigin == null || axisDir == null || rayOrigin == null || rayDir == null)
        {
            return 0D;
        }

        double wx = axisOrigin.x - rayOrigin.x;
        double wy = axisOrigin.y - rayOrigin.y;
        double wz = axisOrigin.z - rayOrigin.z;

        double b = axisDir.x * rayDir.x + axisDir.y * rayDir.y + axisDir.z * rayDir.z;
        double da = axisDir.x * wx + axisDir.y * wy + axisDir.z * wz;
        double dd = rayDir.x * wx + rayDir.y * wy + rayDir.z * wz;
        double denom = 1D - b * b;

        if (denom < 1E-5D)
        {
            return -da;
        }

        double t = (b * dd - da) / denom;
        double s = b * t + dd;

        return s < 0D ? -da : t;
    }

    /**
     * Intersects a ray with the horizontal plane {@code y = planeY} for ground-plane dragging.
     * Returns null when the ray is parallel to the plane or intersects it behind the ray origin.
     */
    public static Vec3 rayHorizontalPlane(Vec3 rayOrigin, Vec3 rayDir, double planeY)
    {
        if (rayOrigin == null || rayDir == null || Math.abs(rayDir.y) < 1E-6D)
        {
            return null;
        }

        double t = (planeY - rayOrigin.y) / rayDir.y;

        if (t < 0D || !LensCalibration.finite(t))
        {
            return null;
        }

        return new Vec3(rayOrigin.x + rayDir.x * t, planeY, rayOrigin.z + rayDir.z * t);
    }

    /** Quantizes to the given step when step &gt; 0, otherwise returns value unchanged. */
    public static double applySnap(double value, double step)
    {
        if (step <= 1E-4D || Double.isNaN(step) || Double.isInfinite(step))
        {
            return value;
        }

        return Math.round(value / step) * step;
    }

    /**
     * Bird's-eye camera pose at distance {@code distance} from {@code target} looking straight at it
     * along direction determined by {@code (yawDeg, pitchDeg)} (BBS positive pitch looks down).
     */
    public static Rig birdEyePose(double targetX, double targetY, double targetZ, double yawDeg, double pitchDeg, double distance)
    {
        Rig orientation = new Rig(0D, 0D, 0D, yawDeg, pitchDeg, 0D);
        Vec3 forward = RigMath.vector(orientation, new Vec3(0D, 0D, -1D));
        double len = Math.max(1E-9D, forward.length());
        double fx = forward.x / len;
        double fy = forward.y / len;
        double fz = forward.z / len;

        return new Rig(
            targetX - fx * distance,
            targetY - fy * distance,
            targetZ - fz * distance,
            yawDeg,
            pitchDeg,
            0D
        );
    }

    /** Maximum horizontal distance of the given points from center in the XZ plane. */
    public static double horizontalRadius(List<Vec3> points, Vec3 center)
    {
        if (points == null || center == null || points.isEmpty())
        {
            return 0D;
        }

        double max = 0D;

        for (Vec3 p : points)
        {
            if (p != null)
            {
                double dx = p.x - center.x;
                double dz = p.z - center.z;

                max = Math.max(max, Math.sqrt(dx * dx + dz * dz));
            }
        }

        return max;
    }

    /** Screen-space rectangle {x, y, w, h} of the placement HUD card near the top of the preview. */
    public static int[] hudRect(int vpX, int vpY, int vpW, int vpH)
    {
        int cardW = Math.min(540, Math.max(320, vpW - 32));

        return new int[] {vpX + (vpW - cardW) / 2, vpY + 10, cardW, 152};
    }

    public static boolean pointInRect(int[] rect, int px, int py)
    {
        return rect != null && rect.length >= 4 && px >= rect[0] && px < rect[0] + rect[2] && py >= rect[1] && py < rect[1] + rect[3];
    }

    /** Picks a bird's-eye distance that keeps a horizontal spread of radius {@code radius} comfortably in view. */
    public static double birdEyeDistance(double radius, double scale)
    {
        double base = Math.max(12D, radius * 2.4D + 10D);

        return Math.max(6D, Math.min(280D, base * Math.max(0.2D, scale)));
    }
}
