package com.movablecamera.core;

import java.util.ArrayList;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * Adaptive curve sampling for rebasing a layer onto a fixed anchor. Base sample ticks are kept;
 * an interval is subdivided ONLY where interpolation between current samples deviates from the
 * target pose beyond the position/orientation tolerances. Straight translations gain zero keys.
 * Sampling must finish before the caller mutates any channel so target sees original curves.
 */
public final class CurveFit
{
    public static final double DEFAULT_POS_TOLERANCE = 0.01D;
    public static final double DEFAULT_ANGLE_TOLERANCE_DEG = 0.2D;
    public static final int DEFAULT_MAX_DEPTH = 6;
    public static final int DEFAULT_MAX_SAMPLES = 2048;

    private CurveFit()
    {}

    @FunctionalInterface
    public interface PoseFunction
    {
        Rig at(float t);
    }

    public static Rig lerp(Rig a, Rig b, double t)
    {
        return new Rig(
            a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t,
            a.yaw + (b.yaw - a.yaw) * t, a.pitch + (b.pitch - a.pitch) * t, a.roll + (b.roll - a.roll) * t
        );
    }

    /** True 3D angular separation in degrees (trace of B_a^T B_b == 1 + 2*cos). */
    public static double orientationAngleDeg(Rig a, Rig b)
    {
        double[] ba = RigMath.basis(a.yaw, a.pitch, a.roll);
        double[] bb = RigMath.basis(b.yaw, b.pitch, b.roll);
        double dot = 0D;

        for (int i = 0; i < 9; i++)
        {
            dot += ba[i] * bb[i];
        }

        double cos = Math.max(-1D, Math.min(1D, (dot - 1D) * 0.5D));

        return Math.toDegrees(Math.acos(cos));
    }

    public static TreeMap<Float, Rig> fit(SortedMap<Float, Rig> initial, PoseFunction target, double posTol, double angleTol, int maxDepth, int maxSamples)
    {
        TreeMap<Float, Rig> out = new TreeMap<>(initial);

        if (out.isEmpty() || target == null)
        {
            return out;
        }

        List<Float> sorted = new ArrayList<>(out.keySet());
        int[] budget = {Math.max(0, maxSamples - out.size())};

        for (int i = 0; i + 1 < sorted.size(); i++)
        {
            refine(out, target, sorted.get(i), sorted.get(i + 1), 0, Math.max(0, maxDepth), Math.max(0D, posTol), Math.max(0D, angleTol), budget);
        }

        return out;
    }

    private static void refine(TreeMap<Float, Rig> s, PoseFunction fn, float a, float b, int depth, int maxDepth, double posTol, double angTol, int[] budget)
    {
        if (depth >= maxDepth || budget[0] <= 0 || b - a < 1E-4D)
        {
            return;
        }

        float mid = (float) ((a + b) * 0.5D);

        if (mid <= a || mid >= b || s.containsKey(mid))
        {
            return;
        }

        Rig exact = fn.at(mid);
        Rig pred = lerp(s.get(a), s.get(b), 0.5D);
        double dx = exact.x - pred.x;
        double dy = exact.y - pred.y;
        double dz = exact.z - pred.z;
        double posErr = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double angErr = orientationAngleDeg(exact, pred);

        if (posErr <= posTol && angErr <= angTol)
        {
            return;
        }

        s.put(mid, exact);
        budget[0]--;
        refine(s, fn, a, mid, depth + 1, maxDepth, posTol, angTol, budget);
        refine(s, fn, mid, b, depth + 1, maxDepth, posTol, angTol, budget);
    }
}
