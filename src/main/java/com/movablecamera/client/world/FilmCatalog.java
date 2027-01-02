package com.movablecamera.client.world;

import mchorse.bbs_mod.data.migration.SaveVersion;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.data.storage.DataStorage;
import java.io.BufferedInputStream;
import java.io.FilterInputStream;
import java.util.zip.GZIPInputStream;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** This must never call FolderManager.getFolder(): that method creates missing directories. */
final class FilmCatalog
{
    private static Path directory(Path path) throws IOException
    {
        var attr = Files.readAttributes(path, BasicFileAttributes.class, NOFOLLOW_LINKS);
        if (!attr.isDirectory() || attr.isOther() || attr.isSymbolicLink() || !path.equals(path.toRealPath()))
            throw new IOException("Invalid film directory");
        return path;
    }

    static Path root(Path saves, String world) throws IOException
    {
        if (!WorldSelections.valid(world)) throw new IOException("Invalid world");
        Path path = WorldBackup.resolve(saves, world);
        return directory(directory(path.resolve("bbs")).resolve("films"));
    }

    static boolean valid(String id)
    {
        if (id == null || id.isBlank()) return false;
        String[] names = id.split("/", -1);
        for (int i = 0; i < names.length; i++)
        {
            String name = names[i];
            if (!WorldSelections.valid(name) || name.endsWith(".") || name.endsWith(" ")
                || (i < names.length - 1 && name.startsWith("_"))) return false;
        }
        return true;
    }

    static Path file(Path root, String id) throws IOException
    {
        return checkedFile(root, id, false);
    }

    /** Only the current open editor may create a new film. Targets must already exist. */
    static Path editable(Path root, String id) throws IOException
    {
        return checkedFile(root, id, true);
    }

    private static Path checkedFile(Path root, String id, boolean allowNew) throws IOException
    {
        if (!valid(id)) throw new IOException("Invalid film id");
        Path dir = directory(root);
        String[] parts = id.split("/");
        for (int i = 0; i < parts.length - 1; i++) dir = directory(dir.resolve(parts[i]));
        Path file = dir.resolve(parts[parts.length - 1] + ".dat");
        if (allowNew && Files.notExists(file, NOFOLLOW_LINKS)) return file;
        var attr = Files.readAttributes(file, BasicFileAttributes.class, NOFOLLOW_LINKS);
        if (!attr.isRegularFile() || attr.isOther() || attr.isSymbolicLink() || !file.equals(file.toRealPath()))
            throw new IOException("Invalid film file");
        return file;
    }

    static List<String> list(Path saves, String world) throws IOException
    {
        Path root;
        try { root = root(saves, world); }
        catch (NoSuchFileException empty) { return List.of(); }
        List<String> ids = new ArrayList<>();
        Files.walkFileTree(root, new SimpleFileVisitor<>()
        {
            @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes a) throws IOException
            {
                if (!dir.equals(root) && (dir.getFileName().toString().startsWith("_") || a.isOther()
                    || a.isSymbolicLink() || !dir.equals(dir.toRealPath()))) return FileVisitResult.SKIP_SUBTREE;
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult visitFile(Path path, BasicFileAttributes a)
            {
                String relative = root.relativize(path).toString().replace(java.io.File.separatorChar, '/');
                if (a.isRegularFile() && !a.isOther() && !a.isSymbolicLink() && relative.endsWith(".dat"))
                {
                    String id = relative.substring(0, relative.length() - 4);
                    if (valid(id)) ids.add(id);
                }
                return FileVisitResult.CONTINUE;
            }
        });
        ids.sort(String.CASE_INSENSITIVE_ORDER.thenComparing(String::compareTo));
        return List.copyOf(ids);
    }

    static MapType read(Path root, String id) throws IOException
    {
        // Own the raw handle even if the GZIP constructor rejects the stream. DataStorage
        // closes its input after the last value, so retain the gzip stream to check its trailer.
        try (var raw = Files.newInputStream(file(root, id), NOFOLLOW_LINKS);
             var stream = new BufferedInputStream(new GZIPInputStream(raw, 8192)))
        {
            var value = DataStorage.readFromStream(new FilterInputStream(stream)
            {
                @Override public void close() {}
            });
            if (!(value instanceof MapType data) || stream.read() != -1 || SaveVersion.read(data) > SaveVersion.CURRENT)
                throw new IOException("Unsupported film");
            return data;
        }
        catch (RuntimeException invalid) { throw new IOException("Invalid BBS data", invalid); }
    }

    /** Preflight the camera timeline without instantiating any replay entities or a second manager. */
    static boolean contains(MapType data, int start)
    {
        return start >= 0 && start < duration(data);
    }

    /** Same exclusive camera end for the picker, handoff and export preflight. */
    static int duration(MapType data)
    {
        int end = 0;
        for (var item : data.getList("camera"))
        {
            if (!item.isMap()) continue;
            end = Math.max(end, clipEnd(item.asMap()));
        }
        return end;
    }

    static int clipEnd(MapType clip)
    {
        int at = clip.getInt("tick"), duration = clip.getInt("duration", 1);
        return at < 0 || duration <= 0 || duration > Integer.MAX_VALUE - at ? 0 : at + duration;
    }
}
