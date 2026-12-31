package com.movablecamera.client;

import com.movablecamera.preset.PresetStore;
import net.fabricmc.loader.api.FabricLoader;

import java.io.File;

/**
 * Process-wide access to the addon's own preset library, stored under
 * {@code <game>/config/movable-camera/} — outside every save and separately from BBS's presets.
 */
public final class MovableCameraStore
{
    private static PresetStore store;

    private MovableCameraStore()
    {}

    public static synchronized PresetStore get()
    {
        if (store == null)
        {
            File configDir = FabricLoader.getInstance().getConfigDir().toFile();

            store = new PresetStore(new File(configDir, "movable-camera"));
        }

        return store;
    }
}
