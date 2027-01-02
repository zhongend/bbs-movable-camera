package com.movablecamera;

import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.clip.WorldSwitchClip;
import mchorse.bbs_mod.api.BBSAddonMod;
import mchorse.bbs_mod.api.BBSApi;
import mchorse.bbs_mod.api.Subscribe;
import mchorse.bbs_mod.api.events.RegisterCameraClipsEvent;
import mchorse.bbs_mod.api.events.RegisterSourcePacksEvent;
import mchorse.bbs_mod.camera.clips.ClipFactoryData;
import mchorse.bbs_mod.ui.utils.icons.Icons;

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

    /** Registers the camera clip type on BOTH sides; must live on bbs-addon (posted in common init). */
    @Subscribe
    public void onCameraClips(RegisterCameraClipsEvent event)
    {
        event.factory.register(MovableCameraClip.LINK, MovableCameraClip.class, new ClipFactoryData(Icons.CAMERA, 0x10a8c8));
        event.factory.register(WorldSwitchClip.LINK, WorldSwitchClip.class, new ClipFactoryData(Icons.LINK, 0xb36ce1));
    }

    /**
     * Registers the addon's own module inside BBS's settings screen on RegisterSettingsEvent
     * (posted in common init after bbs-addon subscribers are attached).
     */
    @Subscribe
    public void onSettings(mchorse.bbs_mod.api.events.RegisterSettingsEvent event)
    {
        com.movablecamera.preset.MovableCameraSettings.register(event);
    }
}
