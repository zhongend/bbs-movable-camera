package com.movablecamera.client;

import com.movablecamera.preset.MovableCameraSettings;
import mchorse.bbs_mod.settings.ui.UISettingsOverlayPanel;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;

/** Opens BBS's settings screen directly on this addon's dedicated preset-library section. */
public final class PresetLibrarySettingsOpener
{
    private PresetLibrarySettingsOpener()
    {}

    public static void openLibrarySection(UIContext context)
    {
        if (context == null)
        {
            return;
        }

        UISettingsOverlayPanel panel = new UISettingsOverlayPanel();

        UIOverlay.addOverlay(context, panel, 700, 540);
        panel.showCategory(MovableCameraSettings.MODULE_ID, MovableCameraSettings.CATEGORY_LIBRARY);
    }
}
