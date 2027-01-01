package com.movablecamera.client.world;

import com.mojang.serialization.Lifecycle;
import com.movablecamera.client.world.mixin.LevelPropertiesAccess;
import com.movablecamera.client.world.mixin.ServerAccess;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtTagSizeTracker;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.Util;
import net.minecraft.util.WorldSavePath;
import net.minecraft.world.level.storage.LevelStorage;
import net.minecraft.world.level.storage.LevelSummary;
import net.minecraft.world.level.storage.SessionLock;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.zip.GZIPInputStream;

final class WorldProtection
{
    record Entry(String id, String name, long played, String issue) {}

    static final class Blocked extends IOException
    {
        Blocked(String reason) { super(reason); }
    }

    private static NbtCompound read(Path file) throws IOException
    {
        try (var bytes = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS);
             var data = new DataInputStream(new BufferedInputStream(new GZIPInputStream(bytes))))
        {
            NbtCompound root = NbtIo.read(data, new NbtTagSizeTracker(64L << 20));
            if (data.read() != -1) throw new IOException("Trailing data: " + file);
            return root;
        }
    }

    private static NbtCompound level(Path world) throws IOException
    {
        NbtCompound data = read(world.resolve("level.dat")).getCompound("Data");
        int version = SharedConstants.getGameVersion().getSaveVersion().getId();
        if (data.getInt("DataVersion") != version || data.getCompound("Version").getInt("Id") != version
            || !data.getBoolean("initialized") || data.getCompound("WorldGenSettings").isEmpty())
        {
            throw new Blocked("version");
        }
        return data;
    }

    /** Vanilla loadSummaries can rename a damaged level.dat. The picker is strictly read-only. */
    static List<Entry> list(LevelStorage storage, Path current) throws Exception
    {
        List<Entry> entries = new ArrayList<>();
        for (LevelStorage.LevelSave save : storage.getLevelList())
        {
            String id = save.getRootPath();
            try
            {
                Path path = WorldBackup.resolve(storage.getSavesDirectory(), id);
                if (Files.isSameFile(current, path)) continue;
                if (SessionLock.isLocked(path)) throw new Blocked("locked");
                NbtCompound data = level(path);
                entries.add(new Entry(id, data.getString("LevelName"), data.getLong("LastPlayed"), null));
            }
            catch (Exception e)
            {
                entries.add(new Entry(id, id, 0, e instanceof Blocked ? e.getMessage() : "invalid"));
            }
        }
        entries.sort(Comparator.comparingLong(Entry::played).reversed().thenComparing(Entry::id));
        return entries;
    }

    static String id(IntegratedServer server)
    {
        return ((ServerAccess) server).movablecamera$session().getDirectoryName();
    }

    static Path root(IntegratedServer server)
    {
        return server.getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize();
    }

    private static void validate(LevelStorage.Session session, Path path) throws IOException
    {
        if (!Files.isSameFile(path, session.getDirectory(WorldSavePath.ROOT))) throw new Blocked("invalid");
        level(path);
        LevelSummary summary = session.getLevelSummary(); // Also checks vanilla's session lock.
        if (summary == null || summary.isUnavailable() || summary.isExperimental() || summary.isDifferentVersion())
        {
            throw new Blocked("version");
        }
    }

    static void checkActive(IntegratedServer server) throws Blocked
    {
        if (!WorldSlot.alive(server) || server.isRemote() || server.getCurrentPlayerCount() != 1
            || !server.isHost(server.getPlayerManager().getPlayerList().get(0).getGameProfile())) throw new Blocked("local");
        if (WorldSlot.busy()) throw new Blocked("busy");
        WorldSlot.of(server).checkStorage();
    }

    /** saveAll's boolean is not an I/O acknowledgement. LevelStorage logs and swallows write errors. */
    static void checkpoint(IntegratedServer server, LevelStorage storage, boolean backup) throws IOException
    {
        checkActive(server);
        Path path = WorldBackup.resolve(storage.getSavesDirectory(), id(server));
        validate(((ServerAccess) server).movablecamera$session(), path);
        WorldBackup.checkSpace(path);
        long start = Util.getEpochTimeMs();
        if (!server.saveAll(true, true, true)) throw new Blocked("save");
        WorldSlot.of(server).checkStorage();
        NbtCompound player = server.getPlayerManager().getUserData();
        NbtCompound saved = level(path);
        if (player == null || player.isEmpty() || saved.getLong("LastPlayed") < start || !player.equals(saved.get("Player")))
        {
            throw new Blocked("save");
        }
        String uuid = server.getPlayerManager().getPlayerList().get(0).getUuidAsString();
        NbtCompound file = read(path.resolve("playerdata").resolve(uuid + ".dat"));
        if (!file.getUuid("UUID").equals(player.getUuid("UUID")) || !file.getList("Inventory", 10).equals(player.getList("Inventory", 10)))
        {
            throw new Blocked("save");
        }
        WorldSlot slot = WorldSlot.of(server);
        if (backup || slot.backup == null || !Files.isRegularFile(slot.backup, LinkOption.NOFOLLOW_LINKS))
        {
            slot.backup = WorldBackup.create(path, storage.getBackupsDirectory());
            WorldSwitcher.LOG.info("Protected {} in {}", path, slot.backup);
        }
    }

    static void compatible(IntegratedServer server) throws IOException
    {
        if (!WorldSlot.isolated() || !(server.getSaveProperties() instanceof LevelPropertiesAccess)
            || server.getSaveProperties().getLifecycle() != Lifecycle.stable()
            || Files.exists(root(server).resolve("resources.zip"))
            || server.getSaveProperties().getDataConfiguration().dataPacks().getEnabled().stream().anyMatch(id -> id.startsWith("file/")))
        {
            throw new Blocked("packs");
        }
    }

    static void checkHeap() throws Blocked
    {
        Runtime vm = Runtime.getRuntime();
        long headroom = vm.maxMemory() - (vm.totalMemory() - vm.freeMemory());
        if (headroom < (256L << 20)) throw new Blocked("memory");
    }

    static void checkStandby(IntegratedServer server) throws IOException
    {
        if (!WorldSlot.alive(server) || !server.isLoading() || server.isRemote() || server.getCurrentPlayerCount() != 0)
        {
            throw new Blocked("failed");
        }
        compatible(server);
        WorldSlot.of(server).checkStorage();
        Path backup = WorldSlot.of(server).backup;
        if (backup == null || !Files.isRegularFile(backup, LinkOption.NOFOLLOW_LINKS)) throw new Blocked("save");
        WorldBackup.checkSpace(root(server));
        validate(((ServerAccess) server).movablecamera$session(), root(server));
    }

    /** Owns the target lock until the vanilla server takes ownership. Never unlock another session. */
    static final class Target implements AutoCloseable
    {
        final LevelStorage.Session session;
        final Path backup;
        private boolean transferred;

        Target(LevelStorage storage, Path current, String id) throws Exception
        {
            Path path = WorldBackup.resolve(storage.getSavesDirectory(), id);
            if (Files.isSameFile(path, current) || SessionLock.isLocked(path)) throw new Blocked("locked");
            WorldBackup.checkSpace(path);
            this.session = storage.createSession(id);
            try
            {
                validate(this.session, path);
                this.backup = WorldBackup.create(path, storage.getBackupsDirectory());
                WorldSwitcher.LOG.info("Protected {} in {}", path, this.backup);
            }
            catch (Throwable error)
            {
                this.session.close();
                throw error;
            }
        }

        void transfer()
        {
            this.transferred = true;
        }

        @Override
        public void close() throws IOException
        {
            if (!this.transferred)
            {
                this.session.close();
                this.transferred = true;
            }
        }
    }
}
