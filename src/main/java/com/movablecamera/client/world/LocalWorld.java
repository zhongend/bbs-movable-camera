package com.movablecamera.client.world;

import com.mojang.serialization.Lifecycle;
import com.movablecamera.client.world.mixin.ClientAccess;
import com.movablecamera.client.world.mixin.ServerAccess;
import com.movablecamera.client.world.mixin.ServerLoaderAccess;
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
import net.minecraft.resource.DataConfiguration;
import net.minecraft.resource.ResourcePackManager;
import net.minecraft.resource.VanillaDataPackProvider;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.SaveLoader;
import net.minecraft.server.WorldGenerationProgressLogger;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.text.Text;
import net.minecraft.util.ApiServices;
import net.minecraft.util.WorldSavePath;
import net.minecraft.world.level.storage.LevelStorage;

import java.nio.file.Files;
import java.time.Duration;
import java.util.Optional;

/** Boundaries between vanilla world loading, server ownership and the in-memory login channel. */
public final class LocalWorld
{
    public interface ReservedLoader
    {
        void movablecamera$reserve(LevelStorage.Session session);
    }

    static IntegratedServer preload(MinecraftClient client, IntegratedServer owner, WorldProtection.Target target) throws Exception
    {
        WorldProtection.compatible(owner);
        LevelStorage.Session session = target.session;
        ResourcePackManager packs = VanillaDataPackProvider.createManager(session);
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
        ServerLoaderAccess loader = (ServerLoaderAccess) client.createIntegratedServerLoader();
        SaveLoader data = loader.movablecamera$load(session, false, packs);
        try
        {
            if (data.saveProperties().getLifecycle() != Lifecycle.stable()
                || data.saveProperties().getGeneratorOptions().isLegacyCustomizedType()) throw new WorldProtection.Blocked("version");
            ApiServices services = ApiServices.create(((ClientAccess) client).movablecamera$authentication(), client.runDirectory);
            IntegratedServer server = MinecraftServer.startServer(thread ->
            {
                thread.setName("Movable Camera - " + session.getDirectoryName());
                thread.setPriority(Thread.NORM_PRIORITY - 1);
                IntegratedServer standby = new IntegratedServer(thread, client, session, packs, data, services, WorldGenerationProgressLogger::new)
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
        // Vanilla waits for a bound server's thread to terminate. A retained server stays alive.
        if (retain) ((ClientAccess) client).movablecamera$server(null);
        client.disconnect(new MessageScreen(Text.translatable("menu.savingLevel")));
    }

    static void clearLogin(MinecraftClient client)
    {
        // A failed login can leave a pending connection but no ClientWorld. Vanilla only
        // clears integratedServerRunning on the path that has already created a world.
        ClientAccess access = (ClientAccess) client;
        access.movablecamera$connection(null);
        access.movablecamera$server(null);
        access.movablecamera$running(false);
        client.disconnect(new MessageScreen(WorldSwitchScreen.text("returning")));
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

    static ClientConnection join(MinecraftClient client, IntegratedServer server)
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
            slot.beginLogin();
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
