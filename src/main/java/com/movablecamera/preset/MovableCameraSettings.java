package com.movablecamera.preset;

import mchorse.bbs_mod.api.events.RegisterSettingsEvent;
import mchorse.bbs_mod.settings.values.core.ValueString;
import mchorse.bbs_mod.settings.values.numeric.ValueBoolean;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.ui.utils.icons.Icons;

/**
 * Addon settings registered inside BBS's own settings screen as a dedicated {@code movablecamera}
 * module with its own left-column sections. Uses BBS's official {@link RegisterSettingsEvent}
 * and {@code SettingsBuilder} so values persist in BBS's settings folder.
 */
public final class MovableCameraSettings
{
    public static final String MODULE_ID = "movablecamera";
    public static final String CATEGORY_LIBRARY = "library";
    public static final String CATEGORY_PLACEMENT = "placement";

    private static ValueBoolean autoPlay;
    private static ValueFloat placeDistance;
    private static ValueFloat birdEyePitch;
    private static ValueFloat birdEyeDistanceScale;
    private static ValueFloat moveSnap;
    private static ValueString defaultCategory;
    private static ValueFloat gizmoScale;
    private static ValueBoolean showGizmoLabels;
    private static ValueBoolean showGizmoDragValues;

    public static final class WorldSettingsValue extends mchorse.bbs_mod.settings.values.core.ValueGroup
    {
        public WorldSettingsValue() { super("options"); }
        @Override public boolean isDefault() { return true; }
    }

    private MovableCameraSettings()
    {}

    /** Invoked from the common bbs-addon entrypoint on RegisterSettingsEvent (subscribed before post). */
    public static void register(RegisterSettingsEvent event)
    {
        event.register(Icons.CAMERA, MODULE_ID, (builder) ->
        {
            builder.category(CATEGORY_LIBRARY, Icons.CAMERA);
            builder.register(new PresetLibraryValue());

            builder.category("worlds", Icons.LINK);
            builder.register(new WorldSettingsValue());

            builder.category(CATEGORY_PLACEMENT, Icons.SETTINGS);

            autoPlay = builder.getBoolean("auto_play", true);
            placeDistance = builder.getFloat("place_distance", 4F, 0F, 64F);
            birdEyePitch = builder.getFloat("bird_eye_pitch", 55F, 25F, 85F);
            birdEyeDistanceScale = builder.getFloat("bird_eye_distance_scale", 1F, 0.5F, 3F);
            moveSnap = builder.getFloat("move_snap", 0.25F, 0F, 4F);
            defaultCategory = builder.getString("default_category", "");
            gizmoScale = builder.getFloat("gizmo_scale", 1F, 0.5F, 1.5F);
            showGizmoLabels = builder.getBoolean("show_gizmo_labels", true);
            showGizmoDragValues = builder.getBoolean("show_gizmo_drag_values", true);
        });
    }

    public static boolean autoPlay()
    {
        return autoPlay == null || autoPlay.get();
    }

    public static double placeDistance()
    {
        return placeDistance == null ? 4D : placeDistance.get();
    }

    public static float birdEyePitch()
    {
        return birdEyePitch == null ? 55F : birdEyePitch.get();
    }

    public static float birdEyeDistanceScale()
    {
        return birdEyeDistanceScale == null ? 1F : birdEyeDistanceScale.get();
    }

    public static double moveSnap()
    {
        return moveSnap == null ? 0.25D : moveSnap.get();
    }

    public static String defaultCategory()
    {
        return defaultCategory == null || defaultCategory.get() == null ? "" : defaultCategory.get();
    }

    public static float gizmoScale()
    {
        return gizmoScale == null ? 1F : gizmoScale.get();
    }

    public static boolean showGizmoLabels()
    {
        return showGizmoLabels == null || showGizmoLabels.get();
    }

    public static boolean showGizmoDragValues()
    {
        return showGizmoDragValues == null || showGizmoDragValues.get();
    }
}
