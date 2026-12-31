package com.movablecamera;

import mchorse.bbs_mod.api.BBSAddonMod;
import mchorse.bbs_mod.api.BBSApi;
import mchorse.bbs_mod.api.Subscribe;
import mchorse.bbs_mod.api.events.RegisterSourcePacksEvent;

/**
 * Common (both sides) entry point of the Movable Camera Layer addon.
 */
public class MovableCameraAddon implements BBSAddonMod
{
    public static final String MOD_ID = "movablecamera";

    @Subscribe
    public void onSourcePacks(RegisterSourcePacksEvent event)
    {
        BBSApi.requireVersion(MOD_ID, 1);
        event.registerAddon(MOD_ID, MovableCameraAddon.class);
    }
}
