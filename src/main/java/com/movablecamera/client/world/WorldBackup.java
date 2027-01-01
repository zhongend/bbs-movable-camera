package com.movablecamera.client.world;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Objects;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Called with the vanilla session lock held and the owning server quiescent. */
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

    static Path create(Path world, Path backups) throws IOException
    {
        if (backups.toAbsolutePath().normalize().startsWith(world.getParent())) throw new IOException("Backup directory inside saves");
        Path directory = Files.createDirectories(backups).toRealPath();
        if (directory.startsWith(world.getParent())) throw new IOException("Backup directory inside saves");
        long budget = checkSpace(directory);
        String id = world.getFileName().toString();
        String prefix = id.length() <= 48 ? "world-switch-" + id + "-" : "world-switch-";
        Path temporary = Files.createTempFile(directory, prefix, ".part");
        try
        {
            try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(temporary))))
            {
                zip.setLevel(Deflater.BEST_SPEED);
                Files.walkFileTree(world, new SimpleFileVisitor<>()
                {
                    private long bytes;

                    @Override
                    public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException
                    {
                        if (attrs.isOther() || !dir.equals(dir.toRealPath())) throw new IOException("Linked directory: " + dir);
                        if (isVoxyStorage(world.relativize(dir))) return FileVisitResult.SKIP_SUBTREE;
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException
                    {
                        if (file.equals(world.resolve("session.lock"))) return FileVisitResult.CONTINUE;
                        BasicFileAttributes before = regular(file);
                        bytes = Math.addExact(bytes, before.size());
                        if (bytes > budget) throw new IOException("Insufficient backup space");
                        String name = world.getParent().relativize(file).toString().replace(java.io.File.separatorChar, '/');
                        if (name.indexOf('\\') >= 0) throw new IOException("Ambiguous save path: " + file);
                        zip.putNextEntry(new ZipEntry(name));
                        long copied;
                        try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS))
                        {
                            copied = input.transferTo(zip);
                        }
                        zip.closeEntry();
                        BasicFileAttributes after = regular(file);
                        if (copied != before.size() || after.size() != copied || !before.lastModifiedTime().equals(after.lastModifiedTime())
                            || !Objects.equals(before.fileKey(), after.fileKey())) throw new IOException("Changed during backup: " + file);
                        return FileVisitResult.CONTINUE;
                    }
                });
            }
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE))
            {
                channel.force(true);
            }
            verify(temporary, id);
            checkSpace(directory);
            String fileName = temporary.getFileName().toString();
            String unique = fileName.substring(0, fileName.length() - ".part".length()) + ".zip";
            return Files.move(temporary, directory.resolve(unique), StandardCopyOption.ATOMIC_MOVE);
        }
        finally
        {
            Files.deleteIfExists(temporary);
        }
    }

    static void verify(Path archive, String id) throws IOException
    {
        try (ZipFile zip = new ZipFile(archive.toFile()))
        {
            if (zip.getEntry(id + "/level.dat") == null) throw new IOException("Missing level.dat");
            var entries = zip.entries();
            while (entries.hasMoreElements())
            {
                ZipEntry entry = entries.nextElement();
                try (var input = new CheckedInputStream(zip.getInputStream(entry), new CRC32()))
                {
                    long size = input.transferTo(OutputStream.nullOutputStream());
                    if (size != entry.getSize() || input.getChecksum().getValue() != entry.getCrc())
                    {
                        throw new IOException("Invalid backup entry: " + entry.getName());
                    }
                }
            }
        }
    }
}
