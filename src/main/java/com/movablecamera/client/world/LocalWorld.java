package com.movablecamera.client.world;

import com.mojang.serialization.Lifecycle;
import com.movablecamera.client.world.mixin.ClientAccess;
import com.movablecamera.client.world.mixin.ServerAccess;
import net.minecraft.block.entity.SkullBlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.QuickPlayLogger;
import net.minecraft.client.gui.screen.MessageScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.network.ClientLoginNetworkHandler;
import net.minecraft.client.report.ReporterEnvironment;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkState;
import net.minecraft.network.packet.c2s.handshake.HandshakeC2SPacket;
import net.minecraft.network.packet.c2s.login.LoginHelloC2SPacket;
import net.minecraft.nbt.NbtOps;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryOps;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.resource.ResourcePackManager;
import net.minecraft.resource.VanillaDataPackProvider;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.SaveLoader;
import net.minecraft.server.SaveLoading;
import net.minecraft.server.WorldGenerationProgressLogger;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.text.Text;
import net.minecraft.util.ApiServices;
import net.minecraft.util.Util;
import net.minecraft.util.WorldSavePath;
import net.minecraft.world.SaveProperties;
import net.minecraft.world.level.storage.LevelStorage;

import java.nio.file.Files;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Boundaries between vanilla world loading, server ownership and the in-memory login channel. */
public final class LocalWorld
{
    private static boolean detaching;
    private static Runnable pendingRenderCleanup;
    private static long cacheDeadline;

    public static boolean detaching()
    {
        return detaching;
    }

    /** Voxy keeps reusable GPU allocations in a process-wide free list. Only defer
     * clearing that free list, never shutdown of a session, its database or its workers. */
    public static void clearRenderCache(Runnable cleanup)
    {
        if (detaching && pendingRenderCleanup == null)
        {
            // A stable arrival can take these buffers from Voxy's own free list. A stalled
            // or cancelled recovery must not reserve GPU memory indefinitely.
            pendingRenderCleanup = cleanup;
            cacheDeadline = Util.getMeasuringTimeMs() + 10000;
        }
        else cleanup.run();
    }

    static void expireRenderCache()
    {
        if (pendingRenderCleanup != null && Util.getMeasuringTimeMs() >= cacheDeadline) finishTransition();
    }

    static void finishTransition()
    {
        Runnable cleanup = pendingRenderCleanup;
        pendingRenderCleanup = null;
        if (cleanup == null) return;
        // An optional renderer cleanup cannot roll back an already committed player login.
        try { cleanup.run(); }
        catch (RuntimeException error) { WorldSwitcher.LOG.warn("Failed to release unused render buffers", error); }
    }

    public interface ReservedLoader
    {
        void movablecamera$reserve(LevelStorage.Session session);
    }

    /** Vanilla's synchronous loader pumps the client event loop until completion. Spread the
     * apply tasks over frames instead, retaining ownership even when disconnect clears client tasks. */
    static final class Loading
    {
        final ResourcePackManager packs;
        final CompletableFuture<SaveLoader> data;
        private final ConcurrentLinkedQueue<Runnable> apply = new ConcurrentLinkedQueue<>();

        Loading(IntegratedServer owner, LevelStorage.Session session) throws Exception
        {
            WorldProtection.compatible(owner);
            this.packs = VanillaDataPackProvider.createManager(session);
            DataConfiguration saved = checkPacks(owner, session, this.packs);
            var config = new SaveLoading.ServerConfig(new SaveLoading.DataPacks(this.packs, saved, false, false),
                CommandManager.RegistrationEnvironment.INTEGRATED, 2);
            this.data = SaveLoading.<SaveProperties, SaveLoader>load(config, context ->
            {
                var ops = RegistryOps.of(NbtOps.INSTANCE, context.worldGenRegistryManager());
                var dimensions = context.dimensionsRegistryManager().get(RegistryKeys.DIMENSION);
                var level = session.readLevelProperties(ops, context.dataConfiguration(), dimensions,
                    context.worldGenRegistryManager().getRegistryLifecycle());
                if (level == null) throw new IllegalStateException("Missing world data");
                return new SaveLoading.LoadContext<>(level.getFirst(), level.getSecond().toDynamicRegistryManager());
            }, SaveLoader::new, Util.getMainWorkerExecutor(), this.apply::add);
        }

        boolean pump()
        {
            long end = System.nanoTime() + 4000000L;
            Runnable task;
            while ((task = this.apply.poll()) != null)
            {
                task.run();
                if (System.nanoTime() >= end) break;
            }
            return this.data.isDone();
        }
    }

    private static DataConfiguration checkPacks(IntegratedServer owner, LevelStorage.Session session, ResourcePackManager packs) throws Exception
    {
        DataConfiguration saved = session.getDataPackSettings();
        if (saved == null || Files.exists(session.getDirectory(WorldSavePath.ROOT).resolve("resources.zip")))
        {
            throw new WorldProtection.Blocked("packs");
        }
        // Static block/item tags are shared in 1.20.1. Resolve packs before applying any registry changes.
        DataConfiguration resolved = MinecraftServer.loadDataPacks(packs, saved.dataPacks(), false, saved.enabledFeatures())
            .withFeaturesAdded(saved.enabledFeatures());
        DataConfiguration current = owner.getSaveProperties().getDataConfiguration();
        if (!current.dataPacks().getEnabled().equals(resolved.dataPacks().getEnabled())
            || !current.enabledFeatures().equals(resolved.enabledFeatures())
            || !resolved.dataPacks().getEnabled().containsAll(saved.dataPacks().getEnabled()))
        {
            throw new WorldProtection.Blocked("packs");
        }
        return saved;
    }

    static IntegratedServer preload(MinecraftClient client, WorldProtection.Target target, Loading loading, int radius) throws Exception
    {
        LevelStorage.Session session = target.session;
        SaveLoader data = loading.data.join();
        try
        {
            if (data.saveProperties().getLifecycle() != Lifecycle.stable()
                || data.saveProperties().getGeneratorOptions().isLegacyCustomizedType()) throw new WorldProtection.Blocked("version");
            ApiServices services = ApiServices.create(((ClientAccess) client).movablecamera$authentication(), client.runDirectory);
            IntegratedServer server = MinecraftServer.startServer(thread ->
            {
                thread.setName("Movable Camera - " + session.getDirectoryName());
                thread.setPriority(Thread.NORM_PRIORITY - 1);
                IntegratedServer standby = new IntegratedServer(thread, client, session, loading.packs, data, services, WorldGenerationProgressLogger::new)
                {
                    @Override
                    public void shutdown()
                    {
                        // Vanilla also flushes chunks, POIs and entities in close(), independently of save().
                        WorldSlot.of(this).discardUnvisited();
                        super.shutdown();
                    }

                    @Override
                    public boolean save(boolean quiet, boolean flush, boolean force)
                    {
                        // A failed or cancelled first boot must never replace level.dat with partial state.
                        if (WorldSlot.of(this).unvisited()) return false;
                        return super.save(quiet, flush, force);
                    }
                };
                WorldSlot slot = WorldSlot.of(standby);
                slot.suspend();
                slot.radius(radius);
                slot.backup = target.backup;
                return standby;
            });
            target.transfer();
            return server;
        }
        catch (Throwable error)
        {
            data.close();
            throw error;
        }
    }

    static void disconnect(MinecraftClient client, boolean retain)
    {
        client.world.disconnect();
        if (!retain)
        {
            client.disconnect(new MessageScreen(Text.translatable("menu.savingLevel")));
            return;
        }
        // Detach the server so vanilla does not join its thread. Use the full disconnect()
        // entry point so client mods close the old world's storage before picking a new base path.
        IntegratedServer source = client.getServer();
        // Let the old server remove and save the host while the client tears down its renderer.
        source.execute(() -> WorldSlot.of(source).pumpLogout(source));
        ((ClientAccess) client).movablecamera$server(null);
        detaching = true;
        try { client.disconnect(); }
        finally { detaching = false; }
    }

    static void clearLogin(MinecraftClient client)
    {
        // A failed login can leave a pending connection but no ClientWorld. Vanilla only
        // clears integratedServerRunning on the path that has already created a world.
        ClientAccess access = (ClientAccess) client;
        access.movablecamera$connection(null);
        access.movablecamera$server(null);
        access.movablecamera$running(false);
        client.disconnect();
        client.setScreen(new MessageScreen(WorldSwitchScreen.text("returning")));
    }

    static void load(MinecraftClient client, WorldProtection.Target target) throws Exception
    {
        String id = target.session.getDirectoryName();
        disconnect(client, false);
        // Keep the verified directory locked across the entire vanilla open, including resource pack prompts.
        client.setScreen(new TitleScreen());
        var loader = client.createIntegratedServerLoader();
        ((ReservedLoader) loader).movablecamera$reserve(target.session);
        loader.start(client.currentScreen, id);
        target.transfer();
    }

    static ClientConnection join(MinecraftClient client, IntegratedServer server, boolean returning)
    {
        WorldSlot slot = WorldSlot.of(server);
        ClientAccess access = (ClientAccess) client;
        ClientConnection connection = ClientConnection.connectLocal(slot.address);
        try
        {
            server.getThread().setPriority(Runtime.getRuntime().availableProcessors() > 4 ? 8 : Thread.NORM_PRIORITY);
            SkullBlockEntity.setServices(((ServerAccess) server).movablecamera$services(), client);
            client.ensureAbuseReportContext(ReporterEnvironment.ofIntegratedServer());
            client.getQuickPlayLogger().setWorld(QuickPlayLogger.WorldType.SINGLEPLAYER, WorldProtection.id(server),
                server.getSaveProperties().getLevelName());
            connection.setPacketListener(new ClientLoginNetworkHandler(connection, client, null, null, false, Duration.ZERO, status -> {}));
            access.movablecamera$server(server);
            access.movablecamera$running(true);
            access.movablecamera$connection(connection);
            WorldSlot.selectFilms(server);
            slot.beginLogin(returning);
            connection.send(new HandshakeC2SPacket(slot.address.toString(), 0, NetworkState.LOGIN));
            connection.send(new LoginHelloC2SPacket(client.getSession().getUsername(), Optional.ofNullable(client.getSession().getUuidOrNull())));
            return connection;
        }
        catch (Throwable error)
        {
            connection.disconnect(Text.translatable("disconnect.genericReason", error.getMessage()));
            access.movablecamera$connection(null);
            access.movablecamera$server(null);
            access.movablecamera$running(false);
            throw error;
        }
    }
}
