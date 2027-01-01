package com.movablecamera.client.world;

import net.minecraft.util.math.ChunkPos;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.FileChannel;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntConsumer;
import java.util.zip.CRC32C;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Only publish a complete snapshot under the vanilla session lock. */
final class WorldBackup
{
    private static final long RESERVE = 128L << 20;

    static long checkSpace(Path directory) throws IOException
    {
        long budget = Files.getFileStore(directory).getUsableSpace() - RESERVE;
        if (budget <= 0) throw new IOException("Insufficient free space: " + directory);
        return budget;
    }

    static Path resolve(Path saves, String id) throws IOException
    {
        Path root = saves.toRealPath();
        Path path = root.resolve(id);
        if (id.isBlank() || !root.equals(path.getParent()) || !id.equals(path.getFileName().toString())
            || !Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) || !path.equals(path.toRealPath()))
        {
            throw new IOException("Invalid save directory: " + id);
        }
        regular(path.resolve("level.dat"));
        Path lock = path.resolve("session.lock");
        if (!Files.notExists(lock, LinkOption.NOFOLLOW_LINKS)) regular(lock);
        return path;
    }

    private static BasicFileAttributes regular(Path path) throws IOException
    {
        BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attributes.isRegularFile() || attributes.isOther() || attributes.isSymbolicLink())
        {
            throw new IOException("Unsafe save entry: " + path);
        }
        return attributes;
    }

    private static boolean isVoxyStorage(Path relative)
    {
        // Voxy's RocksDB owns an exclusive LOCK and rotates its other files independently
        // of Minecraft's save barrier. Copying a subset would produce an inconsistent DB.
        return relative.getNameCount() == 3 && relative.startsWith("voxy") && relative.endsWith("storage")
            && relative.getName(1).toString().matches("[0-9a-fA-F]{32}");
    }

    private static final long ZIP_LIMIT = 64L << 20;
    private static final int BUFFER = 512 << 10;

    record Stamp(long size, FileTime modified, FileTime created, Object key)
    {
        static Stamp read(Path path) throws IOException
        {
            BasicFileAttributes attributes = regular(path);
            return new Stamp(attributes.size(), attributes.lastModifiedTime(), attributes.creationTime(), attributes.fileKey());
        }
    }

    private static Map<Path, Stamp> scan(Path world, IntConsumer progress, boolean live) throws IOException
    {
        Map<Path, Stamp> files = new LinkedHashMap<>();
        Files.walkFileTree(world, new SimpleFileVisitor<>()
        {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException
            {
                progress.accept(0);
                if (attrs.isOther() || !dir.equals(dir.toRealPath())) throw new IOException("Linked directory: " + dir);
                if (isVoxyStorage(world.relativize(dir))) return FileVisitResult.SKIP_SUBTREE;
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException
            {
                progress.accept(0);
                if (file.equals(world.resolve("session.lock"))) return FileVisitResult.CONTINUE;
                try { files.put(world.relativize(file), Stamp.read(file)); }
                catch (NoSuchFileException disappeared) { if (!live) throw disappeared; }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException failure) throws IOException
            {
                if (live && failure instanceof NoSuchFileException) return FileVisitResult.CONTINUE;
                throw failure;
            }
        });
        if (!live && !files.containsKey(Path.of("level.dat"))) throw new IOException("Missing level.dat");
        return files;
    }

    private static Path directory(Path world, Path backups) throws IOException
    {
        if (backups.toAbsolutePath().normalize().startsWith(world.getParent())) throw new IOException("Backup directory inside saves");
        Path root = Files.createDirectories(backups).toRealPath();
        if (root.startsWith(world.getParent())) throw new IOException("Backup directory inside saves");
        checkSpace(root);
        return root;
    }

    static Path create(Path world, Path backups, IntConsumer progress) throws IOException
    {
        Path root = directory(world, backups);
        var files = scan(world, progress, false);
        long total = files.values().stream().mapToLong(Stamp::size).sum();
        if (total > ZIP_LIMIT)
        {
            try (Stage stage = new Stage(world, root, progress))
            {
                stage.copy(files, false);
                return stage.publish();
            }
        }
        if (total > checkSpace(root)) throw new IOException("Insufficient backup space");
        String id = world.getFileName().toString();
        Path temp = Files.createTempFile(root, "world-switch-" + (id.length() <= 48 ? id : "") + "-", ".part");
        try
        {
            byte[] buffer = new byte[BUFFER];
            long done = 0;
            try (var zip = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(temp))))
            {
                zip.setLevel(Deflater.BEST_SPEED);
                for (var entry : files.entrySet())
                {
                    Path file = world.resolve(entry.getKey());
                    String name = world.getParent().relativize(file).toString().replace(java.io.File.separatorChar, '/');
                    if (name.indexOf('\\') >= 0) throw new IOException("Ambiguous save path: " + file);
                    zip.putNextEntry(new ZipEntry(name));
                    try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS))
                    {
                        int n;
                        while ((n = input.read(buffer)) != -1)
                        {
                            zip.write(buffer, 0, n);
                            done += n;
                            progress.accept((int) (75 * done / Math.max(1, total)));
                        }
                    }
                    zip.closeEntry();
                    if (!entry.getValue().equals(Stamp.read(file))) throw new IOException("Changed during backup: " + file);
                }
            }
            try (var channel = FileChannel.open(temp, StandardOpenOption.WRITE)) { channel.force(true); }
            verify(temp, id, progress, total);
            checkSpace(root);
            String name = temp.getFileName().toString();
            return Files.move(temp, root.resolve(name.substring(0, name.length() - 5) + ".zip"), StandardCopyOption.ATOMIC_MOVE);
        }
        finally { Files.deleteIfExists(temp); }
    }

    static void verify(Path archive, String id, IntConsumer progress, long total) throws IOException
    {
        try (ZipFile zip = new ZipFile(archive.toFile()))
        {
            if (zip.getEntry(id + "/level.dat") == null) throw new IOException("Missing level.dat");
            var entries = zip.entries();
            byte[] buffer = new byte[BUFFER];
            long done = 0;
            while (entries.hasMoreElements())
            {
                ZipEntry entry = entries.nextElement();
                try (var input = new CheckedInputStream(zip.getInputStream(entry), new CRC32()))
                {
                    long size = 0;
                    int n;
                    while ((n = input.read(buffer)) != -1)
                    {
                        size += n;
                        done += n;
                        progress.accept(75 + (int) (25 * done / Math.max(1, total)));
                    }
                    if (size != entry.getSize() || input.getChecksum().getValue() != entry.getCrc())
                        throw new IOException("Invalid backup entry: " + entry.getName());
                }
            }
        }
    }

    static boolean available(Path backup)
    {
        return backup != null && (Files.isRegularFile(backup, LinkOption.NOFOLLOW_LINKS)
            || Files.isRegularFile(backup.resolve("level.dat"), LinkOption.NOFOLLOW_LINKS));
    }

    /** Large saves and live foreground saves use a directly restorable directory. A live seed
     * stays private until a second pass, after saveAll on the owning thread, seals the snapshot. */
    static final class Stage implements AutoCloseable
    {
        private final Path world;
        private final Path root;
        private final Path temp;
        private final Path previous;
        private final IntConsumer progress;
        private final Map<Path, Stamp> copied = new LinkedHashMap<>();
        private final Set<String> dirty = ConcurrentHashMap.newKeySet();
        private final byte[] buffer = new byte[BUFFER];
        private final byte[] compare = new byte[BUFFER];
        private long budget;
        private long total;
        private long offset;
        private boolean live;
        private boolean published;

        Stage(Path world, Path backups, IntConsumer progress) throws IOException
        {
            this.world = world;
            this.progress = progress;
            String folder = UUID.nameUUIDFromBytes(world.getFileName().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
            Path base = directory(world, backups);
            this.root = base.resolve("world-switch-" + folder);
            Files.createDirectories(this.root);
            if (!this.root.equals(this.root.toRealPath())) throw new IOException("Linked backup directory");
            this.budget = checkSpace(this.root);
            try (var saves = Files.list(this.root))
            {
                this.previous = saves.filter(p -> p.getFileName().toString().startsWith("snapshot-"))
                    .filter(p -> Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)).max(Path::compareTo)
                    .map(p -> p.resolve(world.getFileName())).orElse(null);
            }
            this.temp = Files.createTempDirectory(this.root, ".part-");
        }

        void seed() throws IOException
        {
            this.live = true;
            this.copy(scan(this.world, this.progress, true), true);
        }

        // Windows can defer timestamp updates while a region is open. Observe writes from
        // all dimensions and storage types rather than trusting file timestamps alone.
        void changed(ChunkPos pos)
        {
            this.dirty.add("r." + pos.getRegionX() + "." + pos.getRegionZ() + ".mca");
            this.dirty.add("c." + pos.x + "." + pos.z + ".mcc");
        }

        private boolean unchanged(Path relative, Path source, Path dest, Stamp stamp) throws IOException
        {
            if (!stamp.equals(this.copied.get(relative)) || this.dirty.contains(relative.getFileName().toString())) return false;
            if (this.live && (relative.startsWith("bbs") || relative.startsWith("playerdata") || relative.startsWith("data")
                || relative.equals(Path.of("level.dat")) || relative.equals(Path.of("level.dat_old"))))
                return Files.mismatch(source, dest) == -1;
            return true;
        }

        private void report(long bytes)
        {
            this.progress.accept((int) Math.min(99, (this.offset + bytes) * 100 / this.total));
        }

        private void copy(Map<Path, Stamp> files, boolean seed) throws IOException
        {
            this.total = Math.max(1, files.values().stream().mapToLong(Stamp::size).sum());
            long done = 0;
            Path target = this.temp.resolve(this.world.getFileName());
            for (var item : files.entrySet())
            {
                Path relative = item.getKey();
                Stamp stamp = item.getValue();
                Path source = this.world.resolve(relative);
                Path dest = target.resolve(relative);
                this.offset = done;
                this.report(0);
                done += stamp.size();
                if (this.unchanged(relative, source, dest, stamp)) continue;
                Files.createDirectories(dest.getParent());
                if (Files.deleteIfExists(dest)) this.budget = checkSpace(this.root);
                try
                {
                    if (!this.reuse(source, relative, dest, stamp))
                        this.copyVerified(source, dest, stamp);
                    if (!stamp.equals(Stamp.read(source))) throw new IOException("Changed while copying " + source);
                    this.copied.put(relative, stamp);
                }
                catch (IOException error)
                {
                    // Rotating playerdata and level.dat can move during a live seed. Revisit
                    // them under the save barrier, and never waive an error in the final pass.
                    if (!seed) throw error;
                    Files.deleteIfExists(dest);
                    if (Files.exists(source) && stamp.equals(Stamp.read(source))) throw error;
                }
            }
        }

        private boolean reuse(Path source, Path relative, Path dest, Stamp stamp) throws IOException
        {
            if (this.previous == null || stamp.size() < 65536) return false;
            Path old = this.previous.resolve(relative);
            if (!Files.isRegularFile(old, LinkOption.NOFOLLOW_LINKS) || !old.equals(old.toRealPath())
                || Files.size(old) != stamp.size() || Files.isSameFile(source, old)) return false;
            // Compare the actual bytes, including region payloads with identical timestamps.
            try (InputStream a = Files.newInputStream(source, LinkOption.NOFOLLOW_LINKS);
                 InputStream b = Files.newInputStream(old, LinkOption.NOFOLLOW_LINKS))
            {
                long compared = 0;
                int n;
                while ((n = a.readNBytes(this.buffer, 0, BUFFER)) > 0)
                {
                    compared += n;
                    this.report(compared / 2);
                    if (b.readNBytes(this.compare, 0, n) != n ||
                        java.util.Arrays.mismatch(this.buffer, 0, n, this.compare, 0, n) >= 0) return false;
                }
                if (b.read() != -1) return false;
            }
            try
            {
                // Only immutable backup generations share data. Never link a live save.
                Files.createLink(dest, old);
                return true;
            }
            catch (IOException | UnsupportedOperationException unsupported) { return false; }
        }

        private void copyVerified(Path source, Path dest, Stamp stamp) throws IOException
        {
            if (stamp.size() > this.budget) throw new IOException("Insufficient backup space");
            CRC32C written = new CRC32C();
            try (var input = Files.newInputStream(source, LinkOption.NOFOLLOW_LINKS);
                 var output = FileChannel.open(dest, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE))
            {
                var buffer = java.nio.ByteBuffer.wrap(this.buffer);
                int n;
                while ((n = input.read(this.buffer)) != -1)
                {
                    this.report(output.position() / 2);
                    written.update(this.buffer, 0, n);
                    buffer.clear().limit(n);
                    while (buffer.hasRemaining()) output.write(buffer);
                }
                output.force(true);
            }
            try (var input = new CheckedInputStream(Files.newInputStream(dest), new CRC32C()))
            {
                long verified = 0;
                int n;
                while ((n = input.read(this.buffer)) != -1)
                {
                    verified += n;
                    this.report((stamp.size() + verified) / 2);
                }
                if (input.getChecksum().getValue() != written.getValue() || Files.size(dest) != stamp.size())
                    throw new IOException("Failed to verify " + dest);
            }
            this.budget -= stamp.size();
        }

        Path publish() throws IOException
        {
            Map<Path, Stamp> finalFiles = scan(this.world, this.progress, false);
            for (var entry : this.copied.entrySet())
            {
                if (!finalFiles.containsKey(entry.getKey()))
                    Files.deleteIfExists(this.temp.resolve(this.world.getFileName()).resolve(entry.getKey()));
            }
            this.copy(finalFiles, false);
            this.progress.accept(100);
            checkSpace(this.root);
            String name = "snapshot-" + System.currentTimeMillis() + "-" + UUID.randomUUID();
            Path complete = Files.move(this.temp, this.root.resolve(name), StandardCopyOption.ATOMIC_MOVE);
            this.published = true;
            return complete.resolve(this.world.getFileName());
        }

        @Override
        public void close() throws IOException
        {
            if (this.published) return;
            Files.walkFileTree(this.temp, new SimpleFileVisitor<>()
            {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException
                {
                    Files.delete(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException error) throws IOException
                {
                    if (error != null) throw error;
                    Files.delete(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
        }
    }
}
