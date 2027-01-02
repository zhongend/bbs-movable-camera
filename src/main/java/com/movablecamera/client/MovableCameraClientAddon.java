package com.movablecamera.client;

import com.movablecamera.MovableCameraAddon;
import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.clip.WorldSwitchClip;
import com.movablecamera.client.world.UIWorldSwitchClip;
import com.movablecamera.preset.MovableCameraSettings;
import com.movablecamera.preset.PresetLibraryValue;
import mchorse.bbs_mod.api.BBSAddonMod;
import mchorse.bbs_mod.api.Subscribe;
import mchorse.bbs_mod.api.client.events.BBSClientReadyEvent;
import mchorse.bbs_mod.api.client.events.RegisterClipPanelsEvent;
import mchorse.bbs_mod.api.client.events.RegisterFilmToolsEvent;
import mchorse.bbs_mod.api.client.events.RegisterL10nEvent;
import mchorse.bbs_mod.api.client.events.RegisterPreviewOverlaysEvent;
import mchorse.bbs_mod.api.client.events.RegisterValueWidgetsEvent;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.framework.UIBaseMenu;
import mchorse.bbs_mod.ui.framework.UIScreen;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;

/**
 * BBS client addon registration. The local-world lifecycle and playback hooks live
 * separately in client.world and its client-only mixins.
 */
public class MovableCameraClientAddon implements BBSAddonMod
{
    public static final Logger LOGGER = LoggerFactory.getLogger("movablecamera");

    public MovableCameraClientAddon()
    {
        /* Give BBS's default fromCamera(Camera) access to the active film editor's live entities. */
        MovableCameraClip.setLiveContextProvider(() ->
        {
            UIBaseMenu menu = UIScreen.getCurrentMenu();

            if (!(menu instanceof mchorse.bbs_mod.ui.dashboard.UIDashboard dashboard))
            {
                return null;
            }

            if (!(dashboard.getPanels().panel instanceof UIFilmPanel panel) || panel.getRunner() == null)
            {
                return null;
            }

            return panel.getRunner().getContext();
        });

        /* Keep placement safety checks running even when the preview HUD is not being drawn. */
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> PlacementStage.tickSafety());

        /* Trajectory samples are cached until a completed film edit transaction invalidates them. */
        mchorse.bbs_mod.api.client.events.FilmEditEvents.CHANGED.register((film, values, cause) -> CameraTrajectory.invalidate());
    }

    @Subscribe
    public void onL10n(RegisterL10nEvent event)
    {
        /* Only languages we actually ship files for; other languages fall back to en_us. */
        event.l10n.register((lang) -> ("en_us".equals(lang) || "zh_cn".equals(lang))
            ? Collections.singletonList(new Link(MovableCameraAddon.MOD_ID, "lang/" + lang + ".json"))
            : Collections.emptyList());
    }

    @Subscribe
    public void onClientReady(BBSClientReadyEvent event)
    {
        /* Touch the store early so its folders exist before the first capture. */
        MovableCameraStore.get();
        PresetSettingsLabels.warmUp();
        LOGGER.info("Movable Camera Layer ready ({} presets in library).", MovableCameraStore.get().size());
    }

    /** Gives the clip type its properties panel (keyframes + anchor section). */
    @Subscribe
    public void onClipPanels(RegisterClipPanelsEvent event)
    {
        event.register(WorldSwitchClip.class, UIWorldSwitchClip::new);
        event.register(MovableCameraClip.class, (clip, delegate) -> new UIMovableCameraClip(clip, delegate));
    }

    /** Registers the preview tool: layer gizmo/trajectory normally, placement-stage gizmo while placing. */
    @Subscribe
    public void onFilmTools(RegisterFilmToolsEvent event)
    {
        event.register(MovableCameraTool::new);
    }

    /** Renders the embedded preset library widget inside our BBS settings section. */
    @Subscribe
    public void onValueWidgets(RegisterValueWidgetsEvent event)
    {
        event.register(MovableCameraSettings.WorldSettingsValue.class, (value, element) -> UIWorldSwitchClip.settings());
        event.register(PresetLibraryValue.class, (value, element) ->
            Collections.<UIElement>singletonList(new UIPresetLibrarySettingsView()));
    }

    /** Adds the non-modal Cities: Skylines placement HUD layer over every film preview. */
    @Subscribe
    public void onPreviewOverlays(RegisterPreviewOverlaysEvent event)
    {
        event.register(PlacementOverlayElement::new);
    }
}
