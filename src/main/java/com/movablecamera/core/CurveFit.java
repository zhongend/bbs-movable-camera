package com.movablecamera.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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

        /* Probe quarter, half and three-quarter points instead of only the midpoint: symmetric periodic
         * motion (e.g. yaw sine wave returning to chord midpoint) aliases at 0.5 and was skipped. */
        float[] fractions = {0.25F, 0.5F, 0.75F};
        float bestT = Float.NaN;
        double bestScore = -1D;
        Rig bestExact = null;

        for (float f : fractions)
        {
            float probe = (float) (a + (b - a) * (double) f);

            if (probe <= a || probe >= b || s.containsKey(probe))
            {
                continue;
            }

            Rig exact = fn.at(probe);
            Rig pred = lerp(s.get(a), s.get(b), f);
            double dx = exact.x - pred.x;
            double dy = exact.y - pred.y;
            double dz = exact.z - pred.z;
            double posErr = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double angErr = orientationAngleDeg(exact, pred);
            double score = Math.max(posErr / Math.max(1E-9D, posTol), angErr / Math.max(1E-9D, angTol));

            if (score > bestScore)
            {
                bestScore = score;
                bestT = probe;
                bestExact = exact;
            }
        }

        if (bestExact == null || bestScore <= 1.0D)
        {
            return;
        }

        s.put(bestT, bestExact);
        budget[0]--;
        refine(s, fn, a, bestT, depth + 1, maxDepth, posTol, angTol, budget);
        refine(s, fn, bestT, b, depth + 1, maxDepth, posTol, angTol, budget);
    }

    /**
     * Unwraps a sequence of principal-range angle poses (sorted by tick) into a continuous angle
     * sequence so multi-turn motion (0..360, 0..720, 0..-360) is not collapsed by principal Euler
     * decomposition. First sample unwraps near {@code seedYaw/Pitch/Roll}; each later sample unwraps
     * near the previous unwrapped sample.
     */
    public static TreeMap<Float, Rig> unwrapContinuous(SortedMap<Float, Rig> principal, double seedYaw, double seedPitch, double seedRoll)
    {
        TreeMap<Float, Rig> out = new TreeMap<>();
        double py = seedYaw, pp = seedPitch, pr = seedRoll;

        for (Map.Entry<Float, Rig> e : principal.entrySet())
        {
            Rig p = e.getValue();
            double y = LensCalibration.unwrapAngleNear(p.yaw, py);
            double pi = LensCalibration.unwrapAngleNear(p.pitch, pp);
            double r = LensCalibration.unwrapAngleNear(p.roll, pr);

            out.put(e.getKey(), new Rig(p.x, p.y, p.z, y, pi, r));
            py = y;
            pp = pi;
            pr = r;
        }

        return out;
    }

    /**
     * Unwraps a principal pose at arbitrary time {@code t} near the linear interpolation of the
     * surrounding unwrapped base samples so adaptive refinement keys stay on the same multi-turn
     * branch instead of snapping back to (-180, 180].
     */
    public static Rig unwrapNearSamples(TreeMap<Float, Rig> baseUnwrapped, float t, Rig principal)
    {
        Map.Entry<Float, Rig> lo = baseUnwrapped.floorEntry(t);
        Map.Entry<Float, Rig> hi = baseUnwrapped.ceilingEntry(t);
        double refYaw, refPitch, refRoll;

        if (lo == null && hi == null)
        {
            refYaw = principal.yaw;
            refPitch = principal.pitch;
            refRoll = principal.roll;
        }
        else if (lo == null)
        {
            refYaw = hi.getValue().yaw;
            refPitch = hi.getValue().pitch;
            refRoll = hi.getValue().roll;
        }
        else if (hi == null)
        {
            refYaw = lo.getValue().yaw;
            refPitch = lo.getValue().pitch;
            refRoll = lo.getValue().roll;
        }
        else
        {
            float t0 = lo.getKey(), t1 = hi.getKey();
            double f = t1 - t0 < 1E-9D ? 0D : (t - t0) / (t1 - t0);

            refYaw = lo.getValue().yaw + (hi.getValue().yaw - lo.getValue().yaw) * f;
            refPitch = lo.getValue().pitch + (hi.getValue().pitch - lo.getValue().pitch) * f;
            refRoll = lo.getValue().roll + (hi.getValue().roll - lo.getValue().roll) * f;
        }

        return new Rig(
            principal.x, principal.y, principal.z,
            LensCalibration.unwrapAngleNear(principal.yaw, refYaw),
            LensCalibration.unwrapAngleNear(principal.pitch, refPitch),
            LensCalibration.unwrapAngleNear(principal.roll, refRoll)
        );
    }
}
