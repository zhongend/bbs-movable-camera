package com.movablecamera.client.world;

import com.movablecamera.client.world.mixin.ActionManagerAccess;
import com.movablecamera.client.world.mixin.LevelPropertiesAccess;
import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.actions.ActionManager;
import mchorse.bbs_mod.network.ServerNetwork;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Util;
import net.minecraft.util.crash.CrashReport;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.StorageIoWorker;

import java.net.SocketAddress;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Lives on the server, including servers originally started by the vanilla world list. */
public final class WorldSlot
{
    public interface Owner
    {
        WorldSlot movablecamera$slot();
    }

    private enum Mode { ACTIVE, STANDBY, LOGGING_OUT, LOGGED_OUT, JOINING }
    private static ServerLifecycleEvents.ServerStarted selectFilmFolder;
    private static boolean guardedStop;
    private static volatile WorldSlot filmOwner;
    private static final ThreadLocal<WorldSlot> SERVER_THREAD = new ThreadLocal<>();
    private final Set<String> failedFilms = ConcurrentHashMap.newKeySet();
    private volatile Mode mode = Mode.ACTIVE;
    private volatile boolean distantViewDeferred;
    private boolean allowDeferredView;
    private volatile boolean failed;
    private volatile boolean storageFailed;
    private volatile WorldBackup.Stage activeSeed;
    private volatile boolean preparePause;
    private volatile boolean pauseObserved;
    private volatile CompletableFuture<Void> pauseWaiter;
    private volatile CompletableFuture<Void> directHold;
    private CompletableFuture<Void> logoutComplete;
    private boolean insideTick;
    private long clientJoinAt;
    private long worldCreatedAt;
    private long positionAt;
    private long landedAt;
    private Runnable onLanding;
    volatile WorldProtection.PausedSave pausedSave;
    WorldBackup.Stamp standbyFile;
    private boolean discarding;
    private final Map<StorageIoWorker, Map<ChunkPos, Optional<NbtCompound>>> staged = new IdentityHashMap<>();
    private int trimTicks;
    private int radius = 2;
    private boolean keepSpawn;
    private LandingArea landing;
    private boolean deferredSpawn;
    private boolean resumeLanding;
    private volatile boolean streamSettled;
    private volatile int landingPercent;
    private volatile boolean warmupFailed;
    private volatile boolean visited = true;
    Path backup;
    volatile SocketAddress address;

    static WorldSlot of(IntegratedServer server)
    {
        return ((Owner) server).movablecamera$slot();
    }

    static void registerStorageTracking()
    {
        ServerLifecycleEvents.SERVER_STARTING.register(server ->
        {
            if (server instanceof IntegratedServer local) SERVER_THREAD.set(of(local));
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> SERVER_THREAD.remove());
    }

    public static WorldSlot constructing()
    {
        return SERVER_THREAD.get();
    }

    public void observe(CompletableFuture<?> operation)
    {
        operation.whenComplete((result, error) ->
        {
            if (error != null) this.storageFailed = true;
        });
    }

    void checkStorage() throws WorldProtection.Blocked
    {
        if (this.storageFailed) throw new WorldProtection.Blocked("save");
        if (!this.failedFilms.isEmpty()) throw new WorldProtection.Blocked("film");
    }

    synchronized void discardUnvisited()
    {
        this.discarding = !this.visited;
        this.staged.clear();
    }

    public boolean unvisited()
    {
        return !this.visited;
    }

    public boolean joining()
    {
        return this.mode == Mode.JOINING;
    }

    public static WorldSlot arriving(MinecraftClient client)
    {
        if (client.getServer() instanceof Owner owner && owner.movablecamera$slot().joining())
            return owner.movablecamera$slot();
        return null;
    }

    public void startClientJoin()
    {
        this.clientJoinAt = Util.getMeasuringTimeMs();
    }

    public void clientWorldCreated()
    {
        this.worldCreatedAt = Util.getMeasuringTimeMs();
    }

    public void receivedPosition()
    {
        this.positionAt = Util.getMeasuringTimeMs();
        this.landedAt = 0;
    }

    boolean positioned() { return this.positionAt != 0; }
    boolean arrivalReady() { return this.positioned() && this.landedAt != 0; }

    boolean canRestoreView()
    {
        return this.mode == Mode.ACTIVE && this.streamSettled && this.arrivalReady() && this.distantViewDeferred;
    }

    void landed()
    {
        if (!this.positioned() || this.landedAt != 0) return;
        this.landedAt = Util.getMeasuringTimeMs();
        if (this.onLanding != null) this.onLanding.run();
        this.onLanding = null;
    }

    void onLanding(Runnable callback)
    {
        this.onLanding = callback;
    }

    void logArrival(long loginAt, long now)
    {
        if (this.clientJoinAt == 0) return;
        WorldSwitcher.LOG.info("Hot arrival: local handshake {} ms, client world to position {} ms, landing chunk {} ms, finish {} ms",
            this.clientJoinAt - loginAt, this.positionAt - this.clientJoinAt, this.landedAt - this.positionAt, now - this.landedAt);
        if (this.worldCreatedAt >= this.clientJoinAt && this.positionAt >= this.worldCreatedAt)
            WorldSwitcher.LOG.info("Hot client: world setup {} ms, synchronization {} ms, Voxy deferred {}",
                this.worldCreatedAt - this.clientJoinAt, this.positionAt - this.worldCreatedAt, this.distantViewDeferred);
    }

    /** Chunk, POI and entity writes share the worker API but have independent coordinate spaces. */
    public boolean stage(StorageIoWorker worker, ChunkPos pos, NbtCompound nbt)
    {
        if (this.pausedSave != null) this.pausedSave = null;
        WorldBackup.Stage seed = this.activeSeed;
        if (seed != null) seed.changed(pos);
        if (this.visited || Thread.holdsLock(this)) return false;
        synchronized (this)
        {
            if (this.visited) return false;
            if (!this.discarding)
            {
                this.staged.computeIfAbsent(worker, key -> new HashMap<>()).put(pos, Optional.ofNullable(nbt));
            }
            return true;
        }
    }

    void trackSeed(WorldBackup.Stage stage)
    {
        this.activeSeed = stage;
    }

    /** A missing mapping reads from disk. An empty Optional represents a pending deletion. */
    public Optional<NbtCompound> staged(StorageIoWorker worker, ChunkPos pos)
    {
        if (this.visited) return null;
        synchronized (this)
        {
            var chunks = this.staged.get(worker);
            return chunks == null ? null : chunks.get(pos);
        }
    }

    synchronized void entered()
    {
        if (this.discarding || this.mode != Mode.JOINING || !this.arrivalReady())
            throw new IllegalStateException("Landing has not been confirmed");
        // Keep the staging lock until vanilla has queued every write. Re-entrant calls
        // from setResult below pass straight through to their original worker.
        this.staged.forEach((worker, chunks) -> chunks.forEach((pos, data) -> worker.setResult(pos, data.orElse(null))));
        this.staged.clear();
        this.visited = true;
        this.mode = Mode.ACTIVE;
    }

    public static void filmSaved(String id, boolean success)
    {
        WorldSlot owner = filmOwner;
        if (owner == null || id == null) return;
        owner.pausedSave = null;
        if (success) owner.failedFilms.remove(id);
        else owner.failedFilms.add(id);
    }

    private static boolean foreground(MinecraftServer server)
    {
        return !(server instanceof IntegratedServer local) || of(local).mode == Mode.ACTIVE || of(local).mode == Mode.JOINING;
    }

    public static Object guardBbsListener(Object listener)
    {
        if (listener instanceof ServerLifecycleEvents.ServerStarted started)
        {
            selectFilmFolder = server ->
            {
                started.onServerStarted(server);
                filmOwner = server instanceof IntegratedServer local ? of(local) : null;
            };
            return (ServerLifecycleEvents.ServerStarted) server ->
            {
                if (foreground(server)) selectFilmFolder.onServerStarted(server);
            };
        }
        if (listener instanceof ServerLifecycleEvents.ServerStopped stopped)
        {
            guardedStop = true;
            return (ServerLifecycleEvents.ServerStopped) server ->
            {
                if (foreground(server))
                {
                    filmOwner = null;
                    stopped.onServerStopped(server);
                }
            };
        }
        return listener;
    }

    static boolean isolated()
    {
        return selectFilmFolder != null && guardedStop;
    }

    static boolean busy()
    {
        ActionManager manager = BBSMod.getActions();
        ActionManagerAccess actions = (ActionManagerAccess) manager;
        return manager.isTracking() || !actions.movablecamera$players().isEmpty() || !actions.movablecamera$recorders().isEmpty();
    }

    void suspend()
    {
        this.visited = false;
        this.mode = Mode.STANDBY;
    }

    public void deferSpawn()
    {
        this.deferredSpawn = true;
    }

    void radius(int radius)
    {
        this.radius = radius;
    }

    int progress()
    {
        return this.landingPercent;
    }

    boolean warmupFailed()
    {
        return this.warmupFailed || this.storageFailed;
    }

    void primeSpawn(IntegratedServer server)
    {
        if (this.landing != null && (this.mode == Mode.STANDBY || this.mode == Mode.LOGGED_OUT))
            this.landing.primeSpawn(server);
    }

    void prepareStream(IntegratedServer server, int distance)
    {
        if (this.landing == null || this.landingPercent != 100) throw new IllegalStateException("Landing not ready");
        if (server.getPlayerManager().getViewDistance() != distance) server.getPlayerManager().setViewDistance(distance);
        this.landing.prepareStream(distance);
    }

    CompletableFuture<Void> beginLogout(boolean keepSpawn)
    {
        this.logoutComplete = new CompletableFuture<>();
        this.keepSpawn = keepSpawn;
        this.pauseObserved = false;
        this.pausedSave = null;
        this.standbyFile = null;
        this.preparePause = false;
        this.mode = Mode.LOGGING_OUT;
        this.releaseHold();
        return this.logoutComplete;
    }

    void armPause()
    {
        this.preparePause = true;
    }

    /** A direct shortcut has no menu dwell time. Freeze the source at the first safe
     * server task boundary instead of waiting for another 20 Hz pause transition. */
    CompletableFuture<Void> holdForSwitch(Executor executor)
    {
        if (this.mode != Mode.ACTIVE || this.directHold != null) throw new IllegalStateException("Source already switching");
        CompletableFuture<Void> hold = new CompletableFuture<>();
        this.directHold = hold;
        executor.execute(() ->
        {
            if (this.directHold == hold && !this.insideTick) hold.complete(null);
        });
        return hold.orTimeout(10, TimeUnit.SECONDS);
    }

    void releaseHold()
    {
        var hold = this.directHold;
        this.directHold = null;
        if (hold != null && !hold.isDone()) hold.cancel(false);
    }

    boolean ownsHold(CompletableFuture<Void> hold)
    {
        return this.mode == Mode.ACTIVE && this.directHold == hold && hold.isDone() && !hold.isCompletedExceptionally();
    }

    /** A click can precede the first pause tick. Never race that tick's forced save. */
    CompletableFuture<Void> afterPause()
    {
        if (this.pauseObserved) return CompletableFuture.completedFuture(null);
        var waiter = new CompletableFuture<Void>();
        this.pauseWaiter = waiter;
        if (this.pauseObserved) waiter.complete(null);
        return waiter.orTimeout(10, TimeUnit.SECONDS);
    }

    public void finishedTick(boolean paused)
    {
        this.insideTick = false;
        var hold = this.directHold;
        if (hold != null) hold.complete(null);
        this.pauseObserved = paused && this.mode == Mode.ACTIVE;
        if (!this.pauseObserved) return;
        var waiter = this.pauseWaiter;
        if (waiter != null)
        {
            this.pauseWaiter = null;
            waiter.complete(null);
        }
    }

    public boolean takePauseRequest(IntegratedServer server)
    {
        boolean requested = this.preparePause;
        this.preparePause = false;
        this.pausedSave = null;
        if (!requested || this.mode != Mode.ACTIVE || server.isRemote()) return false;
        try
        {
            WorldProtection.checkActive(server);
            WorldProtection.compatible(server);
            return WorldBackup.available(this.backup);
        }
        catch (Exception unavailable) { return false; }
    }

    public void verifyPause(IntegratedServer server, long started)
    {
        try
        {
            this.pausedSave = WorldProtection.verifyPause(server, started);
            WorldSwitcher.LOG.info("Prepared pause checkpoint in {} ms", Util.getEpochTimeMs() - started);
        }
        catch (Exception error)
        {
            this.pausedSave = null;
            WorldSwitcher.LOG.warn("Pause checkpoint unavailable, will recheck before leaving", error);
        }
    }

    boolean loggedOut()
    {
        return this.mode == Mode.LOGGED_OUT;
    }

    void pumpLogout(IntegratedServer server)
    {
        if (this.mode == Mode.LOGGING_OUT) server.getNetworkIo().tick();
    }

    public boolean consumeLogout(IntegratedServer server)
    {
        if (this.mode != Mode.LOGGING_OUT || server.getCurrentPlayerCount() != 0) return false;
        // On the owning server thread, replace the original host NBT used by vanilla on every local login.
        var current = server.getPlayerManager().getUserData();
        if (current == null || current.isEmpty()) return false;
        ((LevelPropertiesAccess) server.getSaveProperties()).movablecamera$playerData(current.copy());
        if (this.landing != null) this.landing.release();
        this.landing = null;
        this.landingPercent = 0;
        this.trimTicks = 40;
        this.mode = Mode.LOGGED_OUT;
        this.logoutComplete.complete(null);
        return true;
    }

    /** The server loop still pumps its tasks. No simulation, autosaves, BBS playback or render work. */
    public boolean idleTick(IntegratedServer server, BooleanSupplier keepTicking)
    {
        if (this.mode == Mode.ACTIVE)
        {
            var hold = this.directHold;
            if (hold != null && !hold.isCompletedExceptionally())
            {
                hold.complete(null);
                return true;
            }
            this.insideTick = true;
            if (this.pausedSave != null && !MinecraftClient.getInstance().isPaused())
                this.pausedSave = null;
            if (this.landing != null)
            {
                if (this.resumeLanding)
                {
                    this.landing.resume(server, this.deferredSpawn);
                    this.deferredSpawn = false;
                    this.resumeLanding = false;
                }
                if (this.landing.tickActive()) this.landing = null;
            }
            if (this.landing == null && !this.streamSettled) this.streamSettled = true;
            return false;
        }
        if (this.mode == Mode.LOGGING_OUT || this.mode == Mode.JOINING)
        {
            server.getNetworkIo().tick();
            if (this.mode == Mode.JOINING)
            {
                for (ServerWorld world : server.getWorlds()) world.getChunkManager().tick(keepTicking, false);
            }
        }
        else if (!this.warmupFailed && server.isRunning())
        {
            try
            {
                if (this.landing == null)
                {
                    this.landing = new LandingArea(server, this.radius, this.unvisited(), this.keepSpawn);
                    if (this.address == null) this.address = server.getNetworkIo().bindLocal();
                    this.resumeLanding = true;
                }
                if (this.landingPercent < 100) this.landingPercent = this.landing.warm(keepTicking);
                if (this.landing.trimSpawn(server)) this.trimTicks = 40;
                if (this.trimTicks > 0)
                {
                    this.trimTicks--;
                    for (ServerWorld world : server.getWorlds()) world.getChunkManager().tick(keepTicking, false);
                }
            }
            catch (Exception error)
            {
                this.warmupFailed = true;
                WorldSwitcher.LOG.error("Could not prepare player landing area", error);
            }
        }
        return true;
    }

    static void selectFilms(IntegratedServer server)
    {
        ServerNetwork.reset();
        selectFilmFolder.onServerStarted(server);
    }

    boolean deferDistantView()
    {
        if (!this.joining() || !this.allowDeferredView) return false;
        this.distantViewDeferred = true;
        return true;
    }

    boolean viewDeferred() { return this.distantViewDeferred; }

    boolean resumeDistantView()
    {
        if (this.mode != Mode.ACTIVE || !this.distantViewDeferred) return false;
        this.distantViewDeferred = false;
        return true;
    }

    void deferViewAgain()
    {
        if (this.mode == Mode.ACTIVE) this.distantViewDeferred = true;
    }

    void beginLogin(boolean returning)
    {
        if (this.mode != Mode.STANDBY && this.mode != Mode.LOGGED_OUT) throw new IllegalStateException("World is not idle");
        this.allowDeferredView = !returning || this.distantViewDeferred;
        this.distantViewDeferred = false;
        this.streamSettled = false;
        this.clientJoinAt = 0;
        this.worldCreatedAt = 0;
        this.positionAt = 0;
        this.landedAt = 0;
        this.onLanding = null;
        this.pauseObserved = false;
        this.trimTicks = 0;
        this.mode = Mode.JOINING;
    }

    public boolean backgroundFailure(CrashReport report)
    {
        if (this.mode == Mode.ACTIVE) return false;
        this.failed = true;
        WorldSwitcher.LOG.error("Background integrated server failed", report.getCause());
        return true;
    }

    static boolean alive(IntegratedServer server)
    {
        return server != null && server.isRunning() && !server.isStopped() && !server.isStopping() && !of(server).failed;
    }
}
