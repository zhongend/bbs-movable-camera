package com.movablecamera.client.world;

import com.movablecamera.client.ExportGuard;
import com.movablecamera.client.PlacementStage;
import com.movablecamera.client.world.mixin.FilmClientMixin;
import com.movablecamera.clip.WorldSwitchClip;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.BBSSettings;
import mchorse.bbs_mod.actions.ActionState;
import mchorse.bbs_mod.api.client.events.FilmEvents;
import mchorse.bbs_mod.api.client.events.FilmEditEvents;
import mchorse.bbs_mod.client.BBSRendering;
import mchorse.bbs_mod.film.*;
import mchorse.bbs_mod.network.ClientNetwork;
import mchorse.bbs_mod.ui.dashboard.UIDashboard;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.film.audio.UIAudioRecorder;
import mchorse.bbs_mod.ui.framework.UIScreen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.network.ClientConnection;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.math.ChunkPos;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static com.movablecamera.client.world.WorldSwitchScreen.text;

/** Client-thread coordinator. Only immutable file requests and server-local checks cross threads.
 * The only state allowed to survive DISCONNECT is a committed handoff to one particular server. */
public final class FilmTransitionCoordinator
{
    public interface QueueStatus { boolean movablecamera$exporting(); }

    private enum Step { OUT, VERIFY, SWITCH, CONNECT, LIBRARY, SYNC, FRAME, IN }
    private static final PlaybackGate gate = new PlaybackGate();
    private static WorldSwitcher worlds;
    private static FilmTransitionCoordinator active;
    private static boolean key;
    private static PlayRequest requested;
    private static long lastArrival;
    private static int consecutive;
    private record PlayRequest(IntegratedServer server, ClientConnection connection, String id, boolean camera, long until) {}
    private record Paths(Path source, Path destination) {}

    private final TransitionCover cover = new TransitionCover();
    private final TransitionPlan plan;
    private final boolean edit, preview, fullscreen;
    private final IntegratedServer source, target;
    private final ClientConnection original;
    private final Screen sourceScreen;
    private final UIFilmPanel panel;
    private final FirstPersonFilmController playing;
    private final Film film;
    private final String id;
    private final long began = now();
    private final long deadline;
    private Step step = Step.OUT;
    private CompletableFuture<Paths> files;
    private CompletableFuture<Void> work;
    private Paths paths;
    private ClientConnection destination;
    private FilmBridgeScreen bridge;
    private FilmPlayback playback;
    private long coveredAt = -1, revealAt;
    private final ArrivalFrames frames = new ArrivalFrames();
    private boolean interrupted;
    private CrossFilmExport export;
    private static long now() { return Util.getMeasuringTimeMs(); }

    private FilmTransitionCoordinator(MinecraftClient mc, TransitionPlan plan, boolean edit, boolean preview,
                                      IntegratedServer target, UIFilmPanel panel, FirstPersonFilmController playing)
    {
        this.plan = plan;
        this.edit = edit;
        this.preview = preview;
        this.source = mc.getServer();
        this.target = target;
        this.panel = panel;
        this.playing = playing;
        this.sourceScreen = mc.currentScreen;
        this.original = connection(mc);
        this.film = preview ? null : panel == null ? playing.film : panel.getData();
        this.id = film == null ? null : film.getId();
        this.fullscreen = !edit && UIScreen.getCurrentMenu() instanceof UIDashboard menu && !menu.main.isVisible();
        this.deadline = began + plan.out() + plan.hold() + worlds.selections.value(
            CrossFilmExport.switching() ? WorldOption.EXPORT_WAIT : WorldOption.TIMEOUT) * 1000L;
    }

    static void install(WorldSwitcher owner)
    {
        worlds = owner;
        CrossFilmExport.install();
        ClientTickEvents.END_CLIENT_TICK.register(FilmTransitionCoordinator::tick);
        FilmEditEvents.CHANGED.register((film, values, cause) ->
        {
            if (values.stream().allMatch(value -> value == film.timeSpentActive)) return;
            if (gate.belongsTo(film)) gate.clear();
            if (active != null && active.film == film && active.step == Step.OUT) active.interrupted = true;
        });
        FilmEvents.TICK_AFTER.register((controller, tick) ->
        {
            if (controller instanceof FirstPersonFilmController actor && gate.owns(actor))
            {
                if (!actor.paused && gate.advance(actor, actor.film, tick, true))
                    checkCue(null, actor, actor.film, tick);
            }
        });
        FilmEvents.SHUTDOWN.register(controller ->
        {
            gate.stop(controller);
            FilmPlayback.shutdown(controller);
        });
        FilmEvents.RENDER_AFTER.register((controller, context) ->
        {
            var run = active;
            if (run == null || run.step != Step.FRAME || BBSRendering.isIrisShadowPass()) return;
            if (!run.playback.matches(controller) || context.world() != MinecraftClient.getInstance().world) return;
            ChunkPos pos = new ChunkPos(context.camera().getBlockPos());
            run.frames.film(context.world(), context.world().getChunkManager().getWorldChunk(pos.x, pos.z, false) != null);
        });
        WorldRenderEvents.END.register(context ->
        {
            var run = active;
            if (run != null && run.step == Step.FRAME && !BBSRendering.isIrisShadowPass())
                run.frames.worldEnd(context.world());
        });
    }

    private static ClientConnection connection(MinecraftClient mc)
    {
        return mc.getNetworkHandler() == null ? null : mc.getNetworkHandler().getConnection();
    }

    static boolean active() { return active != null || CrossFilmExport.active(); }

    static boolean visible(UIFilmPanel panel)
    {
        return UIScreen.getCurrentMenu() instanceof UIDashboard menu && menu.getPanels().panel == panel
            && panel.getContext() != null;
    }

    static boolean recording(UIFilmPanel panel)
    {
        if (PlacementStage.isActive() || ExportGuard.suppressesEditingOverlays()
            || FilmClientMixin.movablecamera$exportSession().isExporting()
            || BBSModClient.getFilms().getRecorder() != null) return true;
        if (panel == null) return false;
        return panel.recorder.isExporting() || panel.recorder.isRecording() || panel.getController().isRecording()
            || panel.getController().isControlling() || ((QueueStatus) panel).movablecamera$exporting()
            || panel.getContext() != null && !panel.getContext().menu.overlay.getChildren(UIAudioRecorder.class).isEmpty();
    }

    static UIFilmPanel currentPanel()
    {
        return UIScreen.getCurrentMenu() instanceof UIDashboard menu && menu.getPanels().panel instanceof UIFilmPanel p ? p : null;
    }

    private static boolean enabled(WorldOption option)
    {
        return worlds != null && worlds.selections.transitions() && worlds.selections.enabled(option);
    }

    public static void playButton(UIFilmPanel panel)
    {
        gate.clear();
        if (active != null && active.step == Step.OUT && active.panel == panel) active.interrupted = true;
        if (active != null || !enabled(WorldOption.EDITOR) || !visible(panel) || !panel.isRunning()
            || panel.getData() == null || recording(panel)) return;
        consecutive = 0;
        gate.arm(panel.getRunner(), panel.getData(), panel.getCursor());
        checkCue(panel, null, panel.getData(), panel.getCursor());
    }

    public static void timeline()
    {
        UIFilmPanel panel = currentPanel();
        if (panel != null) seek(panel.getRunner());
    }

    public static void stopClock(Object runner) { gate.stop(runner); }

    public static void seek(Object runner)
    {
        stopClock(runner);
        var r = active;
        if (r != null && r.step == Step.OUT && r.panel != null && runner == r.panel.getRunner()) r.interrupted = true;
    }

    public static void editorTick(UIFilmPanel panel)
    {
        if (gate.owns(panel.getRunner()) && gate.advance(panel.getRunner(), panel.getData(), panel.getCursor(), panel.isRunning()))
            checkCue(panel, null, panel.getData(), panel.getCursor());
        holdEditorEnd(panel);
    }

    private static void holdEditorEnd(UIFilmPanel panel)
    {
        var r = active;
        if (r == null || r.step != Step.OUT || r.panel != panel || r.interrupted || !panel.isRunning()
            || panel.getData() != r.film || recording(panel)) return;
        var loop = BBSSettings.editorLoop.get() ? panel.getLoopingRange() : null;
        if (PlaybackGate.wouldRewind(panel.getCursor(), r.film.camera.calculateDuration(),
            loop == null ? -1 : loop.x, loop == null ? -1 : loop.y))
        {
            // A normal pause also synchronizes UIFilmPanel.lastRunning and the server.
            // Never ignore setCursor: even a one-tick manual seek must still cancel.
            panel.togglePlayback();
        }
    }

    public static boolean control(boolean pause)
    {
        return worlds != null && !recording(currentPanel()) && FilmPlayback.control(pause);
    }

    public static void playKey() { key = true; }

    public static void requestPlay(String id, boolean camera)
    {
        boolean explicit = camera || key;
        key = false;
        requested = null;
        if (!explicit || !enabled(WorldOption.PLAYBACK) || active != null) return;
        var mc = MinecraftClient.getInstance();
        if (!WorldSwitcher.available(mc) || recording(currentPanel()) || mc.currentScreen != null
            || BBSModClient.getFilms().getControllers().stream().anyMatch(c -> c instanceof FirstPersonFilmController)) return;
        requested = new PlayRequest(mc.getServer(), connection(mc), id, camera, now() + 10000);
    }

    public static void started(Film film, boolean camera)
    {
        var request = requested;
        requested = null;
        if (request == null || active != null || !enabled(WorldOption.PLAYBACK)) return;
        var mc = MinecraftClient.getInstance();
        if (request.until() < now() || mc.getServer() != request.server() || connection(mc) != request.connection()
            || request.camera() != camera || !request.id().equals(film.getId()) || recording(currentPanel())) return;
        for (var controller : BBSModClient.getFilms().getControllers())
            if (controller instanceof FirstPersonFilmController actor && actor.film == film)
            {
                consecutive = 0;
                gate.arm(actor, film, actor.tick);
                checkCue(null, actor, film, actor.tick);
                return;
            }
    }

    static void continueAt(Object controller, Film film, int tick)
    {
        // Do not fire a return cue exactly at the automatic landing point.
        if (enabled(controller instanceof FirstPersonFilmController ? WorldOption.PLAYBACK : WorldOption.EDITOR))
            gate.arm(controller, film, tick);
    }

    private static void checkCue(UIFilmPanel panel, FirstPersonFilmController actor, Film film, int tick)
    {
        if (active != null && active.step != Step.IN) return;
        if (!enabled(panel == null ? WorldOption.PLAYBACK : WorldOption.EDITOR)
            || (panel != null && !visible(panel)) || recording(panel))
        {
            gate.clear();
            return;
        }
        WorldSwitchClip match = null;
        for (var item : film.camera.get())
        {
            if (!(item instanceof WorldSwitchClip cue) || !cue.enabled.get() || cue.tick.get() != tick) continue;
            if (match != null) { gate.clear(); notifyFailure(text("conflict_cue")); return; }
            match = cue;
        }
        if (match == null) return;
        if (panel != null && (panel.editArea.isUserEditing() || panel.isFlying()
            || mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay.has(panel.getContext())))
        {
            gate.clear();
            return;
        }
        if (active != null) active.finish();
        begin(panel, actor, match, false);
    }

    static void jump(UIFilmPanel panel, WorldSwitchClip clip)
    {
        if (enabled(WorldOption.JUMP) && visible(panel) && panel.getData() != null
            && panel.getData().camera.get().contains(clip)) begin(panel, null, clip, true);
    }

    static void preview(WorldSwitchClip cue)
    {
        if (active() || worlds == null || recording(currentPanel())) return;
        var mc = MinecraftClient.getInstance();
        if (WorldSwitcher.available(mc)) active = new FilmTransitionCoordinator(mc, TransitionPlan.from(cue, false),
            false, true, null, null, null);
    }

    private static void begin(UIFilmPanel panel, FirstPersonFilmController actor, WorldSwitchClip cue, boolean edit)
    {
        if (!active()) begin(panel, actor, TransitionPlan.from(cue, edit), edit, null);
    }

    static void export(UIFilmPanel panel, TransitionPlan target, CrossFilmExport owner) throws IOException
    {
        // The encoded transition is on the movie clock. Only a zero-duration cover
        // and a paused arrival are needed on the physical switch.
        var jump = new TransitionPlan(target.world(), target.film(), target.start(), false,
            WorldSwitchClip.BLACK, 0, 0, 0, false);
        if (!CrossFilmExport.switching() || active != null || !enabled(WorldOption.EXPORT))
            throw new WorldProtection.Blocked("busy");
        begin(panel, null, jump, false, owner);
        if (active == null || active.export != owner) throw new WorldProtection.Blocked("not_ready");
    }

    private static void begin(UIFilmPanel panel, FirstPersonFilmController actor, TransitionPlan plan,
                              boolean edit, CrossFilmExport export)
    {
        if (active != null) return;
        gate.clear();
        requested = null;
        var mc = MinecraftClient.getInstance();
        String issue = null;
        var job = worlds.jobs.get(plan.world());
        if (!WorldSwitcher.available(mc) || !WorldSlot.ownsFilms(mc.getServer()) || !ClientNetwork.isIsBBSModOnServer())
            issue = "local";
        else if (recording(panel) || !worlds.canSwitch() || mc.getOverlay() != null || !mc.isWindowFocused()
            || !mc.player.isAlive() || mc.player.isSleeping() || (actor != null && mc.currentScreen != null)
            || foreignController(actor)) issue = "busy";
        else if (job == null || job.state != WorldJob.State.READY || !WorldSlot.alive(job.server)
            || job.server == mc.getServer() || !plan.world().equals(WorldProtection.id(job.server))) issue = "not_ready";
        else if (!FilmCatalog.valid(plan.film())) issue = "missing_film";
        else if (export == null && !edit && now() - lastArrival < 2500 && consecutive >= 4) issue = "loop_guard";
        if (issue != null)
        {
            if (export != null) return;
            if (panel != null && panel.isRunning() && !recording(panel)) panel.togglePlayback();
            notifyFailure(text(issue));
            return;
        }
        var run = new FilmTransitionCoordinator(mc, plan, edit, false, job.server, panel, actor);
        run.export = export;
        Path saves = mc.getLevelStorage().getSavesDirectory();
        String from = WorldProtection.id(run.source);
        run.files = WorldSwitcher.task(Util.getIoWorkerExecutor(), () ->
        {
            Path dest = FilmCatalog.root(saves, plan.world());
            var data = FilmCatalog.read(dest, plan.film());
            if (!FilmCatalog.contains(data, plan.start())) throw new WorldProtection.Blocked("range");
            Path origin = FilmCatalog.root(saves, from);
            if (panel != null) FilmCatalog.editable(origin, run.id);
            else FilmCatalog.file(origin, run.id);
            return new Paths(origin, dest);
        });
        active = run;
        if (panel != null) holdEditorEnd(panel);
    }

    private static boolean foreignController(FirstPersonFilmController owner)
    {
        return BBSModClient.getFilms().getControllers().stream().anyMatch(c -> !(c instanceof FrozenFilmController) && c != owner);
    }

    private static void tick(MinecraftClient mc)
    {
        if (requested != null && (requested.until() < now() || connection(mc) != requested.connection())) requested = null;
        var run = active;
        if (run == null) return;
        try { run.advance(mc); }
        catch (Exception failure)
        {
            Throwable error = failure instanceof CompletionException ? failure.getCause() : failure;
            String reason = error instanceof WorldProtection.Blocked b ? b.getMessage()
                : run.step == Step.OUT ? "missing_film" : run.step == Step.VERIFY ? "film" : "failed";
            WorldSwitcher.LOG.warn("Stopped film handoff during {}", run.step, error);
            run.abort(mc, text(reason));
        }
    }

    private void advance(MinecraftClient mc) throws IOException
    {
        long time = now();
        if (preview)
        {
            if (sourceScreen != mc.currentScreen || source != mc.getServer() || recording(currentPanel())) { finish(); return; }
            if (step == Step.OUT && coveredAt >= 0 && time >= coveredAt + Math.max(200, plan.hold())) reveal(time);
            return;
        }
        if (export != null && export.encoderFailed()) throw new WorldProtection.Blocked("export_failed");
        if (interrupted || !enabled(export != null ? WorldOption.EXPORT : edit ? WorldOption.JUMP : playing == null ? WorldOption.EDITOR : WorldOption.PLAYBACK))
            throw new WorldProtection.Blocked("cancelled");
        if (recording(currentPanel())) throw new WorldProtection.Blocked("busy");
        if (step != Step.IN && time > deadline) throw new WorldProtection.Blocked("timeout");

        switch (step)
        {
            case OUT ->
            {
                if (!sourceValid(mc) || sourceScreen != mc.currentScreen || foreignController(playing)
                    || panel != null && (!visible(panel) || panel.getData() != film)
                    || !worlds.canSwitch() || !ready()) throw new WorldProtection.Blocked("cancelled");
                if (files.isDone()) paths = files.join();
                if (coveredAt < 0 || paths == null) return;
                closeSource(mc);
            }
            case VERIFY ->
            {
                if (!sourceValid(mc) || mc.currentScreen != bridge || !ready()) throw new WorldProtection.Blocked("cancelled");
                if (!work.isDone()) return;
                work.join();
                step = Step.SWITCH;
                worlds.swap(mc, plan.world());
                if (worlds.phase == WorldSwitcher.Phase.IDLE) throw new WorldProtection.Blocked("failed");
            }
            case SWITCH ->
            {
                if (mc.currentScreen != bridge || !sourceValid(mc)) throw new WorldProtection.Blocked("cancelled");
            }
            case CONNECT -> { /* WorldSwitcher alone owns the disconnect, recovery and login. */ }
            case LIBRARY, SYNC, FRAME, IN ->
            {
                if (mc.getServer() != target || !WorldSwitcher.available(mc) || !WorldSlot.ownsFilms(target)
                    || destination == null || connection(mc) != destination || !destination.isOpen()
                    || !plan.world().equals(WorldProtection.id(target))) throw new WorldProtection.Blocked("library");
                if (step == Step.LIBRARY)
                {
                    if (mc.currentScreen != null && !(mc.currentScreen instanceof ArrivalScreen))
                        throw new WorldProtection.Blocked("cancelled");
                    if (mc.currentScreen != null || mc.getOverlay() != null || !WorldSlot.of(target).arrivalReady()
                        || !ClientNetwork.isIsBBSModOnServer()) return;
                    playback = new FilmPlayback(target, plan, paths.destination(), playing != null);
                    work = playback.open(mc, worlds, fullscreen);
                    step = Step.SYNC;
                }
                else if (!playback.valid()) throw new WorldProtection.Blocked("cancelled");
                else if (step == Step.SYNC && work.isDone())
                {
                    work.join();
                    step = Step.FRAME;
                }
                else if (step == Step.FRAME && frames.ready() && time >= coveredAt + plan.hold())
                {
                    FilmPlayback.checkLibrary(mc, target, paths.destination());
                    playback.release();
                    if (export != null)
                    {
                        finish();
                        export.arrived(currentPanel());
                        return;
                    }
                    consecutive = time - lastArrival < 2500 ? consecutive + 1 : 1;
                    lastArrival = time;
                    reveal(time);
                }
            }
        }
    }

    private boolean ready()
    {
        var job = worlds.jobs.get(plan.world());
        return job != null && job.server == target && job.state == WorldJob.State.READY && WorldSlot.alive(target);
    }

    private boolean sourceValid(MinecraftClient mc)
    {
        return mc.getServer() == source && connection(mc) == original && original != null && original.isOpen()
            && WorldSwitcher.available(mc) && WorldSlot.ownsFilms(source) && mc.player.isAlive()
            && !mc.player.isSleeping() && mc.isWindowFocused() && mc.getOverlay() == null;
    }

    private void closeSource(MinecraftClient mc) throws IOException
    {
        FilmPlayback.checkLibrary(mc, source, paths.source());
        FilmCatalog.file(paths.destination(), plan.film());
        if (panel != null) FilmCatalog.editable(paths.source(), id);
        else FilmCatalog.file(paths.source(), id);
        bridge = new FilmBridgeScreen();
        step = Step.VERIFY;
        FilmWriteReceipt receipt = new FilmWriteReceipt(WorldSlot.of(source), id);
        try (receipt)
        {
            if (panel != null)
            {
                if (panel.isRunning()) panel.togglePlayback();
                // UIScreen.removed -> dashboard.close -> disappear STOP and onClose save.
                mc.setScreen(bridge);
            }
            else
            {
                // World playback was loaded from disk. Never overwrite the user's file
                // with a potentially older, server-sent copy of the film.
                BBSModClient.getFilms().unfreeze(id);
                if (BBSModClient.getFilms().getControllers().contains(playing)) Films.stopFilm(id);
                ClientNetwork.sendActionState(id, ActionState.STOP, playing.tick);
                mc.setScreen(bridge);
            }
        }
        if (mc.currentScreen != bridge) throw new WorldProtection.Blocked("cancelled");
        work = WorldSwitcher.task(Util.getIoWorkerExecutor(), () ->
        {
            if (panel != null) receipt.verify(paths.source());
            else
            {
                FilmWriteReceipt.flush(paths.source(), id);
                FilmCatalog.read(paths.source(), id);
            }
            if (!FilmCatalog.contains(FilmCatalog.read(paths.destination(), plan.film()), plan.start()))
                throw new WorldProtection.Blocked("range");
            return null;
        });
    }

    static boolean permits(FilmBridgeScreen screen)
    {
        return active != null && active.step == Step.SWITCH && active.bridge == screen;
    }

    static boolean canLeave(MinecraftClient mc, IntegratedServer target)
    {
        var r = active;
        if (r == null || r.export != null && r.export.encoderFailed() || r.target != target || !r.sourceValid(mc) || !r.ready() || r.deadline < now()
            || recording(currentPanel()) || !r.work.isDone() || r.work.isCompletedExceptionally()) return false;
        try
        {
            FilmPlayback.checkLibrary(mc, r.source, r.paths.source());
            FilmCatalog.file(r.paths.destination(), r.plan.film());
            return true;
        }
        catch (IOException ex) { return false; }
    }

    static void committed(Screen screen)
    {
        if (screen instanceof FilmBridgeScreen bridge && permits(bridge)) active.step = Step.CONNECT;
    }

    static void arrived(Screen screen, IntegratedServer target, ClientConnection connection)
    {
        var r = active;
        if (r == null || r.step != Step.CONNECT || r.bridge != screen || r.target != target) return;
        r.destination = connection;
        r.step = Step.LIBRARY;
    }

    static void failed(Screen screen, Text reason)
    {
        if (!(screen instanceof FilmBridgeScreen)) return;
        var mc = MinecraftClient.getInstance();
        if (active != null && active.bridge == screen) active.abort(mc, reason);
        else if (mc.currentScreen == screen)
        {
            if (((FilmBridgeScreen) screen).resumeEditor && WorldSwitcher.available(mc))
                UIScreen.open(BBSModClient.getDashboard());
            else mc.setScreen(null);
        }
    }

    private void reveal(long time)
    {
        revealAt = time;
        step = Step.IN;
    }

    public static void finalFrame(MinecraftClient mc)
    {
        CrossFilmExport.finalFrame(mc);
        var r = active;
        if (r == null) return;
        try
        {
            long time = now();
            boolean reveal = r.step == Step.IN;
            if (reveal && time >= r.revealAt + r.plan.in()) { r.finish(); return; }
            if (!reveal && time > r.deadline) { r.abort(mc, text("timeout")); return; }
            if (recording(currentPanel())) { r.abort(mc, text("busy")); return; }
            float alpha = r.plan.alpha(time - (reveal ? r.revealAt : r.began), reveal);
            int effect = r.plan.effect();
            int duration = r.step == Step.OUT && r.playing != null ? r.film.camera.calculateDuration() : 0;
            boolean atEnd = duration > 0 && r.playing.tick >= duration - 1;
            // At low FPS several simulation ticks can pass before a single draw.
            // Never capture a player view after BBS has already removed the camera.
            if (atEnd && r.playing.tick >= duration && !r.cover.captured())
            {
                alpha = 1;
                if (effect == WorldSwitchClip.FREEZE) r.cover.fallback();
            }
            r.cover.draw(mc, effect, alpha, atEnd);
            if (!reveal && alpha >= 1 && r.coveredAt < 0) r.coveredAt = time;
            if (r.step == Step.FRAME)
                r.frames.composite(mc.world, mc.getOverlay() == null && connection(mc) == r.destination && r.playback.valid());
        }
        catch (RuntimeException ex)
        {
            WorldSwitcher.LOG.warn("Failed to draw film transition", ex);
            r.abort(mc, text("failed"));
        }
    }

    public static boolean escape()
    {
        requested = null;
        if (active == null) return CrossFilmExport.escape();
        active.abort(MinecraftClient.getInstance(), text("cancelled"));
        return true;
    }

    static void clear()
    {
        requested = null;
        key = false;
        gate.clear();
        consecutive = 0;
        if (active != null) active.abort(MinecraftClient.getInstance(), null);
        CrossFilmExport.clear();
        FilmPlayback.disconnect();
    }

    private void abort(MinecraftClient mc, Text reason)
    {
        if (active != this) return;
        gate.clear();
        requested = null;
        finish();
        if (export != null) export.interrupted();
        try
        {
            if (playback != null) playback.cancel(mc);
            if (reason != null && !preview && panel != null && mc.getServer() == source && connection(mc) == original)
            {
                if (bridge != null && mc.currentScreen == bridge && worlds.phase == WorldSwitcher.Phase.SAVING)
                {
                    // Never send a new editor RESTART into the server halfway through its checkpoint.
                    bridge.resumeEditor = true;
                    return;
                }
                if (bridge != null && mc.currentScreen == bridge && worlds.phase == WorldSwitcher.Phase.IDLE)
                    UIScreen.open(BBSModClient.getDashboard());
                if (visible(panel) && panel.getData() == film && panel.isRunning() && !recording(panel))
                    panel.togglePlayback();
            }
            if (bridge != null && mc.currentScreen == bridge) mc.setScreen(null);
            if (reason != null && !preview) notifyFailure(reason);
        }
        catch (RuntimeException ex) { WorldSwitcher.LOG.warn("Film cleanup failed", ex); }
    }

    private void finish()
    {
        if (active != this) return;
        active = null;
        if (worlds.selections.enabled(WorldOption.LOGGING) && !preview)
            WorldSwitcher.LOG.info("Film transition {} -> {}/{} at {} ended in {} ms ({})",
                id, plan.world(), plan.film(), plan.start(), now() - began, step);
        cover.close();
    }

    static void notifyFailure(Text message)
    {
        if (!worlds.selections.enabled(WorldOption.NOTICES)) return;
        var mc = MinecraftClient.getInstance();
        var panel = currentPanel();
        if (panel != null && panel.getContext() != null)
            panel.getContext().notifyError(mchorse.bbs_mod.l10n.keys.IKey.constant(message.getString()));
        else if (mc.player != null) mc.player.sendMessage(message, true);
    }
}
