package com.movablecamera.client;

import com.movablecamera.MovableCameraAddon;
import com.movablecamera.clip.MovableCameraClip;
import mchorse.bbs_mod.api.BBSAddonMod;
import mchorse.bbs_mod.api.Subscribe;
import mchorse.bbs_mod.api.client.events.BBSClientReadyEvent;
import mchorse.bbs_mod.api.client.events.RegisterClipPanelsEvent;
import mchorse.bbs_mod.api.client.events.RegisterDashboardPanelsEvent;
import mchorse.bbs_mod.api.client.events.RegisterFilmToolsEvent;
import mchorse.bbs_mod.api.client.events.RegisterL10nEvent;
import mchorse.bbs_mod.api.events.RegisterCameraClipsEvent;
import mchorse.bbs_mod.camera.clips.ClipFactoryData;
import mchorse.bbs_mod.ui.dashboard.UIDashboard;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.framework.UIBaseMenu;
import mchorse.bbs_mod.ui.framework.UIScreen;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.ui.utils.icons.Icons;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Client entry point. Everything that touches BBS client classes is wired here so the dedicated
 * server never loads them. All hooks are the official addon API; nothing in BBS is patched.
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

            if (!(menu instanceof UIDashboard dashboard))
            {
                return null;
            }

            if (!(dashboard.getPanels().panel instanceof UIFilmPanel panel) || panel.getRunner() == null)
            {
                return null;
            }

            return panel.getRunner().getContext();
        });
    }

    @Subscribe
    public void onL10n(RegisterL10nEvent event)
    {
        /* Only languages we actually ship files for; other languages fall back to en_us. */
        event.l10n.register((lang) -> ("en_us".equals(lang) || "zh_cn".equals(lang))
            ? java.util.Collections.singletonList(new Link(MovableCameraAddon.MOD_ID, "lang/" + lang + ".json"))
            : java.util.Collections.emptyList());
    }

    @Subscribe
    public void onClientReady(BBSClientReadyEvent event)
    {
        /* Touch the store early so its folders exist before the first capture. */
        MovableCameraStore.get();
        LOGGER.info("Movable Camera Layer ready ({} presets in library).", MovableCameraStore.get().size());
    }

    /** Registers the movable camera layer as a first-class camera clip type. */
    @Subscribe
    public void onCameraClips(RegisterCameraClipsEvent event)
    {
        event.factory.register(MovableCameraClip.LINK, MovableCameraClip.class, new ClipFactoryData(Icons.CAMERA, 0x10a8c8));
    }

    /** Gives the clip type its properties panel (keyframes + anchor section). */
    @Subscribe
    public void onClipPanels(RegisterClipPanelsEvent event)
    {
        event.register(MovableCameraClip.class, (clip, delegate) -> new UIMovableCameraClip(clip, delegate));
    }

    /** Adds the floating "presets" button to the film editor preview. */
    @Subscribe
    public void onFilmTools(RegisterFilmToolsEvent event)
    {
        event.register(MovableCameraTool::new);
    }

    /** Adds the addon's own preset library manager to the dashboard taskbar. */
    @Subscribe
    public void onDashboardPanels(RegisterDashboardPanelsEvent event)
    {
        event.dashboard.getPanels().registerPanel(new UIPresetManagerPanel(event.dashboard, MovableCameraStore.get()), MCKeys.MANAGER_TITLE, Icons.CAMERA);
    }
}
