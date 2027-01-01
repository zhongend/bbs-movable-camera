package com.movablecamera.core;

/**
 * Pure lifecycle rules for the placement preview: pre-entry conflict detection, world/film/panel
 * identity validity and exact restoration decisions on cancel or failed start. Free of BBS/MC types
 * so kernel tests verify the exact production rules.
 */
public final class PlacementLifecycle
{
    public static final int CONFLICT_NONE = 0;
    public static final int CONFLICT_RECORDING = 1;
    public static final int CONFLICT_EXPORT = 2;
    public static final int CONFLICT_CONTROL = 3;

    private PlacementLifecycle()
    {}

    /** Pre-entry conflicts: never silently interrupt recording/export or exit character control. */
    public static int preflightConflict(boolean controllerRecording, boolean videoRecording, boolean videoExporting, boolean controllingCharacter)
    {
        if (controllerRecording || videoRecording)
        {
            return CONFLICT_RECORDING;
        }

        if (videoExporting)
        {
            return CONFLICT_EXPORT;
        }

        if (controllingCharacter)
        {
            return CONFLICT_CONTROL;
        }

        return CONFLICT_NONE;
    }

    /**
     * Combined context validity from object-identity checks performed by the caller. World identity
     * catches dimension changes, world leave and server reconnects (new ClientWorld object).
     */
    public static boolean contextStillValid(boolean sameWorldIdentity, boolean sameFilmIdentity,
        boolean dashboardStillCurrent, boolean panelStillSelected, boolean previewPresent)
    {
        return sameWorldIdentity && sameFilmIdentity && dashboardStillCurrent && panelStillSelected && previewPresent;
    }

    /** Exact temporary-state restoration plan (never reactivates closed panels; always restores global setting). */
    public static final class RestorePlan
    {
        public final boolean restorePlayback;
        public final boolean restoreFlight;
        public final boolean restoreCursor;
        public final boolean restoreFollowSetting;

        RestorePlan(boolean restorePlayback, boolean restoreFlight, boolean restoreCursor, boolean restoreFollowSetting)
        {
            this.restorePlayback = restorePlayback;
            this.restoreFlight = restoreFlight;
            this.restoreCursor = restoreCursor;
            this.restoreFollowSetting = restoreFollowSetting;
        }
    }

    public static RestorePlan computeRestore(boolean restoreOriginal, boolean pausedByStage, boolean originalWasPlaying,
        boolean flightDisabledByStage, boolean originalWasFlying, boolean followSettingSuppressed,
        boolean editorContextIntact, boolean panelStillRunning, boolean panelStillFlying)
    {
        boolean safeEditor = restoreOriginal && editorContextIntact;

        boolean restorePlayback = safeEditor && pausedByStage && originalWasPlaying && !panelStillRunning;
        boolean restoreFlight = safeEditor && flightDisabledByStage && originalWasFlying && !panelStillFlying;
        boolean restoreCursor = safeEditor;

        /* Follow-camera is a global BBS setting temporarily suppressed by this stage: always restore it
         * exactly once, independent of panel state (never touches panel playback/flight). */
        boolean restoreFollowSetting = followSettingSuppressed;

        return new RestorePlan(restorePlayback, restoreFlight, restoreCursor, restoreFollowSetting);
    }
}
