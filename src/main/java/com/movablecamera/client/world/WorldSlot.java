package com.movablecamera.client.world;

import com.movablecamera.client.world.mixin.ActionManagerAccess;
import com.movablecamera.client.world.mixin.LevelPropertiesAccess;
import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.actions.ActionManager;
import mchorse.bbs_mod.network.ServerNetwork;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.server.world.ServerWorld;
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
    private volatile boolean failed;
    private volatile boolean storageFailed;
    private boolean discarding;
    private final Map<StorageIoWorker, Map<ChunkPos, Optional<NbtCompound>>> staged = new IdentityHashMap<>();
    private int trimTicks;
    private volatile boolean visited = true;
    Path backup;
    SocketAddress address;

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

    /** Chunk, POI and entity writes share the worker API but have independent coordinate spaces. */
    public boolean stage(StorageIoWorker worker, ChunkPos pos, NbtCompound nbt)
    {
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
        if (this.discarding || this.mode != Mode.JOINING) throw new IllegalStateException("World is not joining");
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

    void beginLogout()
    {
        this.mode = Mode.LOGGING_OUT;
    }

    boolean loggedOut()
    {
        return this.mode == Mode.LOGGED_OUT;
    }

    public boolean consumeLogout(IntegratedServer server)
    {
        if (this.mode != Mode.LOGGING_OUT || server.getCurrentPlayerCount() != 0) return false;
        // On the owning server thread, replace the original host NBT used by vanilla on every local login.
        var current = server.getPlayerManager().getUserData();
        if (current == null || current.isEmpty()) return false;
        ((LevelPropertiesAccess) server.getSaveProperties()).movablecamera$playerData(current.copy());
        this.trimTicks = 40;
        this.mode = Mode.LOGGED_OUT;
        return true;
    }

    /** The server loop still pumps its tasks. No simulation, autosaves, BBS playback or render work. */
    public boolean idleTick(IntegratedServer server, BooleanSupplier keepTicking)
    {
        if (this.mode == Mode.ACTIVE) return false;
        if (this.mode == Mode.LOGGING_OUT || this.mode == Mode.JOINING)
        {
            server.getNetworkIo().tick();
        }
        else if (this.trimTicks > 0)
        {
            this.trimTicks--;
            for (ServerWorld world : server.getWorlds()) world.getChunkManager().tick(keepTicking, false);
        }
        return true;
    }

    static void selectFilms(IntegratedServer server)
    {
        ServerNetwork.reset();
        selectFilmFolder.onServerStarted(server);
    }

    void beginLogin()
    {
        if (this.mode != Mode.STANDBY && this.mode != Mode.LOGGED_OUT) throw new IllegalStateException("World is not idle");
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
