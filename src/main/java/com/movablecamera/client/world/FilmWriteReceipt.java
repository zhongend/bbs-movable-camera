package com.movablecamera.client.world;

import mchorse.bbs_mod.data.types.MapType;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** Match the local BBS close-save on this thread to its exact slot, id, result and persisted data. */
final class FilmWriteReceipt implements AutoCloseable
{
    private static final ThreadLocal<FilmWriteReceipt> current = new ThreadLocal<>();
    private final WorldSlot slot;
    private final String id;
    private MapType saved;

    FilmWriteReceipt(WorldSlot slot, String id)
    {
        this.slot = slot;
        this.id = id;
        current.set(this);
    }

    static void report(WorldSlot slot, String id, MapType data, boolean success)
    {
        var receipt = current.get();
        if (receipt != null && receipt.slot == slot && receipt.id.equals(id))
            receipt.saved = success ? (MapType) data.copy() : null;
    }

    @Override public void close() { current.remove(); }

    boolean success() { return saved != null; }

    void verify(Path root) throws IOException
    {
        if (saved == null) throw new IOException("No successful BBS save for the departing film");
        flush(root, id);
        if (!saved.equals(FilmCatalog.read(root, id))) throw new IOException("Film readback mismatch");
    }

    static void flush(Path root, String id) throws IOException
    {
        Path file = FilmCatalog.file(root, id);
        try (var channel = FileChannel.open(file, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS))
        {
            channel.force(true);
        }
    }
}
