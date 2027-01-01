package com.movablecamera.core;

/**
 * Pure rules shared by the 3D preview overlays. Kept free of BBS/Minecraft/JOML references so
 * {@code kernelTest} can verify visibility gates and depth maths on a plain JVM.
 */
public final class OverlayMath
{
    private OverlayMath()
    {}

    /**
     * Editing affordances (trajectory and anchor manipulator) are drawn in a paused, non-recording
     * preview — including the lens camera view ({@code CAMERA_MODE_CAMERA}), where dragging the
     * anchor gives immediate framing feedback. Actor first-person view, flight, playback and any
     * recording/export still hide them so handles never fight live camera control.
     */
    public static boolean allowOverlays(
        boolean flying,
        boolean running,
        boolean playing,
        boolean firstPersonPov,
        boolean takeRecording,
        boolean videoRecording,
        boolean videoExporting
    )
    {
        return !flying
            && !running
            && !playing
            && !firstPersonPov
            && !takeRecording
            && !videoRecording
            && !videoExporting;
    }

    /** Trajectory visibility is gated by showPath only (never by showGizmo). */
    public static boolean showPath(boolean overlaysAllowed, boolean showPathEnabled)
    {
        return overlaysAllowed && showPathEnabled;
    }

    /** Manipulator visibility is gated by showGizmo only (never by showPath). */
    public static boolean showGizmo(boolean overlaysAllowed, boolean showGizmoEnabled)
    {
        return overlaysAllowed && showGizmoEnabled;
    }

    /**
     * View-space depth along the camera's forward axis ({@code -z_view}) of a camera-relative point.
     * JOML names elements {@code m<column><row>}, so row 2 (the z row) is {@code (m02, m12, m22)} —
     * not {@code (m20, m21, m22)}, which is column 2 and gives the wrong quantity once yaw/pitch/roll
     * rotate the view off identity.
     */
    public static double viewDepth(double m02, double m12, double m22, double rx, double ry, double rz)
    {
        return -(m02 * rx + m12 * ry + m22 * rz);
    }

    /**
     * Whether a projection matrix is orthographic. JOML's perspective matrix carries w-row
     * {@code m23 = -1, m33 = 0}; an orthographic projection has {@code m23 = 0, m33 = 1}. Uses raw
     * values so the check is testable without JOML.
     */
    public static boolean isOrthographic(double m23, double m33)
    {
        return Math.abs(m23) < 1E-5D && Math.abs(m33) > 1E-3D;
    }

    /**
     * World units per screen pixel at the given view depth.
     *
     * <p>Perspective: {@code 2 * depth / (viewportHeight * |m11|)}. Orthographic: the projected
     * scale does not depend on depth, so {@code 2 / (viewportHeight * |m11|)}. Returns -1 for
     * invalid matrices, non-positive viewport heights or a perspective point behind the camera's
     * near plane; orthographic handles do not depend on depth and stay valid for any point that
     * projects into the frame.</p>
     */
    public static double worldPerPixel(double viewDepth, double viewHeight, double projM11, boolean orthographic)
    {
        if (!(viewHeight > 0D) || Double.isNaN(viewHeight) || Double.isInfinite(viewHeight))
        {
            return -1D;
        }

        double m11 = Math.abs(projM11);

        if (!(m11 > 1E-6D) || Double.isNaN(m11) || Double.isInfinite(m11))
        {
            return -1D;
        }

        if (orthographic)
        {
            return 2D / (viewHeight * m11);
        }

        if (!(viewDepth > 0.05D) || Double.isNaN(viewDepth) || Double.isInfinite(viewDepth))
        {
            return -1D;
        }

        return 2D * viewDepth / (viewHeight * m11);
    }

    /** Backwards-compatible perspective-only overload. */
    public static double worldPerPixel(double viewDepth, double viewHeight, double projM11)
    {
        return worldPerPixel(viewDepth, viewHeight, projM11, false);
    }

    /**
     * OpenGL clip-space visibility shared by drawing and picking (perspective AND orthographic).
     * Requires finite clip coordinates, {@code w > eps} (rejects perspective points behind the eye),
     * and NDC depth {@code -w - eps <= clipZ <= w + eps} (near/far clip planes for both projection
     * types; in ortho w == 1 so points behind the eye fail clipZ >= -w). X/Y are deliberately NOT
     * restricted to [-1, 1] so off-screen vertices of lines crossing the viewport are preserved.
     */
    public static boolean clipSpaceVisible(double clipX, double clipY, double clipZ, double w, boolean orthographic)
    {
        if (!LensCalibration.finite(clipX) || !LensCalibration.finite(clipY)
            || !LensCalibration.finite(clipZ) || !LensCalibration.finite(w))
        {
            return false;
        }

        double eps = 1E-4D;
        double minW = orthographic ? 1E-6D : 1E-5D;

        if (!(w > minW))
        {
            return false;
        }

        return clipZ >= -w - eps && clipZ <= w + eps;
    }

    /**
     * Camera-relative world point clip visibility computed directly from view row 2 and projection
     * row/column z terms. For standard JOML perspective/ortho matrices row 2 has m02=m12=0, so
     * clipZ = m22*zView + m32 and w = m23*zView + m33; we compute the general linear form including
     * m02/m12 via zView only (projection row 2 x/y weights are zero in BBS's matrices). Used by Batch
     * so drawing visibility and projector picking share one rule.
     */
    public static boolean viewPointClipVisible(double viewM02, double viewM12, double viewM22,
        double rx, double ry, double rz, double projM22, double projM32, double projM23, double projM33, boolean orthographic)
    {
        if (!LensCalibration.finite(rx) || !LensCalibration.finite(ry) || !LensCalibration.finite(rz))
        {
            return false;
        }

        /* viewZ is view-space z (negative in front of camera; depth = -viewZ). */
        double viewZ = viewM02 * rx + viewM12 * ry + viewM22 * rz;
        double clipZ = projM22 * viewZ + projM32;
        double wClip = projM23 * viewZ + projM33;

        return clipSpaceVisible(0D, 0D, clipZ, wClip, orthographic);
    }

    /**
     * Parallel view direction pointing from scene toward camera in world space for an orthographic
     * camera: R^T * (0,0,1) = (m02, m12, m22) of the orthonormal view rotation (row 2). Normalized.
     */
    public static Vec3 orthoCameraDirection(double viewM02, double viewM12, double viewM22)
    {
        double len = Math.sqrt(viewM02 * viewM02 + viewM12 * viewM12 + viewM22 * viewM22);

        if (!(len > 1E-9D) || !LensCalibration.finite(len))
        {
            return new Vec3(0D, 0D, 1D);
        }

        return new Vec3(viewM02 / len, viewM12 / len, viewM22 / len);
    }

    /**
     * Line ribbon width direction (cross of segment direction with sight direction) in world units,
     * before scaling to pixel width. Perspective uses camera-relative midpoint (mx, my, mz); ortho
     * uses the constant parallel forward sight vector (from camera into scene = -towardCamera) so
     * parallel lines at different screen positions get identical screen-space widths.
     */
    public static Vec3 ribbonSideVector(double dx, double dy, double dz, double mx, double my, double mz,
        double viewM02, double viewM12, double viewM22, boolean orthographic)
    {
        double sxDir, syDir, szDir;

        if (orthographic)
        {
            Vec3 toCam = orthoCameraDirection(viewM02, viewM12, viewM22);
            sxDir = -toCam.x;
            syDir = -toCam.y;
            szDir = -toCam.z;
        }
        else
        {
            sxDir = mx;
            syDir = my;
            szDir = mz;
        }

        /* Matches original cross(d, sight): s = d x sight. */
        double sx = dy * szDir - dz * syDir;
        double sy = dz * sxDir - dx * szDir;
        double sz = dx * syDir - dy * sxDir;

        return new Vec3(sx, sy, sz);
    }
}
