package com.movablecamera.client.world;

import mchorse.bbs_mod.actions.ActionState;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.network.ClientNetwork;
import mchorse.bbs_mod.ui.dashboard.UIDashboard;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.framework.UIScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.server.integrated.IntegratedServer;
import java.io.IOException;
import java.nio.file.Path;

/** Keep the BBS editor open while the first foreground backup takes a clean checkpoint. */
record EditorCheckpoint(UIFilmPanel panel, UIDashboard menu, Film film, IntegratedServer source,
                        Path root, FilmWriteReceipt receipt)
{
    static EditorCheckpoint pause(MinecraftClient mc, IntegratedServer source) throws IOException
    {
        var panel = FilmTransitionCoordinator.currentPanel();
        if (panel == null || panel.getData() == null) return null;
        if (!(UIScreen.getCurrentMenu() instanceof UIDashboard menu) || !menu.main.isEnabled()
            || panel.isRunning() || panel.isFlying() || FilmTransitionCoordinator.recording(panel)
            || FilmTransitionCoordinator.active() || !WorldSlot.ownsFilms(source)
            || !ClientNetwork.isIsBBSModOnServer()) throw new WorldProtection.Blocked("busy");
        var film = panel.getData();
        var root = FilmCatalog.root(mc.getLevelStorage().getSavesDirectory(), WorldProtection.id(source));
        FilmPlayback.checkLibrary(mc, source, root);
        var receipt = save(panel, source, root);
        panel.notifyServer(ActionState.STOP);
        menu.main.setEnabled(false);
        return new EditorCheckpoint(panel, menu, film, source, root, receipt);
    }

    static FilmWriteReceipt save(UIFilmPanel panel, IntegratedServer source, Path root) throws IOException
    {
        String id = panel.getData().getId();
        FilmCatalog.editable(root, id);
        try (var receipt = new FilmWriteReceipt(WorldSlot.of(source), id))
        {
            panel.save();
            if (!receipt.success()) throw new WorldProtection.Blocked("film");
            return receipt;
        }
    }

    void resume(MinecraftClient mc)
    {
        menu.main.setEnabled(true);
        if (mc.getServer() == source && WorldSwitcher.available(mc) && WorldSlot.ownsFilms(source)
            && UIScreen.getCurrentMenu() == menu && FilmTransitionCoordinator.visible(panel)
            && panel.getData() == film && !panel.isRunning() && !FilmTransitionCoordinator.recording(panel))
            panel.notifyServer(ActionState.RESTART);
    }
}
