package com.movablecamera.client.world;

import com.mojang.blaze3d.platform.GlStateManager;
import com.movablecamera.client.world.mixin.FilmClientMixin;
import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.BBSSettings;
import mchorse.bbs_mod.actions.ActionState;
import mchorse.bbs_mod.actions.PlayerType;
import mchorse.bbs_mod.api.client.events.FilmEvents;
import mchorse.bbs_mod.audio.*;
import mchorse.bbs_mod.audio.wav.WaveReader;
import mchorse.bbs_mod.camera.clips.misc.AudioClip;
import mchorse.bbs_mod.client.BBSRendering;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.FrozenFilmController;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.utils.FFMpegUtils;
import mchorse.bbs_mod.utils.StringUtils;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.network.ClientConnection;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.Util;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.ChunkSectionPos;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static com.movablecamera.client.world.WorldSwitchScreen.text;

/** One native film-panel export across successive dashboards. Only an armed, validated
 * BBS export texture can supply pixels. Login screens and preview covers have no path to the pipe. */
public final class CrossFilmExport
{
    private enum Phase { WARM, RECORD, SWITCH, FINISH }
    private static CrossFilmExport current;
    private static volatile ExportClock live;
    private final WorldSwitcher worlds;
    private final MovieWriter writer;
    private final int width, height, fps, radius;
    private final boolean audio, sounds;
    private final long timeout;
    private final ExportShot.Route route;
    private final ByteBuffer readback;
    private final ExportFrames proof;
    private final MinecraftSoundCapture capture = new MinecraftSoundCapture();
    private Phase phase = Phase.WARM;
    private UIFilmPanel panel;
    private Film film;
    private IntegratedServer server;
    private ClientWorld scene;
    private ClientConnection connection;
    private ExportShot shot;
    private ExportClock clock;
    private CompletableFuture<Void> sync;
    private ChunkPos camera;
    private boolean paused, attached, refreshTerrain;
    private String waiting;
    private int missingX, missingZ;
    private RuntimeException renderFailure;
    private int pov;
    private long deadline, earliest, progress;
    private UIElement status;
    private static long now() { return Util.getMeasuringTimeMs(); }

    static void install()
    {
        ClientChunkEvents.CHUNK_LOAD.register((world, chunk) -> changed(world));
        ClientChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> changed(world));
        WorldRenderEvents.START.register(ctx ->
        {
            var run = current;
            if (run == null || !run.attached || ctx.world() != run.scene || BBSRendering.isIrisShadowPass()) return;
            try
            {
                boolean quiet = run.phase == Phase.WARM || MovieRendering.quiet(run.scene, ctx.worldRenderer());
                run.proof.begin(ctx.world(), quiet);
            }
            catch (RuntimeException error) { run.renderFailure = error; }
        });
        FilmEvents.RENDER_AFTER.register((controller, ctx) ->
        {
            var run = current;
            if (run == null || !run.attached || BBSRendering.isIrisShadowPass() || ctx.world() != run.scene
                || controller != run.panel.getController().editorController || controller.film != run.film
                || BBSModClient.getCameraController().getCurrent() != run.panel.getRunner()) return;
            run.camera = new ChunkPos(ctx.camera().getBlockPos());
            run.proof.film(ctx.world());
        });
        WorldRenderEvents.END.register(ctx ->
        {
            var run = current;
            if (run != null && run.attached && !BBSRendering.isIrisShadowPass()) run.proof.end(ctx.world());
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc ->
        {
            var run = current;
            if (run != null && run.phase != Phase.SWITCH) run.watch(mc);
        });
    }

    private static void changed(ClientWorld world)
    {
        var run = current;
        if (run == null || !run.attached || run.scene != world) return;
        run.refreshTerrain = true;
        run.proof.reset();
    }

    public static ExportClock clock() { return live; }

    public static void serverTickEnded(IntegratedServer server)
    {
        var clock = live;
        if (clock != null && WorldSlot.ownsFilms(server)) clock.serverTickEnded();
    }

    boolean encoderFailed() { return writer.result.isCompletedExceptionally(); }
    public static boolean holdsEditor() { return current != null && current.attached; }
    public static boolean owns(UIFilmPanel panel) { return holdsEditor() && current.panel == panel; }
    static boolean active() { return current != null; }
    static boolean switching() { return active() && current.phase == Phase.SWITCH; }
    public static void blit()
    {
        if (holdsEditor() && BBSRendering.isCustomSize()) current.proof.blit();
    }

    /** Return false for all ordinary exports, including the independent tab queue. */
    public static boolean begin(UIFilmPanel panel, int duration, int width, int height)
    {
        if (active()) return true;
        var worlds = WorldSwitcher.current();
        if (worlds == null || !worlds.selections.export() || panel.getData() == null || duration <= 0
            || ((FilmTransitionCoordinator.QueueStatus) panel).movablecamera$exporting()) return false;
        int start = 0, end = duration;
        int a = panel.cameraEditor.clips.loopMin, b = panel.cameraEditor.clips.loopMax;
        if (BBSSettings.editorLoop.get() && a != b)
        {
            start = Math.max(0, Math.min(a, b));
            end = Math.min(duration, Math.max(a, b));
        }
        try
        {
            if (ExportShot.next(panel.getData(), start, end, false) == null) return false;
            var mc = MinecraftClient.getInstance();
            if (!WorldSwitcher.available(mc) || !FilmTransitionCoordinator.visible(panel)
                || FilmTransitionCoordinator.recording(panel) || FilmTransitionCoordinator.active()
                || panel.isRunning() || panel.isFlying() || !panel.getContext().menu.main.isEnabled()
                || !worlds.canSwitch() || worlds.pendingCount() > 0
                || BBSModClient.getFilms().getControllers().stream().anyMatch(c -> !(c instanceof FrozenFilmController)))
                throw new WorldProtection.Blocked("export_busy");
            current = new CrossFilmExport(worlds, panel.getData(), width, height);
            current.prepare(panel, start, end, null);
        }
        catch (Exception ex)
        {
            if (current != null) current.fail(ex);
            else { panel.restorePreviewSize(); report(ex); }
        }
        return true;
    }

    private CrossFilmExport(WorldSwitcher worlds, Film origin, int width, int height) throws IOException
    {
        this.worlds = worlds;
        this.width = width;
        this.height = height;
        fps = BBSRendering.getVideoFrameRate();
        radius = worlds.selections.value(WorldOption.EXPORT_RADIUS);
        timeout = worlds.selections.value(WorldOption.EXPORT_WAIT) * 1000L;
        proof = new ExportFrames(worlds.selections.value(WorldOption.EXPORT_STABLE),
            worlds.selections.value(WorldOption.EXPORT_SETTLE));
        audio = BBSSettings.videoExportAudio.get();
        sounds = BBSSettings.videoExportMinecraftSounds.get();
        int size = Math.multiplyExact(3, Math.multiplyExact(width, height));
        if (width < 2 || height < 2 || fps <= 0 || WorldSelections.headroom() < 5L * size + (160L << 20))
            throw new WorldProtection.Blocked("memory");
        readback = ByteBuffer.allocateDirect(size);
        String name = StringUtils.resolveExportFilename(BBSSettings.videoExportFilenameFormat.get(),
            origin.getId(), width, height, fps, origin.camera.calculateDuration());
        var format = new MovieWriter.Format(FFMpegUtils.getFFMPEG(), BBSSettings.videoArguments.get(),
            BBSSettings.videoArgumentsMux.get(), width, height, fps, BBSRendering.getMotionBlur());
        route = new ExportShot.Route(format.blur());
        writer = new MovieWriter(BBSRendering.getVideoFolder().toPath(), name, format);
    }

    private void prepare(UIFilmPanel panel, int start, int end, TransitionPlan incoming) throws IOException
    {
        var mc = MinecraftClient.getInstance();
        this.panel = panel;
        film = panel.getData();
        server = mc.getServer();
        scene = mc.world;
        connection = mc.getNetworkHandler().getConnection();
        String world = WorldProtection.id(server);
        var saves = mc.getLevelStorage().getSavesDirectory();
        Path root = FilmCatalog.root(saves, world);
        FilmPlayback.checkLibrary(mc, server, root);
        shot = route.plan(world, film, start, end, fps, incoming);
        TransitionPlan next = shot.outgoing();
        if (next != null)
        {
            var job = worlds.jobs.get(next.world());
            if (job == null || !WorldSlot.alive(job.server) || job.state != WorldJob.State.READY
                && job.state != WorldJob.State.TERRAIN) throw new WorldProtection.Blocked("not_ready");
            if (!FilmCatalog.valid(next.film())) throw new WorldProtection.Blocked("missing_film");
        }
        if (worlds.selections.enabled(WorldOption.LOGGING))
            WorldSwitcher.LOG.info("Movie shot {}: {}/{} [{}..{}), {} frames, next {}",
                route.number(), world, film.getId(), start, shot.end(), shot.total(), next);
        phase = Phase.WARM;
        camera = null;
        clock = null;
        proof.reset();
        refreshTerrain = true;
        waiting = "export_sync";
        earliest = now() + Math.max(0L, (long) (BBSSettings.videoDelay.get() * 1000));
        deadline = earliest + timeout;
        paused = panel.getController().isPaused();
        pov = panel.getController().getPovMode();
        FilmTransitionCoordinator.stopClock(panel.getRunner());
        // BBS can keep a newly created film entirely in memory. Save it before
        // the first RESTART so client and server use the same action timeline.
        var receipt = incoming == null ? EditorCheckpoint.save(panel, server, root) : null;
        var preflight = WorldSwitcher.task(Util.getIoWorkerExecutor(), () ->
        {
            if (receipt != null) receipt.verify(root);
            if (next != null)
            {
                try
                {
                    var data = FilmCatalog.read(FilmCatalog.root(saves, next.world()), next.film());
                    if (!FilmCatalog.contains(data, next.start())) throw new WorldProtection.Blocked("range");
                }
                catch (WorldProtection.Blocked blocked) { throw blocked; }
                catch (IOException invalid) { throw new WorldProtection.Blocked("missing_film"); }
            }
            return null;
        });
        attached = true;
        MovieRendering.enable();
        panel.getContext().menu.main.setEnabled(false);
        status = new UIElement()
        {
            @Override public void render(UIContext ctx)
            {
                int frame = clock == null ? 0 : clock.getCounter();
                String label = text("export_progress", route.number(), waitMessage(), frame, shot.frames()).getString();
                ctx.batcher.box(5, 5, 20 + ctx.batcher.getFont().getWidth(label), 25, 0xd5182430);
                ctx.batcher.textShadow(label, 11, 11, -1);
            }
        }.noCulling();
        panel.getContext().menu.overlay.add(status);
        setPov(0);
        panel.getController().setPaused(true);
        UIFilmPanel.applyExportSizeToBBS();
        if (incoming == null)
        {
            panel.getRunner().setCursor(start);
            // BBS RESTART can reuse an existing editor action player. Reload
            // the just-saved timeline when the native reset option is enabled.
            if (panel.recorder.resetReplays) panel.notifyServer(ActionState.STOP);
            panel.notifyServer(ActionState.RESTART);
            if (panel.recorder.resetReplays) panel.getController().createEntities();
        }
        if (panel.getCursor() != start || panel.isRunning()) throw new WorldProtection.Blocked("library");
        var target = server;
        String filmId = film.getId();
        sync = CompletableFuture.allOf(preflight, worlds.afterFilmPackets(target)).thenCompose(v -> WorldSwitcher.task(target, () ->
        {
            if (!WorldSlot.ownsFilms(target)) throw new WorldProtection.Blocked("library");
            var action = BBSMod.getActions().getPlayer(filmId);
            if (action == null || action.type != PlayerType.FILM_EDITOR || action.playing || action.tick != start
                || target.getCurrentPlayerCount() != 1 || !action.isPlayedBy(target.getPlayerManager().getPlayerList().get(0)))
                throw new WorldProtection.Blocked("library");
            return null;
        }));
    }

    private void setPov(int mode)
    {
        int preference = BBSSettings.editorCameraMode.get();
        try { panel.getController().setPov(mode); }
        finally { BBSSettings.editorCameraMode.set(preference); }
    }

    void arrived(UIFilmPanel destination)
    {
        if (current != this || phase != Phase.SWITCH) return;
        try
        {
            var target = shot.outgoing();
            if (destination == null || destination.getData() == null || !target.film().equals(destination.getData().getId()))
                throw new WorldProtection.Blocked("library");
            prepare(destination, target.start(), destination.getData().camera.calculateDuration(), target);
        }
        catch (Exception ex) { fail(ex); }
    }

    private net.minecraft.text.Text waitMessage()
    {
        if (waiting == null) return text("export_writing");
        if ("export_column".equals(waiting)) return text(waiting, missingX, missingZ);
        return text(waiting);
    }

    private void watch(MinecraftClient mc)
    {
        try { check(mc); }
        catch (Exception ex) { fail(ex); }
    }

    private void check(MinecraftClient mc) throws IOException
    {
        if (renderFailure != null) throw renderFailure;
        if (writer.result.isDone()) { writer.result.join(); return; }
        if (progress != writer.progress()) { progress = writer.progress(); deadline = now() + timeout; }
        if (now() > deadline)
        {
            WorldSwitcher.LOG.warn("Movie timeout on shot {} at frame {}: {}", route.number(),
                clock == null ? 0 : clock.getCounter(), waitMessage().getString());
            throw new WorldProtection.Blocked("export_timeout");
        }
        if (phase == Phase.FINISH) return;
        if (!worlds.selections.export() || !WorldSwitcher.available(mc) || mc.getServer() != server || mc.world != scene
            || !WorldSlot.ownsFilms(server) || !connection.isOpen() || mc.getNetworkHandler() == null
            || mc.getNetworkHandler().getConnection() != connection || !FilmTransitionCoordinator.visible(panel)
            || panel.getData() != film || !mc.player.isAlive() || panel.isFlying()
            || panel.getController().isRecording() || panel.getController().isControlling()
            || BBSModClient.getFilms().getRecorder() != null || FilmClientMixin.movablecamera$exportSession().isExporting()
            || BBSRendering.getVideoFrameRate() != fps || BBSRendering.getVideoWidth() != width || BBSRendering.getVideoHeight() != height)
            throw new WorldProtection.Blocked("cancelled");
        if (shot.outgoing() != null)
        {
            var job = worlds.jobs.get(shot.outgoing().world());
            if (job == null || !WorldSlot.alive(job.server) || job.state != WorldJob.State.READY
                && (phase != Phase.WARM || job.state != WorldJob.State.TERRAIN))
                throw new WorldProtection.Blocked("not_ready");
        }
    }

    private boolean terrain(MinecraftClient mc, boolean warm)
    {
        waiting = "export_loading";
        if (shot.outgoing() != null && warm
            && worlds.jobs.get(shot.outgoing().world()).state != WorldJob.State.READY) return false;
        if (camera == null || !WorldSlot.of(server).exportStreamReady()) return false;
        var pos = mc.gameRenderer.getCamera().getBlockPos();
        if (!camera.equals(new ChunkPos(pos))) return false;
        if (!columnReady(camera.x, camera.z)) return false;

        // Let vanilla keep ticking until the whole landing view has actually
        // arrived. A small custom radius never weakens the first-frame barrier.
        int view = ExportFrames.radius(0, mc.options.getClampedViewDistance());
        var player = mc.player.getChunkPos();
        if ((radius == 0 || warm || proof.settling()) && !areaReady(player, view, true))
            return false;
        if (radius != 0 && !areaReady(camera, ExportFrames.radius(radius, view), false)) return false;
        if (radius == 0 && !camera.equals(player))
            for (int x = -1; x <= 1; x++)
                for (int z = -1; z <= 1; z++)
                    if (!columnReady(camera.x + x, camera.z + z)) return false;

        // Do not require a long quiet interval while the simulation is still
        // producing changes. Freeze at the actual export point before that test.
        if (warm) return true;
        waiting = "export_mesh";
        if (!MovieRendering.quiet(scene, mc.worldRenderer)) return false;
        if (refreshTerrain)
        {
            mc.worldRenderer.scheduleTerrainUpdate();
            refreshTerrain = false;
            return false;
        }
        var center = scene.getChunkManager().getWorldChunk(camera.x, camera.z, false);
        if (center == null || !scene.isOutOfHeightLimit(pos) && !center.getSection(scene.getSectionIndex(pos.getY())).isEmpty()
            && !mc.worldRenderer.isRenderingReady(pos)) return false;
        if (!MovieRendering.meshesReady(scene, mc.worldRenderer, player, view, scene.isOutOfHeightLimit(pos))) return false;
        waiting = "export_stable";
        return true;
    }

    private boolean areaReady(ChunkPos origin, int r, boolean full)
    {
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++)
                if (ExportFrames.required(x, z, r, full) && !columnReady(origin.x + x, origin.z + z)) return false;
        return true;
    }

    private boolean columnReady(int x, int z)
    {
        if (scene.getChunkManager().getWorldChunk(x, z, false) != null
            && scene.getLightingProvider().isLightingEnabled(ChunkSectionPos.from(x, 0, z))) return true;
        missingX = x;
        missingZ = z;
        waiting = "export_column";
        return false;
    }

    static void finalFrame(MinecraftClient mc)
    {
        var run = current;
        if (run == null || run.phase == Phase.SWITCH) return;
        try { run.submit(mc); }
        catch (Exception ex) { run.fail(ex); }
    }

    private void submit(MinecraftClient mc) throws IOException
    {
        check(mc);
        if (phase == Phase.FINISH)
        {
            if (!writer.result.isDone()) return;
            Path path = writer.result.join();
            current = null;
            WorldSwitcher.LOG.info("Completed cross-world movie {}", path);
            if (mc.player != null) mc.player.sendMessage(text("export_done", path.getFileName().toString()), false);
            BBSModClient.getVideoRecorder().playFinishEffects();
            return;
        }
        boolean warm = phase == Phase.WARM;
        if (warm && (!sync.isDone() || now() < earliest) || !warm && !clock.pending())
        {
            if (!warm) waiting = writer.available() ? null : "export_encoder";
            proof.discard();
            return;
        }
        if (warm) sync.join();
        // IntegratedServerMixin advances the server independently. A frame drawn
        // before it consumed the corresponding ticks cannot represent this shot.
        if (!warm && !clock.serverReady())
        {
            waiting = "export_sync";
            proof.discard();
            return;
        }
        var texture = BBSRendering.getTexture();
        int index = warm ? 0 : clock.getCounter();
        if (panel.getCursor() != shot.tick(index, fps) || panel.isRunning() == warm)
            throw new WorldProtection.Blocked("export_clock");
        waiting = "export_mesh";
        boolean valid = mc.getOverlay() == null && texture.width == width && texture.height == height
            && texture.id > 0 && BBSRendering.isCustomSize() && terrain(mc, warm);
        if (warm)
        {
            if (!proof.prepared(scene, valid)) return;
            waiting = "export_mesh";
            clock = new ExportClock(fps, BBSSettings.videoHeldFrames.get(), BBSSettings.videoLimitFrameRate.get(), writer);
            if (sounds) capture.begin();
            // Arm the zero-tick clock before sending PLAY. Otherwise an ordinary
            // server tick could advance the action player before the first sample.
            proof.reset();
            refreshTerrain = true;
            live = clock;
            panel.getController().setPaused(false);
            panel.togglePlayback();
            phase = Phase.RECORD;
            deadline = now() + timeout;
            return;
        }
        long section = ChunkSectionPos.from(mc.gameRenderer.getCamera().getBlockPos()).asLong();
        if (!proof.submit(scene, section, valid, valid ? mc.worldRenderer.getCompletedChunkCount() : 0, now())) return;
        waiting = null;
        var pixels = writer.acquire();
        copyTexture(texture.id, pixels);
        if (sounds) capture.captureFrame();
        writer.submit(shot, index, pixels);
        clock.accepted();
        deadline = now() + timeout;
        if (clock.getCounter() == shot.frames()) endShot();
    }

    private void copyTexture(int texture, byte[] pixels) throws IOException
    {
        int bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int pack = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
        int rowLength = GL11.glGetInteger(GL11.GL_PACK_ROW_LENGTH);
        int skipRows = GL11.glGetInteger(GL11.GL_PACK_SKIP_ROWS);
        int skipPixels = GL11.glGetInteger(GL11.GL_PACK_SKIP_PIXELS);
        int pbo = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
        try
        {
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
            GlStateManager._bindTexture(texture);
            if (GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH) != width
                || GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT) != height)
                throw new IOException("Export texture size changed");
            readback.clear();
            GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL12.GL_BGR, GL11.GL_UNSIGNED_BYTE, readback);
            if (GL11.glGetError() != GL11.GL_NO_ERROR) throw new IOException("Export texture read failed");
            readback.get(pixels);
        }
        finally
        {
            GlStateManager._bindTexture(bound);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, pack);
            GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, rowLength);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, skipRows);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, skipPixels);
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo);
        }
    }

    private void endShot() throws IOException
    {
        detach();
        if (sounds || audio) mix();
        deadline = now() + timeout;
        if (shot.outgoing() == null)
        {
            phase = Phase.FINISH;
            waiting = "export_encoder";
            writer.finish();
            var player = MinecraftClient.getInstance().player;
            if (player != null) player.sendMessage(text("export_finishing"), true);
        }
        else
        {
            phase = Phase.SWITCH;
            FilmTransitionCoordinator.export(panel, shot.outgoing(), this);
        }
    }

    private void mix() throws IOException
    {
        Path track = writer.staging.resolve("film.wav");
        Path mix = writer.staging.resolve("shot.wav");
        Wave wave = null;
        if (audio && AudioRenderer.renderAudio(track.toFile(), film.camera.getClips(AudioClip.class),
            film.camera.calculateDuration(), 48000, shot.start() / 20F, shot.end() / 20F))
        {
            try (var stream = Files.newInputStream(track)) { wave = new WaveReader().read(stream); }
            catch (Exception ex) { throw new IOException("Cannot read BBS audio", ex); }
        }
        boolean done = MinecraftSoundMixer.mixToFile(mix.toFile(), sounds ? capture.getSounds() : List.of(),
            sounds ? capture.getFrames() : List.of(), wave, 48000, fps, shot.frames());
        if (!done && wave != null) throw new IOException("Could not mix BBS audio");
        writer.audio.append(done ? mix : null, shot);
    }

    private void detach()
    {
        if (!attached) return;
        live = null;
        BBSRendering.canRender = false;
        attached = false;
        MovieRendering.release();
        try
        {
            if (capture.isActive()) capture.end();
            if (status != null) status.removeFromParent();
            if (panel.getData() == film)
            {
                if (panel.isRunning() && FilmTransitionCoordinator.visible(panel)) panel.togglePlayback();
                panel.getController().setPaused(paused);
                setPov(pov);
                if (FilmTransitionCoordinator.visible(panel)) panel.restorePreviewSize();
            }
        }
        finally
        {
            if (panel.getContext() != null) panel.getContext().menu.main.setEnabled(true);
        }
    }

    private static void report(Exception ex)
    {
        Throwable error = ex instanceof java.util.concurrent.CompletionException && ex.getCause() != null ? ex.getCause() : ex;
        WorldSwitcher.LOG.warn("Cross-world export stopped", error);
        FilmTransitionCoordinator.notifyFailure(text(error instanceof WorldProtection.Blocked ? error.getMessage() : "export_failed"));
    }

    private void fail(Exception ex)
    {
        if (current != this) return;
        var failedPanel = panel;
        interrupted();
        if (failedPanel != null && FilmTransitionCoordinator.visible(failedPanel))
            failedPanel.restorePreviewSize();
        if (ex instanceof WorldProtection.Blocked && "export_timeout".equals(ex.getMessage()))
            FilmTransitionCoordinator.notifyFailure(text("export_timeout", waitMessage()));
        else report(ex);
    }

    void interrupted()
    {
        if (current != this) return;
        current = null;
        writer.cancel();
        try { detach(); }
        catch (RuntimeException ex) { WorldSwitcher.LOG.warn("Export cleanup failed", ex); }
    }

    public static boolean escape()
    {
        if (current == null) return false;
        current.interrupted();
        return true;
    }

    static void clear() { if (current != null) current.interrupted(); }
}
