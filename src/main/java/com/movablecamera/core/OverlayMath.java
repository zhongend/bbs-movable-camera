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
     * Editing affordances (trajectory and anchor manipulator) may only be drawn in a paused,
     * non-camera-lens preview outside any recording or export. Camera-POV and actor first-person
     * views are both first-person frames and both excluded, as are playback (running or paused
     * playback preview), take recording, video capture and video export warm-up.
     */
    public static boolean allowOverlays(
        boolean flying,
        boolean running,
        boolean playing,
        boolean cameraPov,
        boolean firstPersonPov,
        boolean takeRecording,
        boolean videoRecording,
        boolean videoExporting
    )
    {
        return !flying
            && !running
            && !playing
            && !cameraPov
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

    /** Screen-space button claims a click when left-clicked inside its rectangle, before gizmos. */
    public static boolean buttonClickFirst(int mouseButton, boolean insideButton)
    {
        return mouseButton == 0 && insideButton;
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

    /** World units per screen pixel at the given view depth, for a perspective camera. */
    public static double worldPerPixel(double viewDepth, double viewHeight, double projM11)
    {
        double d = Math.max(viewDepth, 0.05D);
        double h = viewHeight > 0D ? viewHeight : 480D;
        double m11 = Math.max(projM11, 0.01F);

        return 2D * d / (h * m11);
    }
}
