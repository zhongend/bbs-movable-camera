package com.movablecamera.client;

import mchorse.bbs_mod.l10n.keys.IKey;

import java.util.Arrays;
import java.util.List;

/**
 * BBS settings module/category/value labels are looked up by BBS itself via
 * {@code UIValueFactory}'s naming convention. Warming them at client ready resolves each key once
 * through {@link mchorse.bbs_mod.l10n.L10n} so BBS settings never render raw keys on first open.
 */
public final class PresetSettingsLabels
{
    private PresetSettingsLabels()
    {}

    public static List<IKey> all()
    {
        return Arrays.asList(
            MCKeys.CFG_AUTOPLAY_COMMENT,
            MCKeys.CFG_AUTOPLAY_LABEL,
            MCKeys.CFG_BIRD_PITCH_COMMENT,
            MCKeys.CFG_BIRD_PITCH_LABEL,
            MCKeys.CFG_BIRD_SCALE_COMMENT,
            MCKeys.CFG_BIRD_SCALE_LABEL,
            MCKeys.CFG_DEFCAT_COMMENT,
            MCKeys.CFG_DEFCAT_LABEL,
            MCKeys.CFG_GIZMO_SCALE_LABEL,
            MCKeys.CFG_GIZMO_SCALE_COMMENT,
            MCKeys.CFG_GIZMO_LABELS_LABEL,
            MCKeys.CFG_GIZMO_LABELS_COMMENT,
            MCKeys.CFG_GIZMO_DRAG_LABEL,
            MCKeys.CFG_GIZMO_DRAG_COMMENT,
            MCKeys.CFG_LIBRARY_ITEM,
            MCKeys.CFG_LIBRARY_TITLE,
            MCKeys.CFG_LIBRARY_TOOLTIP,
            MCKeys.CFG_MODULE_TITLE,
            MCKeys.CFG_PLACEMENT_TITLE,
            MCKeys.CFG_PLACEMENT_TOOLTIP,
            MCKeys.CFG_PLACE_DIST_COMMENT,
            MCKeys.CFG_PLACE_DIST_LABEL,
            MCKeys.CFG_SNAP_COMMENT,
            MCKeys.CFG_SNAP_LABEL
        );
    }

    public static int warmUp()
    {
        int nonEmpty = 0;

        for (IKey key : all())
        {
            String text = key.get();

            if (text != null && !text.isEmpty())
            {
                nonEmpty += 1;
            }
        }

        return nonEmpty;
    }
}
