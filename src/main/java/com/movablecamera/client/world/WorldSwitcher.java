package com.movablecamera.client.world;

import com.movablecamera.client.ExportGuard;
import com.movablecamera.client.PlacementStage;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.film.FrozenFilmController;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.network.ClientConnection;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Client-thread coordinator. Only one operation owns a destination session at a time. */
public final class WorldSwitcher implements ClientModInitializer
{
    static final Logger LOG = LoggerFactory.getLogger("movablecamera/worlds");
    private static final Identifier SAVE_BARRIER = new Identifier("movablecamera", "save_barrier");
    private record Barrier(IntegratedServer server, int id, CompletableFuture<Void> received) {}
    private volatile Barrier pending;
    private int sequence;
    enum Phase { EMPTY, BACKUP, PRELOADING, READY, SAVING, LOGOUT, LOGIN, RETURNING, CLOSING }
    Phase phase = Phase.EMPTY;
    String targetName = "";
    Text error;
    private IntegratedServer owner;
    private IntegratedServer background;
    private boolean preload;
    private CompletableFuture<WorldProtection.Target> preparing;
    private CompletableFuture<Void> checkpoint;
    private ClientConnection login;
    private long deadline;

    @Override
    public void onInitializeClient()
    {
        WorldSlot.registerStorageTracking();
        ServerPlayNetworking.registerGlobalReceiver(SAVE_BARRIER, (server, player, handler, buf, sender) ->
        {
            Barrier barrier = this.pending;
            if (barrier != null && server == barrier.server() && server.isHost(player.getGameProfile())
                && buf.readableBytes() == Integer.BYTES && buf.readInt() == barrier.id()) barrier.received().complete(null);
        });
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> WorldSwitchScreen.addButton(client, screen, this));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(this::closeAll);
    }

    /** BBS sends a film as multiple ordered packets. Wait for its final write on the same local channel. */
    private CompletableFuture<Void> afterFilmPackets(IntegratedServer server)
    {
        Barrier barrier = new Barrier(server, ++this.sequence, new CompletableFuture<>());
        this.pending = barrier;
        var buffer = PacketByteBufs.create();
        buffer.writeInt(barrier.id());
        ClientPlayNetworking.send(SAVE_BARRIER, buffer);
        return barrier.received().orTimeout(15, TimeUnit.SECONDS);
    }

    static boolean available(MinecraftClient client)
    {
        return client.world != null && client.player != null && client.isInSingleplayer() && !client.isDemo()
            && WorldSlot.alive(client.getServer()) && !client.getServer().isRemote();
    }

    private static void checkClient(MinecraftClient client) throws WorldProtection.Blocked
    {
        if (!available(client) || !(client.currentScreen instanceof WorldSwitchScreen)) throw new WorldProtection.Blocked("local");
        var films = BBSModClient.getFilms();
        if (PlacementStage.isActive() || ExportGuard.suppressesEditingOverlays() || BBSModClient.isVideoExportDelayPending()
            || films.getRecorder() != null || films.getControllers().stream().anyMatch(controller -> !(controller instanceof FrozenFilmController)))
        {
            throw new WorldProtection.Blocked("busy");
        }
    }

    private static <T> CompletableFuture<T> task(Executor executor, Callable<T> work)
    {
        return CompletableFuture.supplyAsync(() ->
        {
            try { return work.call(); }
            catch (Exception error) { throw new CompletionException(error); }
        }, executor);
    }

    void prepare(MinecraftClient client, WorldProtection.Entry entry, boolean preload)
    {
        if (this.phase != Phase.EMPTY || entry.issue() != null) return;
        try
        {
            checkClient(client);
            if (preload) WorldProtection.checkHeap();
            IntegratedServer source = client.getServer();
            var storage = client.getLevelStorage();
            var path = WorldProtection.root(source);
            this.owner = source;
            this.targetName = entry.id();
            this.preload = preload;
            this.error = null;
            this.phase = Phase.BACKUP;
            this.preparing = this.afterFilmPackets(source).thenCompose(received -> task(source, () ->
            {
                if (preload) WorldProtection.compatible(source);
                WorldProtection.checkpoint(source, storage, true);
                return null;
            })).thenCompose(ignored -> task(Util.getIoWorkerExecutor(), () -> new WorldProtection.Target(storage, path, entry.id())));
        }
        catch (Exception failure) { this.fail(failure); }
    }

    void swap(MinecraftClient client)
    {
        if (this.phase != Phase.READY) return;
        try
        {
            checkClient(client);
            if (client.getServer() != this.owner) throw new WorldProtection.Blocked("local");
            IntegratedServer source = this.owner;
            IntegratedServer target = this.background;
            this.error = null;
            this.phase = Phase.SAVING;
            this.checkpoint = this.afterFilmPackets(source).thenCompose(received -> task(target, () ->
            {
                WorldProtection.checkStandby(target);
                WorldSlot slot = WorldSlot.of(target);
                if (slot.address == null) slot.address = target.getNetworkIo().bindLocal();
                return target.getSaveProperties().getDataConfiguration().dataPacks().getEnabled();
            })).thenCompose(packs -> task(source, () ->
            {
                WorldProtection.compatible(source);
                if (!packs.equals(source.getSaveProperties().getDataConfiguration().dataPacks().getEnabled()))
                    throw new WorldProtection.Blocked("packs");
                WorldProtection.checkpoint(source, client.getLevelStorage(), false);
                return null;
            }));
        }
        catch (Exception failure) { this.fail(failure); }
    }

    private void tick(MinecraftClient client)
    {
        if (this.phase == Phase.EMPTY) return;
        try
        {
            if (this.phase == Phase.LOGOUT || this.phase == Phase.LOGIN || this.phase == Phase.RETURNING)
            {
                this.handoff(client);
                return;
            }
            if (this.owner != client.getServer() || !available(client))
            {
                this.closeAll(client);
                return;
            }
            switch (this.phase)
            {
                case BACKUP ->
                {
                    if (this.preparing.isDone()) this.start(client);
                }
                case PRELOADING, READY ->
                {
                    if (!WorldSlot.alive(this.background)) throw new WorldProtection.Blocked("failed");
                    if (this.phase == Phase.PRELOADING && this.background.isLoading())
                    {
                        WorldSlot.of(this.background).checkStorage();
                        this.phase = Phase.READY;
                        client.player.sendMessage(WorldSwitchScreen.text("ready", this.targetName), true);
                    }
                }
                case SAVING ->
                {
                    if (!WorldSlot.alive(this.background)) throw new WorldProtection.Blocked("failed");
                    if (this.checkpoint.isDone()) this.leave(client);
                }
                case CLOSING ->
                {
                    if (this.background.isStopping()) this.reset();
                }
            }
        }
        catch (Exception failure)
        {
            if (this.phase == Phase.LOGOUT || this.phase == Phase.LOGIN || this.phase == Phase.RETURNING) this.restore(client, failure);
            else this.fail(failure);
        }
    }

    private void start(MinecraftClient client) throws Exception
    {
        this.pending = null;
        var completed = this.preparing;
        this.preparing = null;
        try (WorldProtection.Target target = completed.join())
        {
            checkClient(client);
            if (this.preload)
            {
                WorldProtection.checkHeap();
                this.background = LocalWorld.preload(client, this.owner, target);
                this.phase = Phase.PRELOADING;
            }
            else
            {
                this.reset();
                LocalWorld.load(client, target);
            }
        }
    }

    private void leave(MinecraftClient client) throws Exception
    {
        this.pending = null;
        this.checkpoint.join();
        this.checkpoint = null;
        checkClient(client);
        WorldSlot slot = WorldSlot.of(this.owner);
        slot.address = client.getNetworkHandler().getConnection().getAddress();
        if (slot.address == null) throw new WorldProtection.Blocked("failed");
        this.phase = Phase.LOGOUT;
        this.deadline = Util.getMeasuringTimeMs() + 30000;
        slot.beginLogout();
        LocalWorld.disconnect(client, true);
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
            this.login = LocalWorld.join(client, this.background);
            this.phase = Phase.LOGIN;
            return;
        }
        if (client.getServer() != destination || !this.login.isOpen()) throw new WorldProtection.Blocked("failed");
        if (client.world == null || client.player == null) return;
        if (client.getNetworkHandler().getConnection() != this.login) throw new WorldProtection.Blocked("failed");
        WorldSlot slot = WorldSlot.of(destination);
        if (!returning) slot.checkStorage();
        slot.entered();
        if (returning)
        {
            client.player.sendMessage(WorldSwitchScreen.text("returned"), false);
            this.reset();
            return;
        }
        IntegratedServer previous = this.owner;
        this.owner = this.background;
        this.background = previous;
        this.targetName = WorldProtection.id(previous);
        this.login = null;
        this.phase = Phase.READY;
    }

    private void restore(MinecraftClient client, Exception failure)
    {
        LOG.error("World handoff failed. Returning to the last checkpoint", failure);
        if (this.login != null) this.login.disconnect(Text.translatable("disconnect.genericReason", failure.getMessage()));
        LocalWorld.clearLogin(client);
        stop(this.background);
        try
        {
            // A failed login may already have selected the other film directory. Finish its teardown first.
            if (this.background != null) client.runTasks(this.background::isStopping);
            if (this.phase != Phase.RETURNING && WorldSlot.alive(this.owner) && WorldSlot.of(this.owner).loggedOut())
            {
                this.background = null;
                this.phase = Phase.RETURNING;
                this.deadline = Util.getMeasuringTimeMs() + 30000;
                this.login = LocalWorld.join(client, this.owner);
                return;
            }
        }
        catch (Exception recovery)
        {
            LOG.error("Could not reconnect to the previous world", recovery);
        }
        this.finish(client, this.owner);
        client.setScreen(new TitleScreen());
        this.reset();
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

    private void fail(Exception failure)
    {
        this.pending = null;
        this.checkpoint = null;
        Throwable cause = failure instanceof CompletionException ? failure.getCause() : failure;
        LOG.warn("World operation stopped during {} for {}", this.phase, this.targetName, cause);
        this.error = failureMessage(cause);
        if (this.background == null) this.reset();
        else if ((this.phase == Phase.READY || this.phase == Phase.SAVING) && WorldSlot.alive(this.background)) this.phase = Phase.READY;
        else
        {
            this.phase = Phase.CLOSING;
            stop(this.background);
        }
    }

    void release()
    {
        if (this.phase != Phase.READY && this.phase != Phase.PRELOADING) return;
        this.error = null;
        this.phase = Phase.CLOSING;
        stop(this.background);
    }

    private static void stop(IntegratedServer server)
    {
        if (WorldSlot.alive(server)) server.execute(() -> server.stop(false));
    }

    private void closeAll(MinecraftClient client)
    {
        if (this.preparing != null) this.preparing.thenAccept(target ->
        {
            try { target.close(); }
            catch (IOException error) { LOG.error("Could not close pending session", error); }
        });
        // Close dormant worlds before vanilla shuts down the shared I/O executors.
        this.finish(client, this.background);
        this.finish(client, this.owner);
        this.reset();
    }

    private void finish(MinecraftClient client, IntegratedServer server)
    {
        if (server == null || (server == client.getServer() && client.world != null)) return;
        stop(server);
        client.runTasks(server::isStopping);
    }

    private void reset()
    {
        this.phase = Phase.EMPTY;
        this.pending = null;
        this.targetName = "";
        this.preparing = null;
        this.checkpoint = null;
        this.login = null;
        this.owner = null;
        this.background = null;
    }
}
