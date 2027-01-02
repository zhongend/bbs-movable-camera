package com.movablecamera.client.world;

import com.movablecamera.client.world.mixin.FilmRootAccess;
import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.actions.ActionPlayer;
import mchorse.bbs_mod.actions.PlayerType;
import mchorse.bbs_mod.camera.Camera;
import mchorse.bbs_mod.camera.controller.PlayCameraController;
import mchorse.bbs_mod.film.*;
import mchorse.bbs_mod.network.ClientNetwork;
import mchorse.bbs_mod.ui.ContentType;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.framework.UIScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.server.integrated.IntegratedServer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

/** Destination ownership is tested again on the relevant thread before each side effect. */
final class FilmPlayback
{
    static void checkRoot(IntegratedServer server, Path expected) throws IOException
    {
        var selected = FilmRootAccess.movablecamera$worldFolder();
        if (!WorldSlot.ownsFilms(server) || selected == null || !Files.isDirectory(expected)
            || !Files.isSameFile(selected.toPath(), WorldProtection.root(server))
            || !Files.isSameFile(expected, WorldProtection.root(server).resolve("bbs/films"))
            || !Files.isSameFile(expected, BBSMod.getFilms().getFolder().toPath()))
            throw new WorldProtection.Blocked("library");
    }

    static void checkLibrary(MinecraftClient mc, IntegratedServer server, Path root) throws IOException
    {
        if (mc.getServer() != server || !mc.isIntegratedServerRunning() || !ClientNetwork.isIsBBSModOnServer())
            throw new WorldProtection.Blocked("library");
        checkRoot(server, root);
        var folder = ContentType.FILMS.getRepository().getFolder();
        if (folder == null || !Files.isSameFile(root, folder.toPath())) throw new WorldProtection.Blocked("library");
    }

    private final IntegratedServer server;
    private final TransitionPlan plan;
    private final Path root;
    private final boolean formal;
    private volatile boolean cancelled;
    private volatile ActionPlayer action;
    private UIFilmPanel panel;
    private FirstPersonFilmController controller;
    private Film film;
    private ShotCamera camera;
    private boolean released;
    private static ShotCamera installed;

    FilmPlayback(IntegratedServer server, TransitionPlan plan, Path root, boolean formal)
    {
        this.server = server;
        this.plan = plan;
        this.root = root;
        this.formal = formal && plan.autoplay();
    }

    CompletableFuture<Void> open(MinecraftClient mc, WorldSwitcher worlds, boolean fullscreen) throws IOException
    {
        checkLibrary(mc, server, root);
        FilmCatalog.file(root, plan.film());
        film = BBSMod.getFilms().load(plan.film());
        if (film == null || !plan.film().equals(film.getId())) throw new WorldProtection.Blocked("missing_film");
        if (plan.start() >= film.camera.calculateDuration()) throw new WorldProtection.Blocked("range");

        if (formal)
        {
            controller = new ArrivingFilm(film, plan.start());
            if (!film.hasFirstPerson())
            {
                camera = new ShotCamera(controller);
                BBSModClient.getCameraController().add(camera);
                installed = camera;
            }
            BBSModClient.getFilms().add(controller);
        }
        else
        {
            var dashboard = BBSModClient.getDashboard();
            panel = dashboard.getPanel(UIFilmPanel.class);
            if (panel == null || panel.getData() != null) throw new WorldProtection.Blocked("library");
            UIScreen.open(dashboard);
            if (dashboard.getPanels().panel != panel) dashboard.setPanel(panel);
            if (UIScreen.getCurrentMenu() != dashboard || panel.getContext() == null)
                throw new WorldProtection.Blocked("library");
            // fill() sends RESTART using the current runner tick, and creates entities there.
            panel.getRunner().setPlaying(false);
            panel.getRunner().setCursor(plan.start());
            panel.fill(film);
            int preference = mchorse.bbs_mod.BBSSettings.editorCameraMode.get();
            panel.getController().setPov(0);
            mchorse.bbs_mod.BBSSettings.editorCameraMode.set(preference);
            panel.cameraEditor.clips.getXAxis().shiftIntoMiddle(plan.start());
            if (fullscreen && plan.autoplay())
            {
                dashboard.main.setVisible(false);
                dashboard.resize(dashboard.width, dashboard.height);
                UIFilmPanel.applyExportSizeToBBS();
            }
        }
        // A local network barrier orders RESTART before checking the actual action player.
        return worlds.afterFilmPackets(server).thenCompose(ignored -> WorldSwitcher.task(server, () ->
        {
            if (cancelled || !WorldSlot.ownsFilms(server)) throw new WorldProtection.Blocked("cancelled");
            checkRoot(server, root);
            var players = server.getPlayerManager().getPlayerList();
            if (players.size() != 1 || !server.isHost(players.get(0).getGameProfile()))
                throw new WorldProtection.Blocked("local");
            var player = players.get(0);
            var actions = BBSMod.getActions();
            if (formal)
            {
                if (WorldSlot.busy()) throw new WorldProtection.Blocked("busy");
                Film copy = BBSMod.getFilms().load(plan.film());
                if (copy == null || copy.camera.calculateDuration() <= plan.start())
                    throw new WorldProtection.Blocked("missing_film");
                if (cancelled || !WorldSlot.ownsFilms(server)) throw new WorldProtection.Blocked("cancelled");
                action = actions.play(player, player.getServerWorld(), copy, plan.start());
                action.playing = false;
                action.goTo(0, plan.start());
                if (cancelled) { stopAction(); throw new WorldProtection.Blocked("cancelled"); }
            }
            else action = actions.getPlayer(plan.film());
            if (action == null || !action.isPlayedBy(player) || action.getWorld() != player.getServerWorld()
                || action.type != (formal ? PlayerType.NORMAL : PlayerType.FILM_EDITOR)
                || action.tick != plan.start() || action.playing) throw new WorldProtection.Blocked("library");
            return null;
        }));
    }

    boolean matches(BaseFilmController drawn)
    {
        return drawn != null && drawn.film == film && drawn.getTick() == plan.start()
            && (formal ? drawn == controller && (camera == null || BBSModClient.getCameraController().getCurrent() == camera)
                       : panel != null && panel.getController().editorController == drawn
                         && BBSModClient.getCameraController().getCurrent() == panel.getRunner());
    }

    boolean valid()
    {
        if (cancelled) return false;
        if (formal) return MinecraftClient.getInstance().currentScreen == null
            && BBSModClient.getFilms().getControllers().contains(controller)
            && (released || controller.paused && controller.tick == plan.start());
        return panel != null && visibleHere() && (released || !panel.isRunning() && panel.getCursor() == plan.start());
    }

    void release() throws IOException
    {
        if (!valid() || !WorldSlot.ownsFilms(server)) throw new WorldProtection.Blocked("library");
        FilmCatalog.file(root, plan.film());
        released = true;
        if (!plan.autoplay()) return;
        if (formal)
        {
            server.execute(() ->
            {
                if (!cancelled && WorldSlot.ownsFilms(server) && BBSMod.getActions().getPlayer(plan.film()) == action)
                    action.playing = true;
            });
            controller.getContext().playing = true;
            controller.paused = false;
            FilmTransitionCoordinator.continueAt(controller, film, plan.start());
        }
        else
        {
            if (panel.getCursor() != plan.start() || panel.isRunning()) throw new WorldProtection.Blocked("cancelled");
            panel.togglePlayback();
            FilmTransitionCoordinator.continueAt(panel.getRunner(), film, plan.start());
        }
    }

    private void stopAction()
    {
        if (WorldSlot.ownsFilms(server) && action != null && BBSMod.getActions().getPlayer(plan.film()) == action)
            BBSMod.getActions().stop(plan.film());
    }

    void cancel(MinecraftClient mc)
    {
        cancelled = true;
        if (formal)
        {
            if (WorldSlot.alive(server)) server.execute(this::stopAction);
            if (mc.getServer() == server && controller != null && BBSModClient.getFilms().getControllers().contains(controller))
                Films.stopFilm(plan.film());
            if (camera != null) camera.detach();
        }
        else if (mc.getServer() == server && panel != null && visibleHere() && panel.isRunning()
            && !FilmTransitionCoordinator.recording(panel)) panel.togglePlayback();
    }

    // BBS resets CameraController.current on disconnect but retains its controller list.
    // Detach only our shot, including an ordinary quit after the handoff has finished.
    static void disconnect()
    {
        if (installed != null) installed.detach();
    }

    static void shutdown(BaseFilmController controller)
    {
        if (installed != null && installed.controller == controller) installed.detach();
    }

    /** The normal world hotkeys consult a Dashboard which was discarded at disconnect.
     * Only take them over while a world film opened by this handoff is still running. */
    static boolean control(boolean pause)
    {
        if (MinecraftClient.getInstance().currentScreen != null) return false;
        for (var current : BBSModClient.getFilms().getControllers())
        {
            if (current instanceof ArrivingFilm)
            {
                if (pause) Films.pauseFilm(current.film.getId());
                else ClientNetwork.sendToggleFilm(current.film.getId(), true);
                return true;
            }
        }
        return false;
    }

    static final class ArrivingFilm extends FirstPersonFilmController
    {
        ArrivingFilm(Film film, int start)
        {
            super(film);
            tick = start;
            paused = true;
            getContext().playing = false;
            super.createEntities();
        }

        @Override public void createEntities()
        {
            // WorldFilmController calls this before it initializes its context. Defer that
            // one call until we know the actual landing tick, including the CREATED event.
            if (getContext() != null) super.createEntities();
        }

        @Override public void togglePause()
        {
            super.togglePause();
            getContext().playing = !paused;
        }
    }

    private boolean visibleHere() { return panel.getData() == film && FilmTransitionCoordinator.visible(panel); }

    /** BBS's standard camera starts at zero. Tie it to the real film clock, including pause and nonzero starts. */
    private static final class ShotCamera extends PlayCameraController
    {
        private final FirstPersonFilmController controller;
        ShotCamera(FirstPersonFilmController controller)
        {
            super(controller.film.camera);
            this.controller = controller;
            getContext().entities.putAll(controller.getEntities());
        }

        @Override public void setup(Camera camera, float delta)
        {
            getContext().playing = !controller.paused;
            apply(camera, controller.tick, controller.paused ? 0 : delta);
        }

        void detach()
        {
            if (installed != this) return;
            installed = null;
            BBSModClient.getCameraController().remove(this);
            getContext().shutdown();
        }

        @Override public void update()
        {
            if (!BBSModClient.getFilms().getControllers().contains(controller) || controller.hasFinished()) detach();
        }
    }
}
