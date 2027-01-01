package com.movablecamera.core;

import java.util.List;

/**
 * Pure placement-stage geometry: ray/axis closest-point parameters, ray/ground-plane intersections,
 * step snapping, bird's-eye camera poses and the adaptive placement HUD layout. Free of
 * BBS/Minecraft types for plain-JVM tests.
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
     * Grid-snapped drag delta applied on top of the untouched precise base coordinate:
     * {@code final = base + snap(delta)}. A click without movement (delta ~ 0) keeps the base bit
     * for bit, and a snapped drag never re-quantises the original coordinate.
     */
    public static double dragPlacement(double base, double rawDelta, double step)
    {
        return GizmoMath.snappedPlacement(base, rawDelta, step);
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

    /** Maximum 3D distance of the given points from center (translation-invariant radius). */
    public static double radius3D(List<Vec3> points, Vec3 center)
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
                double dy = p.y - center.y;
                double dz = p.z - center.z;

                max = Math.max(max, Math.sqrt(dx * dx + dy * dy + dz * dz));
            }
        }

        return max;
    }

    /** Screen-space rectangle {x, y, w, h} of the placement HUD card near the top of the preview. */
    public static int[] hudRect(int vpX, int vpY, int vpW, int vpH)
    {
        HudLayout layout = hudLayout(vpX, vpY, vpW, vpH, false);

        return new int[] {layout.x, layout.y, layout.w, layout.h};
    }

    /**
     * Adaptive placement HUD layout. Chooses a full toolbar, a compact toolbar or a single-row
     * mini bar so the card stays inside the viewport and never covers the viewport center (where
     * the gizmo sits). Confirm/cancel stay reachable in every mode. All control rectangles come
     * from this one layout, so what is drawn is exactly what is clicked.
     */
    public static HudLayout hudLayout(int vpX, int vpY, int vpW, int vpH, boolean collapsed)
    {
        int margin = 8;
        int top = vpY + margin;
        int centerY = vpY + vpH / 2;
        int maxBottom = centerY - 18;
        int availH = maxBottom - top;

        int mode;

        if (collapsed)
        {
            mode = HudLayout.MODE_MINI;
        }
        else if (vpW >= 520 && availH >= 148)
        {
            mode = HudLayout.MODE_FULL;
        }
        else if (vpW >= 380 && availH >= 106)
        {
            mode = HudLayout.MODE_COMPACT;
        }
        else
        {
            mode = HudLayout.MODE_MINI;
        }

        int maxCard = Math.max(60, vpW - 16);
        int cardW = mode == HudLayout.MODE_FULL ? Math.min(540, maxCard)
            : mode == HudLayout.MODE_COMPACT ? Math.min(460, maxCard)
            : Math.min(420, maxCard);
        cardW = Math.max(40, Math.min(cardW, Math.max(1, vpW - 4)));

        int cardH = mode == HudLayout.MODE_FULL ? 148 : mode == HudLayout.MODE_COMPACT ? 106 : 30;
        cardH = Math.min(cardH, Math.max(16, vpH - 4));

        int x = vpX + (vpW - cardW) / 2;
        int y = top;

        if (y + cardH > vpY + vpH - 4)
        {
            y = Math.max(vpY + 2, vpY + vpH - 4 - cardH);
        }

        return new HudLayout(mode, x, y, cardW, cardH);
    }

    /**
     * Footprint-aware adaptive placement HUD layout used by production rendering and input routing.
     *
     * <p>Distinguishes three user states ({@link HudLayout#STATE_AUTO}, {@link HudLayout#STATE_COLLAPSED},
     * {@link HudLayout#STATE_EXPANDED}) instead of overloading one boolean. In AUTO and COLLAPSED no card
     * is placed over any Gizmo screen part (handles, shafts, arrowheads, labels or plane bounds) when a
     * non-overlapping position exists. EXPANDED never falls back to a mini bar merely because the viewport
     * is small: it uses full, compact or paged floating cards (paging exposes XYZ, quick actions and view
     * controls via {@code page}), and confirm/cancel stay visible and reachable in every page.</p>
     *
     * <p>Drawing and hit-testing both consume the returned {@link HudLayout} rectangles.</p>
     */
    public static HudLayout hudLayout(int vpX, int vpY, int vpW, int vpH, int state, int page, double[] gizmoParts)
    {
        if (vpW <= 0 || vpH <= 0)
        {
            return new HudLayout(HudLayout.MODE_MINI, vpX, vpY, Math.max(1, vpW), Math.max(1, vpH), 0, true);
        }

        int curPage = ((page % 3) + 3) % 3;
        int maxW = Math.max(60, vpW - 4);
        List<int[]> templates = new java.util.ArrayList<>();

        if (state == HudLayout.STATE_COLLAPSED)
        {
            for (int w : new int[] {Math.min(360, maxW), Math.min(250, maxW), Math.min(170, maxW), Math.min(124, maxW), Math.min(96, maxW)})
            {
                if (w >= 94)
                {
                    templates.add(new int[] {HudLayout.MODE_MINI, w, 28, 0});
                }
            }
        }
        else
        {
            if (vpW >= 520 && vpH >= 210)
            {
                templates.add(new int[] {HudLayout.MODE_FULL, Math.min(540, maxW), 148, curPage});
            }

            for (int w : new int[] {Math.min(460, maxW), Math.min(380, maxW), Math.min(300, maxW), Math.min(235, maxW)})
            {
                if (w >= 150)
                {
                    templates.add(new int[] {HudLayout.MODE_COMPACT, w, 106, curPage});
                }
            }

            int[] pages = state == HudLayout.STATE_EXPANDED ? new int[] {curPage} : new int[] {0, 1, 2};
            List<Integer> pwidths = new java.util.ArrayList<>();
            for (int w : new int[] {Math.min(380, maxW), Math.min(290, maxW), Math.min(220, maxW), Math.min(170, maxW), Math.min(135, maxW), Math.min(104, maxW)})
            {
                pwidths.add(w);
            }

            double minXp = Double.MAX_VALUE, maxXp = -Double.MAX_VALUE;
            if (gizmoParts != null)
            {
                for (int i = 0; i + GizmoMath.PART_STRIDE <= gizmoParts.length; i += GizmoMath.PART_STRIDE)
                {
                    if (gizmoParts[i + 2] > 0D && gizmoParts[i + 3] > 0D)
                    {
                        minXp = Math.min(minXp, gizmoParts[i]);
                        maxXp = Math.max(maxXp, gizmoParts[i] + gizmoParts[i + 2]);
                    }
                }
            }

            if (minXp <= maxXp)
            {
                int lw = (int) Math.floor(minXp) - 5 - (vpX + 2);
                int rw = (vpX + vpW - 2) - 5 - (int) Math.ceil(maxXp);

                for (int w : new int[] {lw, rw})
                {
                    if (w >= 76 && w <= maxW && !pwidths.contains(w))
                    {
                        pwidths.add(w);
                    }
                }
            }

            int[] hs = Math.min(vpW, vpH) < 220 ? new int[] {64, 58} : new int[] {64};

            for (int w : pwidths)
            {
                if (w < 76)
                {
                    continue;
                }

                for (int h : hs)
                {
                    for (int pg : pages)
                    {
                        templates.add(new int[] {HudLayout.MODE_PAGED, w, h, pg});
                    }
                }
            }

            if (state == HudLayout.STATE_AUTO)
            {
                for (int w : new int[] {Math.min(380, maxW), Math.min(250, maxW), Math.min(170, maxW), Math.min(124, maxW)})
                {
                    if (w >= 94)
                    {
                        templates.add(new int[] {HudLayout.MODE_MINI, w, 28, 0});
                    }
                }
            }
        }

        HudLayout best = null;
        double bestCrit = 0D, bestOther = 0D;
        int bestZero = 1, bestCritFlag = 1, bestCnt = Integer.MAX_VALUE, bestMp = Integer.MAX_VALUE, bestPgDiff = Integer.MAX_VALUE, bestW = 0;

        for (int[] t : templates)
        {
            int mode = t[0];
            int w = t[1];
            int h = t[2];
            int pg = t[3];
            int cw = Math.min(w, vpW - 4);

            if (cw < 40 || h > vpH - 4)
            {
                continue;
            }

            List<int[]> positions = candidateHudPositions(vpX, vpY, vpW, vpH, cw, h, gizmoParts);

            for (int[] pos : positions)
            {
                int x = pos[0], y = pos[1];
                HudLayout lay = new HudLayout(mode, x, y, cw, h, pg, true);

                if (!validAdaptiveCard(lay))
                {
                    continue;
                }

                double crit = 0D, other = 0D;
                int cnt = 0;

                if (gizmoParts != null)
                {
                    for (int i = 0; i + GizmoMath.PART_STRIDE <= gizmoParts.length; i += GizmoMath.PART_STRIDE)
                    {
                        double a = rectOverlapArea(x, y, cw, h, gizmoParts[i], gizmoParts[i + 1], gizmoParts[i + 2], gizmoParts[i + 3]);

                        if (a > 0D)
                        {
                            cnt += 1;

                            if (gizmoParts[i + 4] == GizmoMath.PART_HANDLE)
                            {
                                crit += a;
                            }
                            else
                            {
                                other += a;
                            }
                        }
                    }
                }

                boolean strictZero = cnt == 0;

                if (state == HudLayout.STATE_COLLAPSED && mode != HudLayout.MODE_MINI)
                {
                    continue;
                }

                int zeroFlag = strictZero ? 0 : 1;
                int critFlag = crit > 0D ? 1 : 0;
                int mp = mode == HudLayout.MODE_FULL ? 0 : mode == HudLayout.MODE_COMPACT ? 1 : mode == HudLayout.MODE_PAGED ? 3 : 4;
                int pgDiff = pg == curPage ? 0 : 1;

                boolean better = false;

                if (best == null)
                {
                    better = true;
                }
                else if (zeroFlag != bestZero) better = zeroFlag < bestZero;
                else if (critFlag != bestCritFlag) better = critFlag < bestCritFlag;
                else if (crit != bestCrit) better = crit < bestCrit;
                else if (other != bestOther) better = other < bestOther;
                else if (cnt != bestCnt) better = cnt < bestCnt;
                else if (mp != bestMp) better = mp < bestMp;
                else if (pgDiff != bestPgDiff) better = pgDiff < bestPgDiff;
                else better = cw > bestW;

                if (better)
                {
                    best = lay;
                    bestZero = zeroFlag;
                    bestCritFlag = critFlag;
                    bestCrit = crit;
                    bestOther = other;
                    bestCnt = cnt;
                    bestMp = mp;
                    bestPgDiff = pgDiff;
                    bestW = cw;
                }

                if (strictZero && (state == HudLayout.STATE_COLLAPSED || mode != HudLayout.MODE_MINI))
                {
                    return lay;
                }
            }
        }

        if (best != null)
        {
            return best;
        }

        /* Extreme degenerate viewport fallback: still inside viewport, never a fake overlay area. */
        if (state == HudLayout.STATE_EXPANDED)
        {
            return new HudLayout(HudLayout.MODE_PAGED, vpX + 2, vpY + 2,
                Math.max(20, vpW - 4), Math.max(20, Math.min(58, vpH - 4)), curPage, true);
        }

        return new HudLayout(HudLayout.MODE_MINI, vpX + 2, vpY + 2,
            Math.max(20, Math.min(260, vpW - 4)), 28, 0, true);
    }

    private static List<int[]> candidateHudPositions(int vpX, int vpY, int vpW, int vpH, int cw, int ch, double[] parts)
    {
        int vpR = vpX + vpW;
        int vpB = vpY + vpH;
        int m = 2;

        List<Double> edgeX = new java.util.ArrayList<>();
        List<Double> edgeY = new java.util.ArrayList<>();

        if (parts != null)
        {
            for (int i = 0; i + GizmoMath.PART_STRIDE <= parts.length; i += GizmoMath.PART_STRIDE)
            {
                if (parts[i + 2] <= 0D || parts[i + 3] <= 0D)
                {
                    continue;
                }

                edgeX.add(parts[i] + parts[i + 2] + 3D);
                edgeX.add(parts[i] - 3D - cw);
                edgeY.add(parts[i + 1] + parts[i + 3] + 3D);
                edgeY.add(parts[i + 1] - 3D - ch);
            }
        }

        double[] baseX = {vpX + m, vpX + (vpW - cw) / 2.0D, vpR - m - cw};
        double[] baseY = {vpY + m, vpY + (vpH - ch) / 2.0D, vpB - m - ch};

        List<int[]> pos = new java.util.ArrayList<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();

        /* Base 3x3 grid (clamped into viewport). */
        for (double y : baseY)
        {
            for (double x : baseX)
            {
                int xc = clampInt((int) Math.round(x), vpX + m, Math.max(vpX + m, vpR - m - cw));
                int yc = clampInt((int) Math.round(y), vpY + m, Math.max(vpY + m, vpB - m - ch));

                addPos(pos, seen, xc, yc);
            }
        }

        /* Edge-aligned candidates paired with base positions (strict: never clamp onto gizmo). */
        for (double ex : edgeX)
        {
            if (ex < vpX + m || ex + cw > vpR - m)
            {
                continue;
            }

            for (double by : baseY)
            {
                int xc = (int) Math.round(ex);
                int yc = clampInt((int) Math.round(by), vpY + m, Math.max(vpY + m, vpB - m - ch));

                addPos(pos, seen, xc, yc);
            }
        }

        for (double ey : edgeY)
        {
            if (ey < vpY + m || ey + ch > vpB - m)
            {
                continue;
            }

            for (double bx : baseX)
            {
                int xc = clampInt((int) Math.round(bx), vpX + m, Math.max(vpX + m, vpR - m - cw));
                int yc = (int) Math.round(ey);

                addPos(pos, seen, xc, yc);
            }
        }

        for (double ex : edgeX)
        {
            if (ex < vpX + m || ex + cw > vpR - m)
            {
                continue;
            }

            for (double ey : edgeY)
            {
                if (ey < vpY + m || ey + ch > vpB - m)
                {
                    continue;
                }

                boolean nearLeft = Math.abs(ex - (vpX + m)) < 8D;
                boolean nearRight = Math.abs((ex + cw) - (vpR - m)) < 8D;
                boolean nearTop = Math.abs(ey - (vpY + m)) < 8D;
                boolean nearBot = Math.abs((ey + ch) - (vpB - m)) < 8D;

                if (nearLeft || nearRight || nearTop || nearBot || pos.size() < 140)
                {
                    addPos(pos, seen, (int) Math.round(ex), (int) Math.round(ey));
                }
            }
        }

        return pos;
    }

    private static void addPos(List<int[]> pos, java.util.Set<Long> seen, int x, int y)
    {
        long key = ((long) x << 32) | (y & 0xffffffffL);

        if (seen.add(key))
        {
            pos.add(new int[] {x, y});
        }
    }

    private static int clampInt(int v, int lo, int hi)
    {
        return v < lo ? lo : Math.min(v, hi);
    }

    private static double rectOverlapArea(double ax, double ay, double aw, double ah, double bx, double by, double bw, double bh)
    {
        if (aw <= 0D || ah <= 0D || bw <= 0D || bh <= 0D)
        {
            return 0D;
        }

        double ox = Math.min(ax + aw, bx + bw) - Math.max(ax, bx);
        double oy = Math.min(ay + ah, by + bh) - Math.max(ay, by);

        return ox > 0D && oy > 0D ? ox * oy : 0D;
    }

    private static boolean rectFitsCard(int[] r, HudLayout l)
    {
        return r != null && r[2] >= 0 && r[3] >= 0 && (r[2] == 0 || (r[0] >= l.x && r[1] >= l.y && r[0] + r[2] <= l.x + l.w && r[1] + r[3] <= l.y + l.h));
    }

    private static boolean rectsIntersect(int[] a, int[] b)
    {
        return a[2] > 0 && a[3] > 0 && b[2] > 0 && b[3] > 0
            && a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3];
    }

    /** Validates that a candidate layout's controls fit inside the card and never overlap each other. */
    public static boolean validAdaptiveCard(HudLayout l)
    {
        if (l.x + l.w <= 0 || l.w <= 0 || l.h <= 0)
        {
            return false;
        }

        if (!rectFitsCard(l.confirmRect, l) || !rectFitsCard(l.cancelRect, l)
            || !rectFitsCard(l.expandRect, l) || !rectFitsCard(l.closeRect, l))
        {
            return false;
        }

        if (l.confirmRect[2] < 22 || l.cancelRect[2] < 20 || l.confirmRect[3] < 17 || l.cancelRect[3] < 17)
        {
            return false;
        }

        if (rectsIntersect(l.confirmRect, l.cancelRect)
            || rectsIntersect(l.confirmRect, l.expandRect) || rectsIntersect(l.confirmRect, l.closeRect)
            || rectsIntersect(l.cancelRect, l.expandRect) || rectsIntersect(l.cancelRect, l.closeRect)
            || rectsIntersect(l.expandRect, l.closeRect))
        {
            return false;
        }

        if (l.mode == HudLayout.MODE_PAGED)
        {
            if (!rectFitsCard(l.pageRect, l) || l.pageRect[2] < 20 || !rectFitsCard(l.titleRect, l))
            {
                return false;
            }

            if (rectsIntersect(l.pageRect, l.expandRect) || rectsIntersect(l.pageRect, l.closeRect) || rectsIntersect(l.pageRect, l.titleRect))
            {
                return false;
            }

            int[] activeRow = l.showXyz ? l.xyzRect : l.showQuick ? l.quickRect : l.showView ? l.viewRect : null;

            if (activeRow == null || !rectFitsCard(activeRow, l) || rectsIntersect(activeRow, l.confirmRect) || rectsIntersect(activeRow, l.pageRect))
            {
                return false;
            }

            if ((l.showXyz ? 1 : 0) + (l.showQuick ? 1 : 0) + (l.showView ? 1 : 0) != 1)
            {
                return false;
            }

            return (l.showXyz || l.xyzRect[2] == 0) && (l.showQuick || l.quickRect[2] == 0) && (l.showView || l.viewRect[2] == 0);
        }

        if (l.mode != HudLayout.MODE_MINI)
        {
            int[] xr = l.xyzRect, qr = l.quickRect, vr = l.viewRect;

            if (!rectFitsCard(xr, l) || !rectFitsCard(qr, l) || !rectFitsCard(vr, l)
                || rectsIntersect(xr, qr) || rectsIntersect(qr, vr) || rectsIntersect(xr, vr) || rectsIntersect(vr, l.confirmRect))
            {
                return false;
            }

            if (l.showInfo && (!rectFitsCard(l.infoRect, l) || rectsIntersect(l.infoRect, xr)))
            {
                return false;
            }
        }

        return true;
    }


    /** Whether a HUD card rectangle overlaps any Gizmo footprint part (flat stride-5 array). */
    public static boolean overlapsAnyGizmoPart(HudLayout layout, double[] parts, double gap)
    {
        if (layout == null || parts == null)
        {
            return false;
        }

        double g = Math.max(0D, gap);

        for (int i = 0; i + GizmoMath.PART_STRIDE <= parts.length; i += GizmoMath.PART_STRIDE)
        {
            double px = parts[i], py = parts[i + 1], pw = parts[i + 2], ph = parts[i + 3];

            if (pw <= 0D || ph <= 0D)
            {
                continue;
            }

            boolean separated = layout.x + layout.w + g <= px || px + pw + g <= layout.x
                || layout.y + layout.h + g <= py || py + ph + g <= layout.y;

            if (!separated)
            {
                return true;
            }
        }

        return false;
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

    /**
     * Perspective-fit distance for a 3D bounding sphere: uses the actual vertical FOV and viewport
     * aspect to guarantee the whole radius fits horizontally and vertically. Keeps a small margin.
     */
    public static double fitViewDistance(double radius3D, double fovDeg, double aspect)
    {
        double r = Math.max(1.5D, radius3D);
        double fov = fovDeg > 1D && fovDeg < 179D ? fovDeg : 70D;
        double a = aspect > 0.1D && aspect < 10D ? aspect : 16D / 9D;
        double halfV = Math.toRadians(fov) * 0.5D;
        double halfH = Math.atan(Math.tan(halfV) * a);
        double minHalf = Math.min(halfV, halfH);
        double dist = r / Math.max(0.05D, Math.sin(minHalf));

        return Math.max(6D, Math.min(600D, dist * 1.18D));
    }

    /** Adaptive HUD layout data shared by the overlay renderer and the click router. */
    public static final class HudLayout
    {
        public static final int MODE_FULL = 0;
        public static final int MODE_COMPACT = 1;
        public static final int MODE_MINI = 2;
        public static final int MODE_PAGED = 3;

        /* User HUD intent states (distinct from automatic mode selection). */
        public static final int STATE_AUTO = 0;
        public static final int STATE_COLLAPSED = 1;
        public static final int STATE_EXPANDED = 2;

        public final int mode;
        public final int x;
        public final int y;
        public final int w;
        public final int h;

        public final int[] titleRect;
        public final int[] infoRect;
        public final int[] xyzRect;
        public final int[] quickRect;
        public final int[] viewRect;
        public final int[] confirmRect;
        public final int[] cancelRect;
        public final int[] expandRect;
        public final int[] closeRect;
        public final int[] pageRect;

        public final int page;
        public final int pageCount;
        public final int pagedRow;

        public final boolean showInfo;
        public final boolean showXyz;
        public final boolean showQuick;
        public final boolean showView;

        HudLayout(int mode, int x, int y, int w, int h)
        {
            this(mode, x, y, w, h, 0, false);
        }

        HudLayout(int mode, int x, int y, int w, int h, int page, boolean adaptive)
        {
            if (adaptive)
            {
                this.mode = mode;
                this.x = x;
                this.y = y;
                this.w = w;
                this.h = h;

                int p = ((page % 3) + 3) % 3;

                if (mode == MODE_PAGED)
                {
                    this.page = p;
                    this.pageCount = 3;
                    this.pagedRow = p;
                    this.showInfo = false;
                    this.showXyz = p == 0;
                    this.showQuick = p == 1;
                    this.showView = p == 2;

                    int pad = w < 150 ? 5 : 8;
                    int ix = x + pad;
                    int iw = w - 2 * pad;
                    int bh = h <= 60 ? 18 : 19;
                    int rowY = y + (h <= 60 ? 17 : 20);
                    int rowH = h <= 60 ? 17 : 19;
                    int byy = y + h - (bh + 3);
                    int cfw = Math.max(28, Math.min(iw - 25, (int) Math.round((iw - 3) * 0.56D)));
                    int caw = Math.max(22, iw - cfw - 3);

                    this.confirmRect = rect(ix, byy, cfw, bh);
                    this.cancelRect = rect(ix + cfw + 3, byy, caw, bh);

                    int closeW = 16, expW = 16, pageW = w < 140 ? 24 : 28;
                    int closeX = x + w - 4 - closeW;
                    int expX = closeX - 2 - expW;
                    int pageX = expX - 3 - pageW;
                    int tw = pageX - 4 - (x + 6);

                    this.pageRect = rect(pageX, y + 2, pageW, 14);
                    this.expandRect = rect(expX, y + 2, expW, 14);
                    this.closeRect = rect(closeX, y + 2, closeW, 14);
                    this.titleRect = tw >= 22 ? rect(x + 6, y + 2, tw, 14) : rect(0, 0, 0, 0);

                    int[] active = rect(ix, rowY, iw, rowH);
                    int[] zero = rect(0, 0, 0, 0);
                    this.xyzRect = p == 0 ? active : zero;
                    this.quickRect = p == 1 ? active : zero;
                    this.viewRect = p == 2 ? active : zero;
                    this.infoRect = rect(0, 0, 0, 0);

                    return;
                }

                this.page = 0;
                this.pageCount = 1;
                this.pagedRow = -1;
                this.pageRect = rect(0, 0, 0, 0);

                if (mode == MODE_MINI)
                {
                    this.showInfo = false;
                    this.showXyz = false;
                    this.showQuick = false;
                    this.showView = false;

                    int closeS = w < 160 ? 16 : 20;
                    int expS = w < 160 ? 16 : 22;
                    int closeX = x + w - 3 - closeS;
                    int expX = closeX - 2 - expS;
                    int bh = h >= 26 ? 22 : Math.max(8, h - 4);
                    int by = y + Math.max(1, (h - bh) / 2);
                    int rem = expX - (x + 3) - 3;
                    int cw = Math.max(28, Math.min(84, (int) Math.round(rem * 0.55D)));

                    if (cw > rem - 24)
                    {
                        cw = rem - 24;
                    }

                    int caw = Math.max(22, rem - cw - 2);
                    int cfx = expX - 3 - cw;
                    int cax = cfx - 2 - caw;
                    int tw = cax - 4 - (x + 5);

                    this.closeRect = rect(closeX, by, closeS, bh);
                    this.expandRect = rect(expX, by, expS, bh);
                    this.confirmRect = rect(cfx, by, cw, bh);
                    this.cancelRect = rect(cax, by, caw, bh);
                    this.titleRect = tw >= 20 ? rect(x + 5, by, tw, bh) : rect(0, 0, 0, 0);
                    this.infoRect = rect(0, 0, 0, 0);
                    this.xyzRect = rect(0, 0, 0, 0);
                    this.quickRect = rect(0, 0, 0, 0);
                    this.viewRect = rect(0, 0, 0, 0);

                    return;
                }

                boolean full = mode == MODE_FULL;
                this.showInfo = full;
                this.showXyz = true;
                this.showQuick = true;
                this.showView = true;

                int pad = w >= 240 ? 10 : 7;
                int innerX = x + pad;
                int innerW = w - 2 * pad;
                int closeSize = 18, expandSize = 18;
                int headerY = y + (full ? 5 : 4);
                int closeX = x + w - 8 - closeSize;
                int expandX = closeX - 2 - expandSize;

                this.closeRect = rect(closeX, headerY, closeSize, 16);
                this.expandRect = rect(expandX, headerY, expandSize, 16);
                this.titleRect = rect(x + 8, headerY, Math.max(0, expandX - 4 - (x + 8)), 16);
                this.infoRect = full ? rect(innerX, y + 25, innerW, 12) : rect(0, 0, 0, 0);
                this.xyzRect = rect(innerX, y + (full ? 40 : 23), innerW, full ? 20 : 18);
                this.quickRect = rect(innerX, y + (full ? 64 : 44), innerW, full ? 20 : 18);
                this.viewRect = rect(innerX, y + (full ? 88 : 65), innerW, full ? 20 : 18);

                int cy = y + (full ? 114 : 85);
                int chH = full ? 26 : 20;
                int cfW = Math.max(40, (int) ((innerW - 4) * 0.62D));
                this.confirmRect = rect(innerX, cy, cfW, chH);
                this.cancelRect = rect(innerX + cfW + 4, cy, Math.max(30, innerX + innerW - (innerX + cfW + 4)), chH);

                return;
            }

            this.mode = mode;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;

            boolean full = mode == MODE_FULL;
            boolean compact = mode == MODE_COMPACT;
            this.showInfo = full;
            this.showXyz = full || compact;
            this.showQuick = full || compact;
            this.showView = full || compact;

            this.page = 0;
            this.pageCount = 1;
            this.pagedRow = -1;
            this.pageRect = rect(0, 0, 0, 0);

            int pad = 10;
            int innerX = x + pad;
            int innerW = Math.max(20, w - pad * 2);
            int closeSize = mode == MODE_MINI ? 20 : 18;
            int expandSize = mode == MODE_MINI ? 22 : 18;

            if (mode == MODE_MINI)
            {
                int buttonY = y + Math.max(2, (h - 22) / 2);
                int closeX = x + w - 4 - closeSize;
                int expandX = closeX - 2 - expandSize;
                int confirmW = Math.max(40, Math.min(90, (int) Math.round(w * 0.24D)));
                int cancelW = Math.max(36, Math.min(84, (int) Math.round(w * 0.20D)));
                int confirmX = expandX - 4 - confirmW;
                int cancelX = confirmX - 2 - cancelW;
                int titleW = Math.max(16, cancelX - 4 - (x + 6));

                this.closeRect = rect(closeX, buttonY, closeSize, 22);
                this.expandRect = rect(expandX, buttonY, expandSize, 22);
                this.confirmRect = rect(confirmX, buttonY, confirmW, 22);
                this.cancelRect = rect(cancelX, buttonY, cancelW, 22);
                this.titleRect = rect(x + 6, buttonY, titleW, 22);
                this.infoRect = rect(0, 0, 0, 0);
                this.xyzRect = rect(0, 0, 0, 0);
                this.quickRect = rect(0, 0, 0, 0);
                this.viewRect = rect(0, 0, 0, 0);

                return;
            }

            int headerY = y + (full ? 5 : 4);
            int headerH = full ? 16 : 16;
            int closeX = x + w - 8 - closeSize;
            int expandX = closeX - 2 - expandSize;

            this.closeRect = rect(closeX, headerY, closeSize, headerH);
            this.expandRect = rect(expandX, headerY, expandSize, headerH);
            this.titleRect = rect(x + 8, headerY, Math.max(20, expandX - 4 - (x + 8)), headerH);

            if (full)
            {
                this.infoRect = rect(innerX, y + 25, innerW, 12);
                this.xyzRect = rect(innerX, y + 40, innerW, 20);
                this.quickRect = rect(innerX, y + 64, innerW, 20);
                this.viewRect = rect(innerX, y + 88, innerW, 20);
                this.confirmRect = rect(innerX, y + 114, (int) Math.max(40, (innerW - 4) * 0.62D), 26);
                this.cancelRect = rect(this.confirmRect[0] + this.confirmRect[2] + 4, y + 114,
                    Math.max(30, innerX + innerW - (this.confirmRect[0] + this.confirmRect[2] + 4)), 26);
            }
            else
            {
                this.infoRect = rect(0, 0, 0, 0);
                this.xyzRect = rect(innerX, y + 23, innerW, 18);
                this.quickRect = rect(innerX, y + 44, innerW, 18);
                this.viewRect = rect(innerX, y + 65, innerW, 18);
                this.confirmRect = rect(innerX, y + 85, (int) Math.max(40, (innerW - 4) * 0.62D), 20);
                this.cancelRect = rect(this.confirmRect[0] + this.confirmRect[2] + 4, y + 85,
                    Math.max(30, innerX + innerW - (this.confirmRect[0] + this.confirmRect[2] + 4)), 20);
            }
        }

        public static int[] rect(int x, int y, int w, int h)
        {
            return new int[] {x, y, Math.max(0, w), Math.max(0, h)};
        }

        public boolean inside(int px, int py)
        {
            return px >= this.x && px < this.x + this.w && py >= this.y && py < this.y + this.h;
        }
    }
}
