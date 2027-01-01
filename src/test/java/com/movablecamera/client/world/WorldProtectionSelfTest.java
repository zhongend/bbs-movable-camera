package com.movablecamera.client.world;

import com.sun.nio.file.ExtendedOpenOption;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.util.Util;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.level.storage.LevelStorage;
import net.minecraft.world.level.storage.SessionLock;
import net.minecraft.world.storage.StorageIoWorker;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Comparator;
import java.util.concurrent.CompletableFuture;
import java.util.zip.ZipFile;

/** Real vanilla NBT and session locks in an isolated temporary saves tree. No game launch. */
public final class WorldProtectionSelfTest
{
    public static void main(String[] args) throws Exception
    {
        SharedConstants.createGameVersion();
        Path temp = Files.createTempDirectory("world-switch-test-").toRealPath();
        try
        {
            preloadWrites(temp);
            WorldSlot live = new WorldSlot();
            live.observe(CompletableFuture.completedFuture(null));
            live.checkStorage();
            live.observe(CompletableFuture.failedFuture(new IOException("simulated asynchronous region write failure")));
            rejected(live::checkStorage);
            Path saves = temp.resolve("saves");
            Path backups = temp.resolve("backups");
            LevelStorage storage = new LevelStorage(saves, backups, LevelStorage.createSymlinkFinder(temp.resolve("allowed")), null);
            Path current = world(saves, "A");
            Path target = world(saves, "B 场景");
            Path broken = Files.createDirectory(saves.resolve("broken"));
            Files.writeString(broken.resolve("level.dat"), "damaged");
            Files.copy(target.resolve("level.dat"), broken.resolve("level.dat_old"));
            var entries = WorldProtection.list(storage, current);
            require(entries.size() == 2 && entries.stream().noneMatch(e -> e.id().equals("A")), "exclude current");
            require(entries.stream().filter(e -> e.issue() == null).map(WorldProtection.Entry::id).toList().equals(java.util.List.of("B 场景")), "read-only list");
            require(Files.readString(broken.resolve("level.dat")).equals("damaged"), "never restore over broken save");
            rejected(() -> WorldBackup.resolve(saves, "../saves/A"));
            rejected(() -> WorldBackup.resolve(saves, target.toString()));
            rejected(() -> WorldBackup.resolve(saves, "missing"));
            rejected(() -> WorldBackup.create(target, current));
            rejected(() -> WorldBackup.create(target, saves.resolve("unintended")));
            require(!Files.exists(saves.resolve("unintended")), "invalid destination must not create a save");
            Path film = Files.createDirectories(target.resolve("bbs/films/第一幕")).resolve("shot.dat");
            Files.writeString(film, "original project");
            try (SessionLock lock = SessionLock.create(target))
            {
                require(WorldProtection.list(storage, current).stream().noneMatch(e -> e.issue() == null), "respect lock");
                voxyBackup(target, backups, film);
                Path first = WorldBackup.create(target, backups);
                Files.writeString(film, "new version");
                Path second = WorldBackup.create(target, backups);
                require(!first.equals(second) && lock.isValid(), "keep snapshots and lock");
                try (ZipFile zip = new ZipFile(first.toFile()))
                {
                    require(zip.getEntry("B 场景/session.lock") == null, "exclude session lock");
                    var entry = zip.getEntry("B 场景/bbs/films/第一幕/shot.dat");
                    require(Arrays.equals(zip.getInputStream(entry).readAllBytes(), "original project".getBytes()), "preserve nested film");
                }
                Files.write(second, new byte[] { 0, 1 });
                rejected(() -> WorldBackup.verify(second, "B 场景"));
                require(Files.readString(film).equals("new version"), "backup failure cannot change source");
            }
            require(!SessionLock.isLocked(target), "released session");
            Files.move(target.resolve("level.dat"), target.resolve("level.dat_old"));
            rejected(() -> WorldBackup.create(target, backups));
            try (var files = Files.list(backups))
            {
                require(files.noneMatch(file -> file.toString().endsWith(".part")), "temporary archive leaked");
            }
            System.out.println("World protection checks passed.");
        }
        finally
        {
            Util.shutdownExecutors();
            try (var paths = Files.walk(temp))
            {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    private static void voxyBackup(Path world, Path backups, Path film) throws IOException
    {
        String storage = "voxy/0123456789abcdef0123456789abcdef/storage";
        Path database = Files.createDirectories(world.resolve(storage));
        Path lock = Files.writeString(database.resolve("LOCK"), "owned by Voxy");
        Files.writeString(database.resolve("CURRENT"), "MANIFEST-000001");
        Files.writeString(database.resolve("000001.sst"), "live data");
        Files.writeString(world.resolve("voxy/config.json"), "{}");
        Files.writeString(Files.createDirectories(world.resolve("bbs/films").resolve(storage)).resolve("LOCK"), "project");
        Files.writeString(Files.createDirectories(world.resolve("region")).resolve("r.0.0.mca"), "region");

        boolean windows = System.getProperty("os.name").startsWith("Windows");
        try (FileChannel held = windows
            ? FileChannel.open(lock, StandardOpenOption.WRITE, ExtendedOpenOption.NOSHARE_READ)
            : FileChannel.open(lock, StandardOpenOption.WRITE))
        {
            if (windows) rejected(() -> Files.readAllBytes(lock));
            try (ZipFile zip = new ZipFile(WorldBackup.create(world, backups).toFile()))
            {
                String root = world.getFileName() + "/";
                require(zip.stream().noneMatch(entry -> entry.getName().startsWith(root + storage + "/")), "partial Voxy database");
                require(zip.getEntry(root + "voxy/config.json") != null, "keep Voxy settings");
                require(zip.getEntry(root + "bbs/films/" + storage + "/LOCK") != null, "keep same-named BBS files");
                require(zip.getEntry(root + "region/r.0.0.mca") != null, "keep world regions");
            }
            require(held.isOpen(), "Voxy still owns its lock");
        }
        require(Files.readString(lock).equals("owned by Voxy"), "preserve Voxy lock");
        if (windows)
        {
            try (FileChannel held = FileChannel.open(film, StandardOpenOption.WRITE, ExtendedOpenOption.NOSHARE_READ))
            {
                rejected(() -> WorldBackup.create(world, backups));
            }
            require(Files.readString(film).equals("original project"), "preserve locked film");
        }
    }

    private static void preloadWrites(Path temp) throws IOException
    {
        ChunkPos pos = new ChunkPos(1, -2);
        NbtCompound original = new NbtCompound();
        original.putString("snapshot", "original");
        NbtCompound changed = new NbtCompound();
        changed.putString("snapshot", "preloaded");
        try (var chunks = new StorageIoWorker(temp.resolve("region"), false, "test-chunks") {};
             var entities = new StorageIoWorker(temp.resolve("entities"), false, "test-entities") {})
        {
            chunks.setResult(pos, original).join();
            entities.setResult(pos, original).join();
            WorldSlot cancelled = new WorldSlot();
            cancelled.suspend();
            require(cancelled.stage(chunks, pos, changed), "defer chunk update");
            require(cancelled.stage(entities, pos, null), "defer entity deletion");
            require(cancelled.staged(chunks, pos).orElseThrow().equals(changed), "read pending data");
            require(cancelled.staged(entities, pos).isEmpty(), "separate region and entity data");
            cancelled.beginLogin();
            cancelled.discardUnvisited();
            require(cancelled.stage(chunks, pos, null) && cancelled.staged(chunks, pos) == null, "discard shutdown writes");
            require(chunks.readChunkData(pos).join().orElseThrow().equals(original), "failed join kept chunk");
            require(entities.readChunkData(pos).join().orElseThrow().equals(original), "failed join kept entities");

            WorldSlot joined = new WorldSlot();
            joined.suspend();
            joined.stage(chunks, pos, changed);
            joined.beginLogin();
            joined.entered();
            chunks.completeAll(true).join();
            require(chunks.readChunkData(pos).join().orElseThrow().equals(changed), "successful join flushed chunk");
            joined.discardUnvisited();
            require(!joined.stage(chunks, pos, original), "visited world keeps vanilla writes");
        }
    }

    private static Path world(Path saves, String id) throws IOException
    {
        Path world = Files.createDirectory(saves.resolve(id));
        NbtCompound root = new NbtCompound();
        NbtCompound data = new NbtCompound();
        int version = SharedConstants.getGameVersion().getSaveVersion().getId();
        NbtCompound info = new NbtCompound();
        info.putInt("Id", version);
        data.put("Version", info);
        data.putInt("DataVersion", version);
        data.putBoolean("initialized", true);
        data.putString("LevelName", "Same display name");
        data.put("WorldGenSettings", info.copy());
        root.put("Data", data);
        NbtIo.writeCompressed(root, world.resolve("level.dat").toFile());
        return world;
    }

    private interface Operation { void run() throws IOException; }

    private static void rejected(Operation op) throws IOException
    {
        try { op.run(); }
        catch (IOException expected) { return; }
        throw new AssertionError("Unsafe operation accepted");
    }

    private static void require(boolean value, String message)
    {
        if (!value) throw new AssertionError(message);
    }
}
