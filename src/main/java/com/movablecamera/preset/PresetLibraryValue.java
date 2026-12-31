package com.movablecamera.preset;

import mchorse.bbs_mod.settings.values.core.ValueGroup;

/**
 * Marker value placed in BBS's {@code movablecamera} settings module so the library section renders
 * the full interactive preset library widget via {@code UIValueMap} (registered through
 * {@code RegisterValueWidgetsEvent}). Holds no serializable children.
 */
public class PresetLibraryValue extends ValueGroup
{
    public static final String ID = "preset_library";

    public PresetLibraryValue()
    {
        super(ID);
    }

    @Override
    public boolean isDefault()
    {
        return true;
    }
}
