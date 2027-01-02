package com.movablecamera.client.world;

import com.google.common.util.concurrent.Uninterruptibles;
import com.mojang.serialization.Lifecycle;
import com.movablecamera.client.world.WorldBackup.Stamp;
import com.movablecamera.client.world.mixin.LevelPropertiesAccess;
import com.movablecamera.client.world.mixin.ServerAccess;
import com.movablecamera.client.world.mixin.SessionAccess;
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
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.IntConsumer;
import java.util.zip.GZIPInputStream;

final class WorldProtection
{
    record Entry(String id, String name, long played, String issue, byte[] icon) {}

    /** A verified forced save is reusable only within this server's uninterrupted pause. */
    record PausedSave(int tick, NbtCompound player, Stamp levelFile, Stamp playerFile)
    {
        boolean matches(int currentTick, NbtCompound current, Path root, Path file) throws IOException
        {
            return this.tick == currentTick && this.player.equals(current)
                && this.levelFile.equals(Stamp.read(root.resolve("level.dat"))) && this.playerFile.equals(Stamp.read(file));
        }
    }

    static final class Blocked extends IOException
    {
        Blocked(String reason) { super(reason); }
    }

    private static NbtCompound read(Path file) throws IOException
    {
        try (var bytes = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS);
             var data = new DataInputStream(new BufferedInputStream(new GZIPInputStream(bytes, 8192))))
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
    static List<Entry> list(LevelStorage storage, Path current, Set<String> owned) throws Exception
    {
        List<Entry> entries = new ArrayList<>();
        for (LevelStorage.LevelSave save : storage.getLevelList())
        {
            String id = save.getRootPath();
            try
            {
                Path path = WorldBackup.resolve(storage.getSavesDirectory(), id);
                if (Files.isSameFile(current, path)) continue;
                if (!owned.contains(id) && SessionLock.isLocked(path)) throw new Blocked("locked");
                NbtCompound data = level(path);
                entries.add(new Entry(id, data.getString("LevelName"), data.getLong("LastPlayed"), null, icon(path)));
            }
            catch (Exception e)
            {
                entries.add(new Entry(id, id, 0, e instanceof Blocked ? e.getMessage() : "invalid", null));
            }
        }
        entries.sort(Comparator.comparingLong(Entry::played).reversed().thenComparing(Entry::id));
        return entries;
    }

    static byte[] icon(Path world)
    {
        Path path = world.resolve("icon.png");
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return null;
        try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS))
        {
            byte[] bytes = input.readNBytes(262145);
            if (bytes.length < 33 || bytes.length > 262144) return null;
            var header = java.nio.ByteBuffer.wrap(bytes);
            if (header.getLong() != 0x89504E470D0A1A0AL || header.getInt(12) != 0x49484452
                || header.getInt(16) != 64 || header.getInt(20) != 64) return null;
            return bytes;
        }
        catch (IOException ignored) { return null; }
    }

    static String id(IntegratedServer server)
    {
        return ((ServerAccess) server).movablecamera$session().getDirectoryName();
    }

    static Path root(IntegratedServer server)
    {
        return server.getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize();
    }

    static NbtCompound landingPlayer(IntegratedServer server) throws IOException
    {
        NbtCompound player = server.getSaveProperties().getPlayerData();
        if (player != null) return player;
        var host = server.getHostProfile();
        if (host == null || host.getId() == null) return null;
        Path file = root(server).resolve("playerdata").resolve(host.getId() + ".dat");
        return Files.notExists(file, LinkOption.NOFOLLOW_LINKS) ? null : read(file);
    }

    private static LevelSummary validate(LevelStorage.Session session, Path path) throws IOException
    {
        if (!Files.isSameFile(path, session.getDirectory(WorldSavePath.ROOT))) throw new Blocked("invalid");
        level(path);
        LevelSummary summary = session.getLevelSummary(); // Also checks vanilla's session lock.
        if (summary == null || summary.isUnavailable() || summary.isExperimental() || summary.isDifferentVersion())
        {
            throw new Blocked("version");
        }
        return summary;
    }

    private static void checkLock(IntegratedServer server)
    {
        var session = ((ServerAccess) server).movablecamera$session();
        ((SessionAccess) session).movablecamera$checkLock();
    }

    static PausedSave verifyPause(IntegratedServer server, long started) throws IOException
    {
        Path path = root(server);
        WorldBackup.checkSpace(path);
        // This session was fully validated when it acquired its backup. Check its lock
        // directly; verifySave already parses the new level.dat and verifies the player.
        checkLock(server);
        return verifySave(server, path, started);
    }

    static void checkActive(IntegratedServer server) throws Blocked
    {
        if (!WorldSlot.alive(server) || server.isRemote() || server.getCurrentPlayerCount() != 1
            || !server.isHost(server.getPlayerManager().getPlayerList().get(0).getGameProfile())) throw new Blocked("local");
        if (WorldSlot.busy()) throw new Blocked("busy");
        WorldSlot.of(server).checkStorage();
    }

    private static Path playerFile(IntegratedServer server, Path root)
    {
        String uuid = server.getPlayerManager().getPlayerList().get(0).getUuidAsString();
        return root.resolve("playerdata").resolve(uuid + ".dat");
    }

    /** saveAll's boolean is not an I/O acknowledgement. LevelStorage logs and swallows write errors. */
    private static PausedSave verifySave(IntegratedServer server, Path path, long start) throws IOException
    {
        WorldSlot slot = WorldSlot.of(server);
        slot.checkStorage();
        slot.readingSave = true;
        long began = Util.getMeasuringTimeMs();
        try
        {
            var manager = server.getPlayerManager();
            var player = manager.getUserData();
            if (manager.getPlayerList().size() != 1 || player == null || !player.containsUuid("UUID")
                || !manager.getPlayerList().get(0).getUuid().equals(player.getUuid("UUID"))) throw new Blocked("save");
            return verifyFiles(path, playerFile(server, path), start, server.getTicks(), player, Util.getIoWorkerExecutor());
        }
        finally
        {
            slot.readingSave = false;
            WorldSwitcher.LOG.info("World and player readback took {} ms", Util.getMeasuringTimeMs() - began);
        }
    }

    /** No server state goes to the worker. Both file stamps bracket both reads.
     * A busy or stopped pool leaves the player read to the server thread. */
    static PausedSave verifyFiles(Path path, Path file, long start, int tick, NbtCompound player, Executor executor)
        throws IOException
    {
        if (player == null || player.isEmpty() || !player.containsUuid("UUID")) throw new Blocked("save");
        Stamp levelStamp = Stamp.read(path.resolve("level.dat"));
        Stamp playerStamp = Stamp.read(file);
        var readPlayer = new FutureTask<>(() -> read(file));
        try { executor.execute(readPlayer); }
        catch (RejectedExecutionException rejected) { readPlayer.run(); }
        NbtCompound saved;
        try { saved = level(path); }
        catch (IOException | RuntimeException problem)
        {
            try { finishRead(readPlayer); }
            catch (IOException second) { problem.addSuppressed(second); }
            throw problem;
        }
        NbtCompound disk = finishRead(readPlayer);
        if (saved.getLong("LastPlayed") < start || !player.equals(saved.get("Player"))
            || !disk.containsUuid("UUID") || !disk.getUuid("UUID").equals(player.getUuid("UUID")) || !player.equals(disk)
            || !levelStamp.equals(Stamp.read(path.resolve("level.dat"))) || !playerStamp.equals(Stamp.read(file)))
        {
            throw new Blocked("save");
        }
        return new PausedSave(tick, player.copy(), levelStamp, playerStamp);
    }

    private static NbtCompound finishRead(FutureTask<NbtCompound> readPlayer) throws IOException
    {
        // run() takes over an unstarted job. Always let an open file close before
        // recovery on Windows. Preserve interrupts and refuse the interrupted save.
        readPlayer.run();
        try
        {
            var result = Uninterruptibles.getUninterruptibly(readPlayer);
            if (Thread.currentThread().isInterrupted()) throw new IOException("Player verification interrupted");
            return result;
        }
        catch (ExecutionException failure)
        {
            if (failure.getCause() instanceof IOException io) throw io;
            throw new IOException("Player verification failed", failure.getCause());
        }
    }

    static boolean matchesPause(IntegratedServer server, PausedSave proof) throws IOException
    {
        checkLock(server);
        // A queued edit can mark a live chunk dirty while paused, before setResult
        // has a write to invalidate the proof. Never race a future or wait on it here.
        for (var world : server.getWorlds())
        {
            if (!(world.getChunkManager().threadedAnvilChunkStorage instanceof IdleChunkSaves.Inspection chunks)
                || !chunks.movablecamera$terrainClean()) return false;
        }
        Path path = root(server);
        NbtCompound now = server.getPlayerManager().getPlayerList().get(0).writeNbt(new NbtCompound());
        return proof.matches(server.getTicks(), now, path, playerFile(server, path)) && proof == WorldSlot.of(server).pausedSave;
    }

    static boolean hotCheckpoint(IntegratedServer server, LevelStorage storage) throws IOException
    {
        checkActive(server);
        WorldSlot slot = WorldSlot.of(server);
        PausedSave proof = slot.pausedSave;
        if (!WorldBackup.available(slot.backup)) throw new Blocked("save");
        if (proof != null && matchesPause(server, proof)) return true;
        saveChecked(server, storage, null);
        return false;
    }

    static void checkpoint(IntegratedServer server, LevelStorage storage, WorldBackup.Stage seed) throws IOException
    {
        checkActive(server);
        saveChecked(server, storage, seed);
    }

    private static void saveChecked(IntegratedServer server, LevelStorage storage, WorldBackup.Stage seed) throws IOException
    {
        WorldSlot slot = WorldSlot.of(server);
        Path path = WorldBackup.resolve(storage.getSavesDirectory(), id(server));
        var session = ((ServerAccess) server).movablecamera$session();
        // A parked world already passed the full summary check before becoming READY.
        // Reuse only that metadata check while the exact level file is still present.
        if (seed == null && slot.standbyFile != null && slot.standbyFile.equals(Stamp.read(path.resolve("level.dat"))))
        {
            checkLock(server);
            if (!Files.isSameFile(path, session.getDirectory(WorldSavePath.ROOT))) throw new Blocked("invalid");
            level(path);
        }
        else validate(session, path);
        WorldBackup.checkSpace(path);
        long start = Util.getEpochTimeMs();
        boolean saved = seed != null ? server.saveAll(true, true, true)
            : slot.flushCheckpoint(server.syncChunkWrites(), () -> server.saveAll(true, true, true));
        if (!saved) throw new Blocked("save");
        long revision = slot.startVerification();
        PausedSave proof = verifySave(server, path, start);
        if (seed != null)
        {
            slot.backup = seed.publish();
            WorldSwitcher.LOG.info("Protected {} in {}", path, slot.backup);
        }
        slot.checkStorage();
        if (!WorldBackup.available(slot.backup)) throw new Blocked("save");
        slot.verified(revision, proof);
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
        if (WorldSelections.headroom() < (512L << 20)) throw new Blocked("memory");
    }

    static void checkStandby(IntegratedServer server) throws IOException
    {
        if (!WorldSlot.alive(server) || !server.isLoading() || server.isRemote() || server.getCurrentPlayerCount() != 0)
        {
            throw new Blocked("failed");
        }
        compatible(server);
        WorldSlot slot = WorldSlot.of(server);
        slot.checkStorage();
        if (!WorldBackup.available(slot.backup) || slot.progress() != 100) throw new Blocked("save");
        Path path = root(server);
        WorldBackup.checkSpace(path);
        Stamp level = Stamp.read(path.resolve("level.dat"));
        if (slot.standbyFile == null)
        {
            validate(((ServerAccess) server).movablecamera$session(), path);
            slot.standbyFile = level;
        }
        else
        {
            checkLock(server);
            if (!slot.standbyFile.equals(level)) throw new Blocked("standby_changed");
        }
    }

    /** Owns the target lock until the vanilla server takes ownership. Never unlock another session. */
    static final class Target implements AutoCloseable
    {
        final LevelStorage.Session session;
        final Path backup;
        private boolean transferred;

        Target(LevelStorage storage, Path current, String id, Set<String> preloadPacks, IntConsumer progress) throws Exception
        {
            Path path = WorldBackup.resolve(storage.getSavesDirectory(), id);
            if (Files.isSameFile(path, current) || SessionLock.isLocked(path)) throw new Blocked("locked");
            WorldBackup.checkSpace(path);
            this.session = storage.createSession(id);
            try
            {
                LevelSummary summary = validate(this.session, path);
                // Only reject certain mismatches. Vanilla can add packs during resolution;
                // LocalWorld.checkPacks still checks the resolved order and features before loading.
                if (preloadPacks != null && (Files.exists(path.resolve("resources.zip"))
                    || !preloadPacks.containsAll(summary.getLevelInfo().getDataConfiguration().dataPacks().getEnabled())))
                {
                    throw new Blocked("packs");
                }
                this.backup = WorldBackup.create(path, storage.getBackupsDirectory(), progress);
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
