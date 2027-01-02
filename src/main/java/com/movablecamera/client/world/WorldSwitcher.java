package com.movablecamera.client.world;

import com.movablecamera.client.ExportGuard;
import com.movablecamera.client.PlacementStage;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.film.FrozenFilmController;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.DownloadingTerrainScreen;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.network.ClientConnection;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** The client thread owns the queue and login state. File work and server work stay on their own executors. */
public final class WorldSwitcher implements ClientModInitializer
{
    static final Logger LOG = LoggerFactory.getLogger("movablecamera/worlds");
    private static final Identifier SAVE_BARRIER = new Identifier("movablecamera", "save_barrier");
    private static WorldSwitcher instance;
    static WorldSwitcher current() { return instance; }

    Text optionLabel(WorldOption option)
    {
        return WorldSwitchScreen.text(option.key(), option.display(selections.value(option)));
    }

    void cycle(WorldOption option) throws IOException
    {
        selections.cycle(option);
        if (!selections.background() && phase == Phase.IDLE)
        {
            for (WorldJob job : List.copyOf(jobs.values()))
                if (!job.direct) cancel(job.id);
            if (owner != null)
            {
                WorldSlot.of(owner).prepareWhilePlaying(false);
                WorldSlot.of(owner).disarmPause();
            }
        }
    }

    private record Barrier(IntegratedServer server, int id, CompletableFuture<Void> received) {}
    private volatile Barrier pending;
    private int sequence;
    enum Phase { IDLE, SAVING, LOGOUT, LOGIN, RETURNING }

    final Map<String, WorldJob> jobs = new LinkedHashMap<>();
    WorldSelections selections;
    KeyBinding quickKey;
    Phase phase = Phase.IDLE;
    Text error;
    private IntegratedServer owner;
    private IntegratedServer background;
    private VoxyHandoff voxy;
    private boolean retiredRenderer;
    private WorldJob running;
    private WorldProtection.Target coldTarget;
    private CompletableFuture<Void> checkpoint;
    private Screen selectionScreen;
    private ClientConnection login;
    private long deadline;
    private long selectedAt;
    private boolean menuSaveRequested;
    private long logoutAt;
    private long loginAt;
    private long firstFrameFrom;
    private long lastFrame;
    private long measureUntil;
    private long longestFrame;
    private int lowMemoryTicks;

    @Override
    public void onInitializeClient()
    {
        this.quickKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.movablecamera.quick_world",
            InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_V, "key.categories.gameplay"));
        this.selections = new WorldSelections(FabricLoader.getInstance().getConfigDir().resolve("movablecamera/worlds.json"));
        try { this.selections.read(); }
        catch (IOException failure) { LOG.warn("Cannot read automatic world selection", failure); }
        WorldSlot.registerStorageTracking();
        ServerPlayNetworking.registerGlobalReceiver(SAVE_BARRIER, (server, player, handler, buf, sender) ->
        {
            Barrier barrier = this.pending;
            if (barrier != null && server == barrier.server() && server.isHost(player.getGameProfile())
                && buf.readableBytes() == Integer.BYTES && buf.readInt() == barrier.id()) barrier.received().complete(null);
        });
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> WorldSwitchScreen.addButton(client, screen, this));
        WorldRenderEvents.END.register(context -> this.rendered());
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(this::closeAll);
        instance = this;
        FilmTransitionCoordinator.install(this);
        com.movablecamera.clip.WorldSwitchClip.defaults = clip ->
        {
            clip.out.set(selections.value(WorldOption.OUT));
            clip.in.set(selections.value(WorldOption.IN));
            clip.effect.set(selections.value(WorldOption.EFFECT));
        };
    }

    /** Measure actual frames after login as well as the time spent getting to the first one. */
    private void rendered()
    {
        if (this.voxy != null && this.phase == Phase.IDLE) this.voxy.rendered();
        if (this.firstFrameFrom == 0 && this.lastFrame == 0) return;
        long now = Util.getMeasuringTimeMs();
        if (this.firstFrameFrom != 0)
        {
            LOG.info("Hot first world render completed {} ms after selection", now - this.firstFrameFrom);
            this.firstFrameFrom = 0;
            this.lastFrame = now;
            this.measureUntil = now + 1000;
            this.longestFrame = 0;
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.currentScreen != null || client.getOverlay() != null || !client.isWindowFocused() || this.phase != Phase.IDLE)
        {
            this.lastFrame = 0;
            return;
        }
        this.longestFrame = Math.max(this.longestFrame, now - this.lastFrame);
        this.lastFrame = now;
        if (now >= this.measureUntil)
        {
            LOG.info("Hot first second: longest world frame interval {} ms", this.longestFrame);
            this.lastFrame = 0;
        }
    }

    /** BBS sends a film as multiple ordered packets. Wait for its final write on the same local channel. */
    CompletableFuture<Void> afterFilmPackets(IntegratedServer server)
    {
        Barrier barrier = new Barrier(server, ++this.sequence, new CompletableFuture<>());
        this.pending = barrier;
        var buffer = PacketByteBufs.create();
        buffer.writeInt(barrier.id());
        ClientPlayNetworking.send(SAVE_BARRIER, buffer);
        return barrier.received().orTimeout(15, TimeUnit.SECONDS).whenComplete((ignored, error) ->
        {
            if (this.pending == barrier) this.pending = null;
        });
    }

    static boolean available(MinecraftClient client)
    {
        return client.world != null && client.player != null && client.isInSingleplayer() && !client.isDemo()
            && WorldSlot.alive(client.getServer()) && !client.getServer().isRemote();
    }

    private static void checkClient(MinecraftClient client) throws WorldProtection.Blocked
    {
        if (!available(client) || !(client.currentScreen instanceof WorldSwitchScreen || client.currentScreen instanceof QuickWorldScreen
            || client.currentScreen instanceof DirectSwitchScreen
            || client.currentScreen instanceof FilmBridgeScreen bridge && FilmTransitionCoordinator.permits(bridge)))
            throw new WorldProtection.Blocked("local");
        if (busy()) throw new WorldProtection.Blocked("busy");
    }

    static boolean busy()
    {
        var films = BBSModClient.getFilms();
        return PlacementStage.isActive() || ExportGuard.suppressesEditingOverlays() || BBSModClient.isVideoExportDelayPending()
            || films.getRecorder() != null || films.getControllers().stream().anyMatch(controller -> !(controller instanceof FrozenFilmController));
    }

    boolean loadingPacks()
    {
        return this.running != null && (this.running.state == WorldJob.State.PACKS || this.running.direct);
    }

    boolean restoreViewNow(MinecraftClient client, IntegratedServer expected)
    {
        return this.phase == Phase.IDLE && this.owner == expected && this.voxy != null
            && !busy() && !this.loadingPacks() && this.voxy.restoreNow(client);
    }

    static <T> CompletableFuture<T> task(Executor executor, Callable<T> work)
    {
        return CompletableFuture.supplyAsync(() ->
        {
            try { return work.call(); }
            catch (Exception error) { throw new CompletionException(error); }
        }, executor);
    }

    int readyCount()
    {
        return (int) this.jobs.values().stream().filter(job -> job.state == WorldJob.State.READY).count();
    }

    List<WorldJob> readyJobs()
    {
        return this.jobs.values().stream().filter(job -> job.state == WorldJob.State.READY && job.preview != null).toList();
    }

    Text rememberHint()
    {
        return WorldSwitchScreen.text(this.selections.automatic() ? "remember" : "remember_manual");
    }

    boolean showSaving()
    {
        return this.phase == Phase.SAVING && Util.getMeasuringTimeMs() - this.selectedAt >= 200;
    }

    Text savingMessage()
    {
        if (this.owner != null)
        {
            WorldSlot slot = WorldSlot.of(this.owner);
            if (slot.readingSave) return WorldSwitchScreen.text("checking_player");
            var writes = slot.checkpointWrites();
            if (writes != null) return WorldSwitchScreen.text("flushing", writes.terrain.get(), writes.candidates.get());
        }
        return WorldSwitchScreen.text("saving");
    }

    /** At the normal client task boundary only. The local channel can need several
     * server/client replies. Let them wake the sleeping client executor instead of
     * drawing another blank frame for each reply. Vanilla drains the queue afterwards. */
    public static void pumpTransition(MinecraftClient client)
    {
        WorldSwitcher worlds = instance;
        if (worlds == null) return;
        if (worlds.phase == Phase.IDLE && worlds.menuSaveRequested)
        {
            IntegratedServer source = worlds.owner;
            if (source == null || source != client.getServer() || !WorldSlot.alive(source)
                || !(client.currentScreen instanceof GameMenuScreen || client.currentScreen instanceof QuickWorldScreen
                    || client.currentScreen instanceof WorldSwitchScreen))
            {
                worlds.menuSaveRequested = false;
                if (source != null) WorldSlot.of(source).disarmPause();
            }
            else if (client.isPaused())
            {
                worlds.menuSaveRequested = false;
                source.execute(() ->
                {
                    if (source == client.getServer() && WorldSlot.alive(source) && client.isPaused() && !source.isSaving())
                        WorldSlot.of(source).prepareBetweenTicks(source);
                });
            }
        }
        if (worlds.phase == Phase.IDLE || worlds.background == null
            || client.getOverlay() != null || !client.isWindowFocused()) return;
        long start = Util.getMeasuringTimeMs();
        client.runTasks(() ->
        {
            long now = Util.getMeasuringTimeMs();
            if (client.getOverlay() != null || !client.isWindowFocused()) return true;
            // If a task disconnected the old client, give the newly opened channel
            // its own short window. Never wait for terrain, disk I/O or a slow peer.
            return switch (worlds.phase)
            {
                case SAVING -> now - start >= 4 || now - worlds.selectedAt >= 80;
                case LOGOUT -> now - worlds.logoutAt >= 12;
                case LOGIN -> client.world != null || now - worlds.loginAt >= 12;
                default -> true;
            };
        });
    }

    void prepareMenu(MinecraftClient client)
    {
        if (selections.hot() && selections.enabled(WorldOption.EARLY) && this.owner == client.getServer() && this.owner != null && this.readyCount() > 0 && !busy())
        {
            WorldSlot.of(this.owner).armPause();
            this.menuSaveRequested = true;
        }
    }

    /** Called by the game's client-thread key callback. Repeats and releases never reach this method. */
    public static boolean directKey(long window, int code, int scan, int modifiers)
    {
        WorldSwitcher worlds = instance;
        if (worlds == null || worlds.phase != Phase.IDLE) return false;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.getWindow().getHandle() != window || !client.isWindowFocused() || !client.isOnThread()) return false;
        // Capture before global controls such as screenshots or fullscreen can eat the chord.
        if (client.currentScreen instanceof WorldKeysScreen keys && keys.listening())
            return keys.keyPressed(code, scan, modifiers);
        if (FilmTransitionCoordinator.active() || !worlds.selections.hot() || !worlds.selections.enabled(WorldOption.DIRECT)
            || client.currentScreen != null || client.getOverlay() != null || worlds.selections.hotkeys().isEmpty()) return false;
        WorldKey key = WorldKey.fromEvent(code, modifiers);
        if (key == null) return false;
        String id = worlds.selections.target(key);
        if (id == null) return false;
        if (!available(client) || worlds.owner != client.getServer() || !client.player.isAlive() || client.player.isSleeping()
            || InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_F3) || key.conflict(client.options.allKeys, scan) != null) return false;
        if (WorldProtection.id(worlds.owner).equals(id)) return true;
        if (busy() || worlds.running != null && worlds.running.direct)
        {
            client.player.sendMessage(WorldSwitchScreen.text("busy"), true);
            return true;
        }
        worlds.direct(client, id);
        return true;
    }

    private void direct(MinecraftClient client, String id)
    {
        WorldJob job = this.jobs.get(id);
        if (job != null && job.state == WorldJob.State.STOPPING)
        {
            client.player.sendMessage(WorldSwitchScreen.text("state.stopping"), true);
            return;
        }
        boolean start = job == null || job.state == WorldJob.State.FAILED;
        int count = this.pendingCount() + this.readyCount() + 1;
        long free = WorldSelections.headroom();
        if (start && WorldSelections.warn(count, free))
        {
            IntegratedServer expected = this.owner;
            client.setScreen(new ConfirmScreen(yes ->
            {
                if (yes && expected == this.owner && expected == client.getServer() && available(client)
                    && this.phase == Phase.IDLE && !busy()) this.openDirect(client, id, true);
                else client.setScreen(null);
            }, WorldSwitchScreen.text("warning_title").copy().formatted(Formatting.RED, Formatting.BOLD),
                WorldSwitchScreen.text("warning", count, free >> 20), WorldSwitchScreen.text("proceed"), ScreenTexts.CANCEL));
            return;
        }
        this.openDirect(client, id, start);
    }

    private void openDirect(MinecraftClient client, String id, boolean start)
    {
        if (start) this.request(id, false);
        WorldJob job = this.jobs.get(id);
        if (job == null) return;
        this.error = null;
        DirectSwitchScreen screen = new DirectSwitchScreen(this, this.owner, job, start);
        client.setScreen(screen);
        if (client.currentScreen == screen && job.state == WorldJob.State.READY) this.swap(client, id);
    }

    private void handleShortcut(MinecraftClient client)
    {
        if (!this.quickKey.wasPressed() || FilmTransitionCoordinator.active() || !selections.hot() || !selections.enabled(WorldOption.QUICK)) return;
        if (client.currentScreen != null || client.getOverlay() != null || !client.isWindowFocused()
            || !this.quickKey.isPressed() || !client.player.isAlive() || client.player.isSleeping()) return;
        if (busy())
        {
            client.player.sendMessage(WorldSwitchScreen.text("busy"), true);
            return;
        }
        this.error = null;
        this.prepareMenu(client);
        client.setScreen(new QuickWorldScreen(this));
    }

    int pendingCount()
    {
        return (int) this.jobs.values().stream().filter(WorldJob::pending).count();
    }

    WorldJob currentJob()
    {
        if (this.running != null && this.running.pending()) return this.running;
        return this.jobs.values().stream().filter(WorldJob::pending).findFirst().orElse(null);
    }

    boolean canSwitch()
    {
        return selections.hot() && this.phase == Phase.IDLE && (this.running == null || !this.running.direct
            && this.running.state != WorldJob.State.PROTECT && this.running.state != WorldJob.State.PACKS
            && this.running.state != WorldJob.State.STOPPING);
    }

    boolean canLoad()
    {
        return selections.enabled(WorldOption.SYSTEM) && this.phase == Phase.IDLE && this.running == null && this.pendingCount() == 0;
    }

    void request(String id, boolean direct)
    {
        if (!(direct ? selections.enabled(WorldOption.SYSTEM) : selections.background())) return;
        if (this.phase != Phase.IDLE || !WorldSelections.valid(id) || this.owner == null || WorldProtection.id(this.owner).equals(id)) return;
        WorldJob existing = this.jobs.get(id);
        if (existing != null && existing.state != WorldJob.State.FAILED) return;
        if (direct && !this.canLoad()) return;
        this.error = null;
        this.jobs.put(id, new WorldJob(id, direct));
    }

    void cancel(String id)
    {
        if (this.phase != Phase.IDLE) return;
        WorldJob job = this.jobs.get(id);
        if (job == null) return;
        if (job.state == WorldJob.State.QUEUED || job.state == WorldJob.State.FAILED) this.jobs.remove(id);
        else job.cancel();
        this.error = null;
    }

    void cancelAll()
    {
        for (WorldJob job : List.copyOf(this.jobs.values())) if (job.pending()) this.cancel(job.id);
    }

    private void beginSession(MinecraftClient client)
    {
        this.owner = client.getServer();
        this.error = null;
        if (!this.selections.background() || !this.selections.automatic()) return;
        for (String id : this.selections.ids()) this.request(id, false);
        int count = this.pendingCount();
        if (count > 0 && WorldSelections.warn(count, WorldSelections.headroom()))
            client.player.sendMessage(WorldSwitchScreen.text("auto_warning", count).copy().formatted(Formatting.RED), false);
    }

    private void tick(MinecraftClient client)
    {
        LocalWorld.expireRenderCache();
        if (this.phase == Phase.LOGOUT || this.phase == Phase.LOGIN || this.phase == Phase.RETURNING)
        {
            this.advanceLogin(client);
            return;
        }
        if (this.owner != null && (this.owner != client.getServer() || !available(client)))
        {
            this.closeAll(client);
            return;
        }
        if (this.owner == null)
        {
            if (!available(client) || client.currentScreen instanceof DownloadingTerrainScreen) return;
            this.beginSession(client);
        }
        if (this.phase == Phase.SAVING)
        {
            if (this.checkpoint.isDone()) this.finishSave(client, this.checkpoint);
            else if (this.background != null && !WorldSlot.alive(this.background)) this.failedSwitch(new WorldProtection.Blocked("failed"));
            return;
        }
        WorldSlot active = WorldSlot.of(this.owner);
        if (client.currentScreen == null && !client.isPaused()) active.disarmPause();
        active.prepareWhilePlaying(selections.background() && selections.enabled(WorldOption.EARLY) && !this.jobs.isEmpty() && client.currentScreen == null && !client.isPaused()
            && client.getOverlay() == null && !busy() && this.jobs.values().stream()
                .anyMatch(job -> job.state == WorldJob.State.READY || job.state == WorldJob.State.TERRAIN));
        this.handleShortcut(client);
        if (this.voxy != null)
        {
            if (!this.selections.autoVoxy()) LocalWorld.finishTransition();
            this.voxy.tick(client, this);
            if (this.voxy.finished()) this.voxy = null;
        }
        if (this.jobs.isEmpty()) return;
        this.pollServers(client);
        if (FilmTransitionCoordinator.active() && this.running == null) return;
        // Avoid starting a new registry load while the user is pointing at a ready world.
        if (client.currentScreen instanceof QuickWorldScreen && this.readyCount() > 0
            && (this.running == null || this.running.state == WorldJob.State.BACKUP)) return;
        if (this.running == null)
        {
            if (client.currentScreen instanceof DirectSwitchScreen screen)
            {
                WorldJob requested = screen.requestedJob();
                if (requested.state != WorldJob.State.QUEUED) return;
                this.running = requested;
            }
            else this.running = this.jobs.values().stream().filter(job -> job.state == WorldJob.State.QUEUED).findFirst().orElse(null);
            if (this.running != null && (busy() || client.getOverlay() != null))
            {
                if (this.running.direct) this.fail(this.running, new WorldProtection.Blocked("busy"));
                else this.running = null;
                return;
            }
        }
        WorldJob job = this.running;
        if (job == null || job.state == WorldJob.State.STOPPING) return;
        try
        {
            if (job.direct && !(client.currentScreen instanceof WorldSwitchScreen)) job.cancel();
            if (job.state == WorldJob.State.QUEUED) job.start(this.owner, client.getLevelStorage());
            if (!job.direct && WorldSelections.headroom() < (160L << 20))
            {
                if (++this.lowMemoryTicks >= 20) throw new WorldProtection.Blocked("memory");
            }
            else this.lowMemoryTicks = 0;
            job.advance(client, this);
        }
        catch (Exception failure) { this.fail(job, failure); }
    }

    private void pollServers(MinecraftClient client)
    {
        var iterator = this.jobs.values().iterator();
        while (iterator.hasNext())
        {
            WorldJob job = iterator.next();
            if (job.state == WorldJob.State.STOPPING)
            {
                if (!job.drained()) continue;
                if (job == this.running) this.running = null;
                if (job.error == null) iterator.remove();
                else job.state = WorldJob.State.FAILED;
                continue;
            }
            if (job.server == null || job.state == WorldJob.State.FAILED) continue;
            try
            {
                boolean warming = job.state == WorldJob.State.TERRAIN;
                job.checkServer(warming && !(client.currentScreen instanceof DirectSwitchScreen)
                    && this.selections.primeSpawn(job.id, this.jobs.size(), WorldSelections.headroom()));
                if (warming && job.state == WorldJob.State.READY)
                {
                    if (job == this.running) this.running = null;
                    // The picker may have opened before the first standby finished warming.
                    if (client.currentScreen instanceof GameMenuScreen || client.currentScreen instanceof QuickWorldScreen
                        || client.currentScreen instanceof WorldSwitchScreen) this.prepareMenu(client);
                    client.player.sendMessage(WorldSwitchScreen.text("ready", job.id), true);
                }
            }
            catch (Exception failure) { this.fail(job, failure); }
        }
    }

    void swap(MinecraftClient client, String id)
    {
        WorldJob job = this.jobs.get(id);
        if (!this.canSwitch() || job == null || job.state != WorldJob.State.READY) return;
        try
        {
            checkClient(client);
            IntegratedServer destination = job.server;
            this.background = destination;
            this.saveBeforeLeaving(client, destination);
        }
        catch (Exception failure) { this.failedSwitch(failure); }
    }

    void open(MinecraftClient client, WorldProtection.Target target) throws Exception
    {
        checkClient(client);
        this.saveBeforeLeaving(client, null);
        this.coldTarget = target;
        this.jobs.remove(this.running.id);
        this.running = null;
    }

    private void saveBeforeLeaving(MinecraftClient client, IntegratedServer destination) throws Exception
    {
        IntegratedServer source = this.owner;
        if (source != client.getServer()) throw new WorldProtection.Blocked("local");
        this.error = null;
        this.phase = Phase.SAVING;
        this.selectionScreen = client.currentScreen;
        this.selectedAt = Util.getMeasuringTimeMs();
        if (this.selectionScreen instanceof DirectSwitchScreen direct && direct.wasReady())
            this.selectedAt = direct.openedAt();
        var storage = client.getLevelStorage();
        int viewDistance = Math.max(2, client.options.getViewDistance().getValue());
        CompletableFuture<List<String>> target = destination == null ? CompletableFuture.completedFuture(null) :
            task(destination, () ->
            {
                WorldProtection.checkStandby(destination);
                // Keep the client's render distance stable across login. The landing ticket
                // controls the standby footprint independently of the player's packet radius.
                WorldSlot.of(destination).prepareStream(destination, viewDistance);
                return List.copyOf(destination.getSaveProperties().getDataConfiguration().dataPacks().getEnabled());
            });
        // The BBS network barrier orders source writes. The dormant destination is independent.
        WorldSlot slot = WorldSlot.of(source);
        long barrierStart = Util.getMeasuringTimeMs();
        var hold = destination == null ? null : slot.holdForSwitch(source);
        var barrier = this.afterFilmPackets(source);
        if (hold != null) barrier = CompletableFuture.allOf(barrier, hold);
        CompletableFuture<List<String>> origin = barrier.thenCompose(ignored -> task(source, () ->
        {
            long sourceBarrierMs = Util.getMeasuringTimeMs() - barrierStart;
            if (hold != null && !slot.ownsHold(hold)) throw new WorldProtection.Blocked("local");
            if (destination == null)
            {
                WorldProtection.checkpoint(source, storage, null);
                return null;
            }
            WorldProtection.compatible(source);
            long start = Util.getMeasuringTimeMs();
            boolean reused = WorldProtection.hotCheckpoint(source, storage);
            LOG.info("Source checkpoint {} in {} ms (source barrier and scheduling {} ms)",
                reused ? "verified from pause" : "saved", Util.getMeasuringTimeMs() - start, sourceBarrierMs);
            return List.copyOf(source.getSaveProperties().getDataConfiguration().dataPacks().getEnabled());
        }));
        CompletableFuture<Void> saving = origin.thenAcceptBoth(target, (activePacks, standbyPacks) ->
        {
            if (standbyPacks != null && !standbyPacks.equals(activePacks))
                throw new CompletionException(new WorldProtection.Blocked("packs"));
        });
        this.checkpoint = saving;
        if (destination != null && VoxyHandoff.supported() && slot.pausedSave == null)
        {
            // A key or button callback can be inside a buffer swap. Defer GL work to
            // the client task drain and recheck the exact request before touching it.
            client.send(() ->
            {
                if (this.phase == Phase.SAVING && this.checkpoint == saving && !saving.isDone()
                    && client.getServer() == source && this.selectionScreen == client.currentScreen
                    && VoxyHandoff.retireRenderer(client))
                {
                    slot.deferViewAgain();
                    this.retiredRenderer = true;
                }
            });
        }
        // Run in the next client task drain, without an extra wait for the next 20 Hz tick.
        saving.whenComplete((ignored, error) -> client.send(() -> this.finishSave(client, saving)));
    }

    private void finishSave(MinecraftClient client, CompletableFuture<Void> saving)
    {
        if (this.phase != Phase.SAVING || this.checkpoint != saving) return;
        try { this.leave(client); }
        catch (Exception failure)
        {
            if (this.phase == Phase.LOGOUT) this.restore(client, failure);
            else this.failedSwitch(failure);
        }
    }

    private void leave(MinecraftClient client) throws Exception
    {
        this.pending = null;
        this.checkpoint.join();
        this.checkpoint = null;
        checkClient(client);
        if (this.owner != client.getServer() || this.selectionScreen != client.currentScreen) throw new WorldProtection.Blocked("local");
        if (this.selectionScreen instanceof FilmBridgeScreen && (!this.selections.transitions()
            || !FilmTransitionCoordinator.canLeave(client, this.background))) throw new WorldProtection.Blocked("cancelled");
        if ((this.selectionScreen instanceof DirectSwitchScreen || this.selectionScreen instanceof FilmBridgeScreen) && (!client.isWindowFocused() || !client.player.isAlive()
            || client.player.isSleeping() || client.getOverlay() != null)) throw new WorldProtection.Blocked("local");
        WorldSlot.of(this.owner).checkStorage();
        if (this.coldTarget != null)
        {
            try (WorldProtection.Target target = this.coldTarget)
            {
                this.coldTarget = null;
                this.closeAll(client);
                LocalWorld.load(client, target);
            }
            return;
        }
        if (!WorldSlot.alive(this.background)) throw new WorldProtection.Blocked("failed");
        WorldSlot slot = WorldSlot.of(this.owner);
        WorldSlot.of(this.background).checkStorage();
        slot.radius(WorldSelections.radius(client.options.getViewDistance().getValue(), WorldSelections.headroom()));
        slot.address = client.getNetworkHandler().getConnection().getAddress();
        if (slot.address == null) throw new WorldProtection.Blocked("failed");
        // Consume the checked proof atomically with entering LOGGING_OUT. A late
        // write still fails here, before changing client phase or disconnecting.
        var loggedOut = slot.beginLogout(WorldSelections.retainSpawn(this.jobs.size(), WorldSelections.headroom()));
        this.phase = Phase.LOGOUT;
        this.voxy = null;
        this.logoutAt = Util.getMeasuringTimeMs();
        this.deadline = this.logoutAt + 30000;
        IntegratedServer source = this.owner;
        FilmTransitionCoordinator.committed(this.selectionScreen);
        LocalWorld.disconnect(client, true);
        // disconnect() clears pending client tasks, so bind the completion only afterwards.
        if (slot.loggedOut()) this.advanceLogin(client);
        else loggedOut.thenRun(() -> client.send(() ->
        {
            if (this.phase == Phase.LOGOUT && this.owner == source) this.advanceLogin(client);
        }));
    }

    private void advanceLogin(MinecraftClient client)
    {
        try { this.handoff(client); }
        catch (Exception failure) { this.restore(client, failure); }
    }

    private void handoff(MinecraftClient client) throws Exception
    {
        boolean returning = this.phase == Phase.RETURNING;
        IntegratedServer destination = returning ? this.owner : this.background;
        if (Util.getMeasuringTimeMs() > this.deadline || !WorldSlot.alive(destination))
            throw new WorldProtection.Blocked("failed");
        if (this.phase == Phase.LOGOUT)
        {
            if (!WorldSlot.alive(this.owner)) throw new WorldProtection.Blocked("save");
            if (!WorldSlot.of(this.owner).loggedOut()) return;
            WorldSlot.of(this.owner).checkStorage();
            WorldSlot.of(this.background).checkStorage();
            this.owner.getThread().setPriority(Thread.NORM_PRIORITY - 1);
            this.loginAt = Util.getMeasuringTimeMs();
            this.login = LocalWorld.join(client, this.background, false);
            this.phase = Phase.LOGIN;
            ClientConnection expected = this.login;
            WorldSlot.of(this.background).onLanding(() -> client.send(() ->
            {
                if (this.phase == Phase.LOGIN && this.login == expected) this.advanceLogin(client);
            }));
            return;
        }
        if (client.getServer() != destination) throw new WorldProtection.Blocked("failed");
        // Netty's local connect future can complete just before channelActive installs
        // the channel. A client tick in that gap must not tear down a healthy destination.
        if (this.login.isChannelAbsent()) return;
        if (!this.login.isOpen()) throw new WorldProtection.Blocked("failed");
        if (client.world == null || client.player == null) return;
        if (client.getNetworkHandler().getConnection() != this.login) throw new WorldProtection.Blocked("failed");
        WorldSlot slot = WorldSlot.of(destination);
        if (!slot.arrivalReady()) ArrivalScreen.checkLanding(client);
        if (!slot.arrivalReady()) return;
        if (!returning) slot.checkStorage();
        slot.entered();
        this.voxy = slot.viewDeferred() ? new VoxyHandoff(destination, client.world) : null;
        if (returning)
        {
            client.player.sendMessage(WorldSwitchScreen.text("returned"), false);
            this.endSwitch();
            return;
        }
        IntegratedServer previous = this.owner;
        this.owner = this.background;
        long now = Util.getMeasuringTimeMs();
        slot.logArrival(this.loginAt, now);
        this.firstFrameFrom = this.selectedAt;
        if (this.selectionScreen instanceof DirectSwitchScreen direct)
            LOG.info("World shortcut to {} in {} ms (already ready {})", WorldProtection.id(this.owner), now - direct.openedAt(), direct.wasReady());
        LOG.info("Hot switch {} -> {} in {} ms (checks {} ms, logout {} ms, login and terrain {} ms)",
            WorldProtection.id(previous), WorldProtection.id(this.owner), now - this.selectedAt,
            this.logoutAt - this.selectedAt, this.loginAt - this.logoutAt, now - this.loginAt);
        this.jobs.remove(WorldProtection.id(this.owner));
        WorldJob parked = WorldJob.returning(previous);
        this.jobs.put(parked.id, parked);
        var screen = this.selectionScreen;
        var connection = this.login;
        this.endSwitch();
        FilmTransitionCoordinator.arrived(screen, destination, connection);
    }

    private void restore(MinecraftClient client, Exception failure)
    {
        FilmTransitionCoordinator.failed(this.selectionScreen, WorldSwitchScreen.text("failed"));
        LOG.error("World handoff failed. Returning to the last checkpoint", failure);
        if (this.login != null) this.login.disconnect(Text.translatable("disconnect.genericReason", failure.getMessage()));
        LocalWorld.clearLogin(client);
        if (this.background != null) this.jobs.remove(WorldProtection.id(this.background));
        stop(this.background);
        try
        {
            // A failed login may already have selected the other film directory. Finish its teardown first.
            if (this.background != null) client.runTasks(this.background::isStopping);
            if (selections.enabled(WorldOption.RECOVER) && this.phase != Phase.RETURNING && WorldSlot.alive(this.owner) && WorldSlot.of(this.owner).loggedOut())
            {
                this.background = null;
                this.phase = Phase.RETURNING;
                this.deadline = Util.getMeasuringTimeMs() + 30000;
                this.login = LocalWorld.join(client, this.owner, true);
                return;
            }
        }
        catch (Exception recovery)
        {
            LOG.error("Could not reconnect to the previous world", recovery);
        }
        this.closeAll(client);
        client.setScreen(new TitleScreen());
        this.error = WorldSwitchScreen.text("failed");
    }

    private static Text failureMessage(Throwable cause)
    {
        if (cause instanceof WorldProtection.Blocked blocked) return WorldSwitchScreen.text(blocked.getMessage());
        if (cause instanceof FileSystemException fileError && fileError.getFile() != null)
        {
            Path path = Path.of(fileError.getFile());
            int count = path.getNameCount();
            if (count > 0) return WorldSwitchScreen.text("file", path.subpath(Math.max(0, count - 2), count).toString());
        }
        if (cause instanceof TimeoutException) return WorldSwitchScreen.text("timeout");
        return WorldSwitchScreen.text(cause instanceof IOException ? "io" : "failed");
    }

    private void fail(WorldJob job, Exception failure)
    {
        Throwable cause = failure instanceof CompletionException ? failure.getCause() : failure;
        LOG.warn("World operation stopped during {} for {}", job.state, job.id, cause);
        this.error = job.error = failureMessage(cause);
        job.cancel();
    }

    static void stop(IntegratedServer server)
    {
        if (WorldSlot.alive(server)) server.execute(() -> server.stop(false));
    }

    private void failedSwitch(Exception failure)
    {
        LOG.warn("Stopped before disconnecting the current world", failure);
        this.error = failureMessage(failure instanceof CompletionException ? failure.getCause() : failure);
        MinecraftClient client = MinecraftClient.getInstance();
        if ((client.currentScreen instanceof QuickWorldScreen || client.currentScreen instanceof DirectSwitchScreen) && client.player != null)
            client.player.sendMessage(this.error, true);
        var failedScreen = this.selectionScreen;
        boolean direct = client.currentScreen instanceof DirectSwitchScreen;
        boolean restoreRenderer = this.retiredRenderer && this.owner == client.getServer() && available(client);
        this.endSwitch();
        if (restoreRenderer)
        {
            this.voxy = new VoxyHandoff(this.owner, client.world);
            this.voxy.restoreNow(client);
        }
        if (direct) client.setScreen(null);
        FilmTransitionCoordinator.failed(failedScreen, this.error);
    }

    private void endSwitch()
    {
        this.menuSaveRequested = false;
        this.retiredRenderer = false;
        if (this.owner != null) WorldSlot.of(this.owner).releaseHold();
        this.selectionScreen = null;
        if (this.voxy == null || !this.selections.autoVoxy()) LocalWorld.finishTransition();
        if (this.coldTarget != null)
        {
            try { this.coldTarget.close(); }
            catch (IOException error) { LOG.error("Could not unlock destination", error); }
            this.coldTarget = null;
        }
        this.phase = Phase.IDLE;
        this.checkpoint = null;
        this.login = null;
        this.background = null;
    }

    private void closeAll(MinecraftClient client)
    {
        FilmTransitionCoordinator.clear();
        if (this.owner != null)
        {
            WorldSlot.of(this.owner).disarmPause();
            WorldSlot.of(this.owner).prepareWhilePlaying(false);
            WorldSlot.of(this.owner).releaseHold();
        }
        this.voxy = null;
        this.firstFrameFrom = 0;
        this.lastFrame = 0;
        if (this.pending != null) this.pending.received().cancel(false);
        for (WorldJob job : this.jobs.values()) job.onDisconnect(client);
        this.jobs.clear();
        if (this.owner != null && (this.owner != client.getServer() || client.world == null))
        {
            stop(this.owner);
            client.runTasks(this.owner::isStopping);
        }
        this.owner = null;
        this.running = null;
        this.endSwitch();
    }
}
