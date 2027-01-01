package com.movablecamera.core;

/**
 * Pure ground-snapping search for placement preview (no world types). Searches DOWNWARD from just
 * above the placement point so a roof or ceiling ABOVE the user is never hit from above, while a
 * small lift escapes feet that slightly sink into slabs/floors. Works in negative-Y worlds.
 */
public final class GroundSnapMath
{
    /** Small lift to clear slabs/carpets and slightly embedded feet (blocks). Never searches from +320. */
    public static final double NEAR_LIFT = 0.6D;
    /** Fallback lift for slightly deeper embedding still far below ordinary ceilings (blocks). */
    public static final double SECOND_LIFT = 1.5D;
    private static final double START_EPS = 1E-3D;

    @FunctionalInterface
    public interface DownwardProbe
    {
        /** @return collision surface Y hit between fromY and toY, or Double.NaN when nothing was hit */
        double probe(double fromY, double toY);
    }

    /**
     * Finds ground surface Y near {@code placementY}. Returns a finite Y to snap to, or
     * {@link Double#NaN} when no valid surface was found (caller keeps original placement).
     */
    public static double findGroundY(double placementY, int worldBottomY, int worldTopY, DownwardProbe probe)
    {
        if (probe == null || !LensCalibration.finite(placementY))
        {
            return Double.NaN;
        }

        double bottom = worldBottomY;
        double top = worldTopY;

        double start1 = Math.min(top, placementY + NEAR_LIFT);

        if (start1 > bottom)
        {
            double hit1 = probe.probe(start1, bottom);

            if (LensCalibration.finite(hit1) && hit1 < start1 - START_EPS && hit1 >= bottom - 1.0D)
            {
                return Math.max(bottom, Math.min(top, hit1));
            }
        }

        double start2 = Math.min(top, placementY + SECOND_LIFT);

        if (start2 > start1 + START_EPS && start2 > bottom)
        {
            double hit2 = probe.probe(start2, bottom);

            if (LensCalibration.finite(hit2) && hit2 < start2 - START_EPS && hit2 >= bottom - 1.0D)
            {
                return Math.max(bottom, Math.min(top, hit2));
            }
        }

        return Double.NaN;
    }
}
