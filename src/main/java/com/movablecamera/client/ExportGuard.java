package com.movablecamera.client;

import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.client.BBSRendering;

import java.lang.reflect.Field;

/**
 * Final-output isolation gate. BBS captures the world framebuffer into its export texture on the
 * frame BEFORE {@code scheduleAfterNextExportFrame} starts the recorder (or takes a screenshot),
 * so checking only {@code isRecording()} misses the first frame (the editor frame with overlays
 * becomes frame 1). While a pending export action exists, or a recorder is active, every editing
 * overlay of this addon is suppressed from the world pass so the output texture only ever sees
 * the film itself. No frames are trimmed, hidden permanently or delayed.
 */
public final class ExportGuard
{
    private static Field pendingField;
    private static boolean pendingFieldResolved;

    private ExportGuard()
    {}

    public static boolean suppressesEditingOverlays()
    {
        if (com.movablecamera.client.world.CrossFilmExport.holdsEditor() || hasPendingExportAction())
        {
            return true;
        }

        try
        {
            return BBSModClient.getVideoRecorder() != null && BBSModClient.getVideoRecorder().isRecording();
        }
        catch (Throwable ignored)
        {
            return false;
        }
    }

    private static boolean hasPendingExportAction()
    {
        try
        {
            if (!pendingFieldResolved)
            {
                pendingFieldResolved = true;

                try
                {
                    pendingField = BBSRendering.class.getDeclaredField("pendingExportResolutionAction");
                    pendingField.setAccessible(true);
                }
                catch (NoSuchFieldException ignored)
                {
                    pendingField = null;
                }
            }

            return pendingField != null && pendingField.get(null) != null;
        }
        catch (Throwable ignored)
        {
            return false;
        }
    }
}
