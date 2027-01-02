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

import java.io.IOException;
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
import java.util.concurrent.atomic.AtomicInteger;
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
    // Singleplayer only. Never block an executor or the source on another world's work.
    private static final AtomicInteger FLUSHES = new AtomicInteger();
    private static final ThreadLocal<WorldSlot> SERVER_THREAD = new ThreadLocal<>();
    private final Set<String> failedFilms = ConcurrentHashMap.newKeySet();
    private volatile Mode mode = Mode.ACTIVE;
    private volatile boolean distantViewDeferred;
    private boolean allowDeferredView;
    private volatile boolean failed;
    private volatile boolean storageFailed;
    private final AtomicInteger pendingStorage = new AtomicInteger();
    private final AtomicInteger pendingWrites = new AtomicInteger();
    private long writeRevision;
    private volatile CheckpointWrites checkpointWrites;
    volatile boolean readingSave;
    private final IdleChunkSaves idleSaves = new IdleChunkSaves();
    private volatile boolean prepareWhilePlaying;
    private long nextSpaceCheck;
    private boolean spareSpace;
    private int advancedChunks;
    private volatile WorldBackup.Stage activeSeed;
    private volatile boolean preparePause;
    private volatile boolean pauseObserved;
    private volatile CompletableFuture<Void> switchHold;
    private CompletableFuture<Void> logoutComplete;
    private boolean insideTick;
    private boolean preparingBetweenTicks;
    private WorldProtection.PausedSave earlyPause;
    private long clientJoinAt;
    private long worldCreatedAt;
    private long positionAt;
    private long landedAt;
    private long lastDeparture;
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
        this.observe(operation, false);
    }

    public void observe(CompletableFuture<?> operation, boolean write)
    {
        Runnable retry = write && SERVER_THREAD.get() == this ? this.idleSaves.retry() : null;
        this.observe(operation, write, retry);
    }

    void observe(CompletableFuture<?> operation, boolean write, Runnable retry)
    {
        if (write) this.pendingWrites.incrementAndGet();
        this.pendingStorage.incrementAndGet();
        operation.whenComplete((result, error) ->
        {
            if (error != null) this.storageFailure();
            if (write) this.pendingWrites.decrementAndGet();
            this.pendingStorage.decrementAndGet();
            if (error != null && retry != null) retry.run();
        });
    }

    public void storageFailure()
    {
        this.storageFailed = true;
        this.invalidateSave();
    }

    private synchronized void invalidateSave()
    {
        this.writeRevision++;
        this.pausedSave = null;
    }

    synchronized long startVerification()
    {
        this.pausedSave = null;
        return this.writeRevision;
    }

    /** An invalidation during readback must not be overwritten by that readback. */
    synchronized void verified(long revision, WorldProtection.PausedSave proof) throws WorldProtection.Blocked
    {
        this.checkStorage();
        if (revision != this.writeRevision || this.pendingWrites.get() != 0) throw new WorldProtection.Blocked("save");
        this.pausedSave = proof;
    }

    void checkStorage() throws WorldProtection.Blocked
    {
        if (this.storageFailed) throw new WorldProtection.Blocked("save");
        if (!this.failedFilms.isEmpty()) throw new WorldProtection.Blocked("film");
    }

    public CheckpointWrites checkpointWrites() { return this.checkpointWrites; }

    /** Only an explicit, protected foreground checkpoint can opt into write comparison. */
    public boolean flushCheckpoint(boolean synchronous, BooleanSupplier save)
    {
        if (this.mode != Mode.ACTIVE || !this.visited || this.storageFailed || this.checkpointWrites != null)
            return save.getAsBoolean();
        var writes = new CheckpointWrites(synchronous);
        this.checkpointWrites = writes;
        long start = Util.getMeasuringTimeMs();
        FLUSHES.incrementAndGet();
        try { return save.getAsBoolean(); }
        finally
        {
            FLUSHES.decrementAndGet();
            this.checkpointWrites = null;
            WorldSwitcher.LOG.info("Checkpoint I/O: saveAll {} ms, sync {}, terrain {}, entity records {}, compared {}, identical {}, fallbacks {}, saved earlier {}, fast zlib {}",
                Util.getMeasuringTimeMs() - start, synchronous, writes.terrain.get(), writes.candidates.get(), writes.compared.get(),
                writes.identical.get(), writes.fallbacks.get(), this.advancedChunks, writes.fastTerrain.get());
            this.advancedChunks = 0;
        }
    }

    // Count outstanding vanilla operations, not bytes or distinct positions. Conservatively
    // include reads and syncs, and never throttle the original save loop or the final flush.
    boolean storageBusy()
    {
        return this.storageFailed || this.pendingStorage.get() >= 20;
    }

    /** Only discretionary trim passes on fully ready servers may yield. The server
     * task loop, storage workers, stopping, low-memory relief and login never wait. */
    static boolean yieldTrim(int progress, long headroom)
    {
        return progress == 100 && headroom >= (768L << 20) && FLUSHES.get() != 0;
    }

    void prepareWhilePlaying(boolean enabled)
    {
        this.prepareWhilePlaying = enabled;
    }

    public boolean canSaveEarly()
    {
        return this.prepareWhilePlaying && this.mode == Mode.ACTIVE && this.visited && this.insideTick
            && this.backup != null && this.activeSeed == null && !this.preparePause && this.switchHold == null
            && this.checkpointWrites == null && !this.storageBusy() && this.pendingWrites.get() < 10;
    }

    public IdleChunkSaves idleSaves() { return this.idleSaves; }
    public void advancedChunks(int count) { this.advancedChunks += count; }

    /** Probe the disk only when there is a dirty candidate. Never do filesystem
     * metadata I/O per holder. Final saves still run their own independent checks. */
    public boolean canWriteAhead(Path root)
    {
        long now = Util.getMeasuringTimeMs();
        if (this.nextSpaceCheck == 0 || now >= this.nextSpaceCheck)
        {
            this.nextSpaceCheck = now + 2000L;
            try { this.spareSpace = WorldBackup.available(this.backup) && WorldBackup.checkSpace(root) > 0; }
            catch (IOException | SecurityException unavailable) { this.spareSpace = false; }
        }
        return this.spareSpace;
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

    boolean exportStreamReady() { return this.mode == Mode.ACTIVE && this.streamSettled; }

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
        this.invalidateSave();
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

    static boolean ownsFilms(IntegratedServer server)
    {
        return server != null && filmOwner == of(server);
    }

    public static void filmSaved(String id, mchorse.bbs_mod.data.types.MapType data, boolean success)
    {
        WorldSlot owner = filmOwner;
        if (owner == null || id == null) return;
        owner.invalidateSave();
        FilmWriteReceipt.report(owner, id, data, success);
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
        this.landing.prepareStream(distance, LandingArea.rapidReturn(this.lastDeparture, Util.getMeasuringTimeMs()));
    }

    synchronized CompletableFuture<Void> beginLogout(boolean keepSpawn) throws WorldProtection.Blocked
    {
        this.checkStorage();
        if (this.mode != Mode.ACTIVE || this.pausedSave == null || this.pendingWrites.get() != 0)
            throw new WorldProtection.Blocked("save");
        this.logoutComplete = new CompletableFuture<>();
        // A quick visit can end before the first START ticket was requested.
        this.keepSpawn = keepSpawn && (this.landing == null || this.landing.hasSpawnTicket());
        this.pauseObserved = false;
        this.pausedSave = null;
        this.standbyFile = null;
        this.earlyPause = null;
        this.preparePause = false;
        this.mode = Mode.LOGGING_OUT;
        this.prepareWhilePlaying = false;
        this.releaseHold();
        return this.logoutComplete;
    }

    void armPause()
    {
        if (!this.pauseObserved || this.pausedSave == null) this.preparePause = true;
    }

    /** A quick key release can close the picker before the first paused tick. */
    void disarmPause()
    {
        if (this.preparePause) this.preparePause = false;
    }

    /** Both immediate clicks and direct shortcuts can beat the next pause tick.
     * A task nested inside a tick (including a forced pause save) must wait for its return. */
    CompletableFuture<Void> holdForSwitch(Executor executor)
    {
        if (this.mode != Mode.ACTIVE || this.switchHold != null) throw new IllegalStateException("Source already switching");
        CompletableFuture<Void> hold = new CompletableFuture<>();
        this.switchHold = hold;
        executor.execute(() ->
        {
            if (this.switchHold == hold && !this.insideTick && !this.preparingBetweenTicks) hold.complete(null);
        });
        return hold.orTimeout(10, TimeUnit.SECONDS);
    }

    void releaseHold()
    {
        var hold = this.switchHold;
        this.switchHold = null;
        if (hold != null && !hold.isDone()) hold.cancel(false);
    }

    boolean ownsHold(CompletableFuture<Void> hold)
    {
        return this.mode == Mode.ACTIVE && this.switchHold == hold && hold.isDone() && !hold.isCompletedExceptionally();
    }

    public void finishedTick(boolean paused)
    {
        this.insideTick = false;
        this.pauseObserved = paused && this.mode == Mode.ACTIVE;
        var hold = this.switchHold;
        if (hold != null) hold.complete(null);
    }

    /** MinecraftServer can run queued tasks inside a tick or while flushing chunks.
     * Only an actual gap between ticks can be used to start a pause save early. */
    void prepareBetweenTicks(IntegratedServer server)
    {
        if (!this.canStartBetweenTicks() || !this.takePauseRequest(server)) return;
        this.runBetweenTicks(() -> this.savePause(server, "Early"));
    }

    boolean canStartBetweenTicks()
    {
        return !this.insideTick && !this.preparingBetweenTicks && this.pausePending();
    }

    void runBetweenTicks(Runnable save)
    {
        this.preparingBetweenTicks = true;
        try
        {
            save.run();
            this.earlyPause = this.pausedSave;
        }
        finally
        {
            this.preparingBetweenTicks = false;
            var hold = this.switchHold;
            if (hold != null) hold.complete(null);
        }
    }

    /** Only consume our own between-ticks proof once, at the very next pause edge.
     * If anything changed, retain the original pause save and re-verify it. */
    public boolean consumeEarlyPause(IntegratedServer server)
    {
        var proof = this.earlyPause;
        this.earlyPause = null;
        if (proof == null) return false;
        this.preparePause = true;
        if (proof != this.pausedSave || this.pendingWrites.get() != 0) return false;
        try
        {
            WorldProtection.checkActive(server);
            WorldProtection.compatible(server);
            if (!WorldBackup.available(this.backup) || !WorldProtection.matchesPause(server, proof)) return false;
            this.preparePause = false;
            return true;
        }
        catch (Exception unavailable) { return false; }
    }

    private boolean pausePending()
    {
        return this.mode == Mode.ACTIVE && this.visited && this.preparePause && this.pausedSave == null
            && this.switchHold == null && !this.storageFailed && this.checkpointWrites == null;
    }

    /** Vanilla only saves on false -> true. A parked integrated server can still
     * have paused=true when it is foregrounded and the user immediately opens V.
     * A destination can also become READY while the picker is already open.
     * In either case start the verified save on the server, before a selection.
     * takePauseRequest consumes the request on the vanilla path, so a normal pause
     * never performs two forced saves. A later BBS barrier and proof check still run. */
    boolean needsPauseCatchup(boolean paused)
    {
        return paused && this.insideTick && this.pausePending();
    }

    public void catchUpPause(IntegratedServer server, boolean paused)
    {
        if (!this.needsPauseCatchup(paused) || !this.takePauseRequest(server)) return;
        this.savePause(server, "Missed-edge");
    }

    private void savePause(IntegratedServer server, String timing)
    {
        long started = Util.getEpochTimeMs();
        try
        {
            if (!this.flushCheckpoint(server.syncChunkWrites(), () -> server.saveAll(true, true, true)))
            {
                this.storageFailure();
                WorldSwitcher.LOG.warn("{} pause save failed; cannot leave this world", timing);
                return;
            }
            this.verifyPause(server, started);
            WorldSwitcher.LOG.info("{} pause checkpoint: verified {}", timing, this.pausedSave != null);
        }
        catch (RuntimeException error)
        {
            this.storageFailure();
            WorldSwitcher.LOG.error("{} pause save failed; cannot leave this world", timing, error);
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
            long revision = this.startVerification();
            this.verified(revision, WorldProtection.verifyPause(server, started));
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
        this.lastDeparture = Util.getMeasuringTimeMs();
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
            var hold = this.switchHold;
            if (hold != null && !hold.isCompletedExceptionally())
            {
                hold.complete(null);
                return true;
            }
            this.insideTick = true;
            this.idleSaves.reset();
            if ((this.pausedSave != null || this.earlyPause != null) && !MinecraftClient.getInstance().isPaused())
            {
                this.pausedSave = null;
                this.earlyPause = null;
            }
            // A pause tick is about to save. Do not expand the watch set or start generating
            // spawn chunks immediately before the save drains all outstanding work.
            if (this.landing != null && !MinecraftClient.getInstance().isPaused())
            {
                if (this.resumeLanding)
                {
                    this.landing.resume(server, this.deferredSpawn);
                    this.deferredSpawn = false;
                    this.resumeLanding = false;
                }
                if (this.landing.tickActive(this.storageBusy())) this.landing = null;
            }
            if (!this.streamSettled && (this.landing == null || this.landing.streamReady())) this.streamSettled = true;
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
                if ((this.trimTicks > 0 || this.keepSpawn) && yieldTrim(this.landingPercent, WorldSelections.headroom())) return true;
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
        this.earlyPause = null;
        this.nextSpaceCheck = 0;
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
