package com.movablecamera.client.world;

import net.minecraft.client.MinecraftClient;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.world.level.storage.LevelStorage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;

import static com.movablecamera.client.world.WorldSwitcher.task;

/** One slot owns a save session from reservation until vanilla transfers or closes it. */
final class WorldJob
{
    enum State { QUEUED, PROTECT, BACKUP, PACKS, TERRAIN, READY, STOPPING, FAILED }

    final String id;
    final boolean direct;
    State state = State.QUEUED;
    IntegratedServer server;
    Text error;
    WorldProtection.Entry preview;
    private CompletableFuture<WorldProtection.Entry> inspecting;
    private volatile boolean cancelled;
    private volatile int percent;
    private long started;
    private CompletableFuture<WorldBackup.Stage> seeding;
    private WorldSlot foreground;
    private CompletableFuture<Void> sealing;
    private CompletableFuture<WorldProtection.Target> reserving;
    private WorldProtection.Target target;
    private LocalWorld.Loading loading;

    WorldJob(String id, boolean direct)
    {
        this.id = id;
        this.direct = direct;
    }

    static WorldJob returning(IntegratedServer previous)
    {
        WorldJob job = new WorldJob(WorldProtection.id(previous), false);
        job.server = previous;
        job.state = State.TERRAIN;
        job.started = Util.getMeasuringTimeMs();
        return job;
    }

    int progress()
    {
        if (this.state == State.READY) return 100;
        if (this.state == State.TERRAIN && this.server != null) return 65 + WorldSlot.of(this.server).progress() * 34 / 100;
        return this.percent;
    }

    private void progress(int value)
    {
        if (this.cancelled) throw new CancellationException();
        this.percent = Math.max(this.percent, value);
    }

    boolean pending()
    {
        return this.state != State.FAILED && this.state != State.READY && this.state != State.STOPPING;
    }

    void start(IntegratedServer source, LevelStorage storage) throws Exception
    {
        if (!this.direct)
        {
            WorldProtection.checkHeap();
            WorldProtection.compatible(source);
        }
        if (WorldBackup.available(WorldSlot.of(source).backup))
        {
            this.reserve(source, storage);
            return;
        }
        this.state = State.PROTECT;
        this.foreground = WorldSlot.of(source);
        String current = WorldProtection.id(source);
        this.seeding = task(Util.getIoWorkerExecutor(), () ->
        {
            Path path = WorldBackup.resolve(storage.getSavesDirectory(), current);
            var stage = new WorldBackup.Stage(path, storage.getBackupsDirectory(), p -> this.progress(p / 4));
            try
            {
                this.foreground.trackSeed(stage);
                stage.seed();
                return stage;
            }
            catch (Throwable failure)
            {
                this.foreground.trackSeed(null);
                stage.close();
                throw failure;
            }
        });
    }

    private void reserve(IntegratedServer source, LevelStorage storage)
    {
        this.state = State.BACKUP;
        Path current = WorldProtection.root(source);
        // Freeze the foreground pack IDs here; the I/O worker must not inspect the live server.
        Set<String> preloadPacks = this.direct ? null : Set.copyOf(source.getSaveProperties().getDataConfiguration().dataPacks().getEnabled());
        this.reserving = task(Util.getIoWorkerExecutor(), () ->
            new WorldProtection.Target(storage, current, this.id, preloadPacks, p -> this.progress(25 + p * 30 / 100)));
    }

    /** Called once per client tick. Keep file reads off both the game and server threads. */
    void advance(MinecraftClient client, WorldSwitcher switcher) throws Exception
    {
        IntegratedServer source = client.getServer();
        LevelStorage storage = client.getLevelStorage();
        if (this.state == State.PROTECT)
        {
            if (!this.seeding.isDone()) return;
            if (this.sealing == null)
            {
                var stage = this.seeding.join();
                // A paused editor still owns a FILM_EDITOR action player. Stop it only
                // for the checked seal, leaving the dashboard and its undo stack alive.
                var panel = FilmTransitionCoordinator.currentPanel();
                if (panel != null && (panel.isRunning() || panel.isFlying() || FilmTransitionCoordinator.recording(panel))) return;
                var editor = EditorCheckpoint.pause(client, source);
                try
                {
                    var barrier = switcher.afterFilmPackets(source);
                    if (editor != null) barrier = CompletableFuture.allOf(barrier, task(Util.getIoWorkerExecutor(), () ->
                    {
                        editor.receipt().verify(editor.root());
                        return null;
                    }));
                    this.sealing = barrier.thenCompose(ignored -> task(source, () ->
                    {
                        this.progress(24);
                        WorldProtection.checkpoint(source, storage, stage);
                        return null;
                    }));
                }
                finally
                {
                    if (editor != null)
                    {
                        if (this.sealing == null) editor.resume(client);
                        else this.sealing.whenComplete((v, failure) -> client.execute(() -> editor.resume(client)));
                    }
                }
            }
            if (!this.sealing.isDone()) return;
            this.sealing.join();
            this.foreground.trackSeed(null);
            this.foreground = null;
            this.seeding = null;
            this.sealing = null;
            this.reserve(source, storage);
        }
        if (this.state == State.BACKUP && this.reserving.isDone())
        {
            this.target = this.reserving.join();
            this.reserving = null;
            if (this.direct)
            {
                switcher.open(client, this.target);
                this.target = null;
                return;
            }
            WorldProtection.checkHeap();
            this.progress(56);
            this.state = State.PACKS;
            this.loading = new LocalWorld.Loading(source, this.target.session);
        }
        if (this.state == State.PACKS && this.loading.pump())
        {
            var prepared = this.loading;
            this.loading = null;
            int radius = WorldSelections.radius(client.options.getViewDistance().getValue(), WorldSelections.headroom());
            this.server = LocalWorld.preload(client, this.target, prepared, radius);
            this.target = null;
            this.state = State.TERRAIN;
            this.started = Util.getMeasuringTimeMs();
        }
    }

    void checkServer(boolean primeSpawn) throws Exception
    {
        if (!WorldSlot.alive(this.server)) throw new WorldProtection.Blocked("failed");
        var slot = WorldSlot.of(this.server);
        slot.checkStorage();
        if (slot.warmupFailed()) throw new WorldProtection.Blocked("invalid");
        if (this.state != State.TERRAIN) return;
        if (this.server.isLoading() && slot.progress() == 100)
        {
            if (this.inspecting == null)
            {
                IntegratedServer destination = this.server;
                this.inspecting = task(destination, () ->
                {
                    WorldProtection.checkStandby(destination);
                    if (primeSpawn && !this.cancelled) slot.primeSpawn(destination);
                    String name = destination.getSaveProperties().getLevelName();
                    return new WorldProtection.Entry(this.id, name, 0, null, WorldProtection.icon(WorldProtection.root(destination)));
                });
            }
            if (this.inspecting.isDone())
            {
                this.preview = this.inspecting.join();
                this.inspecting = null;
                this.state = State.READY;
            }
        }
        if (this.state != State.READY && Util.getMeasuringTimeMs() - this.started > 180000)
            throw new WorldProtection.Blocked("warm_timeout");
    }

    void cancel()
    {
        if (this.cancelled) return;
        this.cancelled = true;
        this.state = State.STOPPING;
        if (this.server != null) WorldSwitcher.stop(this.server);
    }

    /** Wait for the resource owner to finish before unlocking a cancelled save. */
    boolean drained()
    {
        if (this.server != null)
        {
            if (!this.server.isStopping()) return false;
            this.server = null;
        }
        if (this.loading != null)
        {
            if (!this.loading.pump()) return false;
            this.loading.data.thenAccept(data -> data.close());
            this.loading = null;
        }
        if (this.target != null)
        {
            close(this.target);
            this.target = null;
        }
        if (this.reserving != null)
        {
            if (!this.reserving.isDone()) return false;
            this.reserving.thenAccept(WorldJob::close);
            this.reserving = null;
        }
        if (this.seeding != null)
        {
            if (!this.seeding.isDone() || this.sealing != null && !this.sealing.isDone()) return false;
            this.foreground.trackSeed(null);
            this.foreground = null;
            this.seeding.thenAccept(WorldJob::close);
            this.seeding = null;
            this.sealing = null;
        }
        return true;
    }

    void onDisconnect(MinecraftClient client)
    {
        if (this.server != null && this.server == client.getServer() && client.world != null) return;
        this.cancel();
        if (this.seeding != null)
        {
            var seed = this.seeding;
            this.foreground.trackSeed(null);
            if (this.sealing == null || this.sealing.isDone() || !WorldSlot.alive(client.getServer())) seed.thenAccept(WorldJob::close);
            else this.sealing.whenComplete((ignored, failure) -> seed.thenAccept(WorldJob::close));
            this.seeding = null;
        }
        if (this.reserving != null)
        {
            this.reserving.thenAccept(WorldJob::close);
            this.reserving = null;
        }
        client.runTasks(this::drained);
    }

    private static void close(AutoCloseable resource)
    {
        try { resource.close(); }
        catch (Exception error) { WorldSwitcher.LOG.error("Could not close pending world resources", error); }
    }
}
