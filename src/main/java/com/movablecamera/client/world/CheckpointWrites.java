package com.movablecamera.client.world;

import it.unimi.dsi.fastutil.ints.Int2BooleanFunction;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.ChunkStreamVersion;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/** One foreground save, shared only with its own vanilla I/O workers. No cached disk proofs. */
public final class CheckpointWrites
{
    public interface Queue
    {
        void movablecamera$storageOwner(WorldSlot owner);
    }

    /** TaskExecutor.run normally resubmits the mailbox after every single entry.
     * Keep its serial ownership and priority poll, including all completion and sync
     * entries. Yield on an empty queue, expiry, or the end of this exact checkpoint. */
    public Int2BooleanFunction batch(WorldSlot owner, Int2BooleanFunction vanilla)
    {
        long start = System.nanoTime();
        return count -> vanilla.get(count) || count > 0 && count < 32
            && owner.checkpointWrites() == this && System.nanoTime() - start < 2_000_000L;
    }

    // Reuse only scratch bytes on the serial I/O thread, never a previous match, a
    // reference to a world, or a disk record. Different workers can run concurrently.
    private static final ThreadLocal<Buffers> LOCAL = ThreadLocal.withInitial(Buffers::new);
    private static final ThreadLocal<CheckpointWrites> TERRAIN = new ThreadLocal<>();

    @FunctionalInterface
    public interface Write { void run() throws IOException; }

    /** Scope limited to a single vanilla terrain write. No cached sector data or
     * mutation of the global compression setting, including on pooled threads. */
    public void terrain(NbtCompound data, Write write) throws IOException
    {
        int size = data.getSizeInBytes();
        var previous = TERRAIN.get();
        if (previous != null)
        {
            // A nested write must not inherit another record's compression policy.
            TERRAIN.remove();
            try { write.run(); }
            finally { TERRAIN.set(previous); }
            return;
        }
        if (size <= 0 || size > 512 * 1024)
        {
            write.run();
            return;
        }
        TERRAIN.set(this);
        try { write.run(); }
        finally { TERRAIN.remove(); }
    }

    /** The vanilla ChunkBuffer still owns framing, sector allocation and publication.
     * Only change zlib's effort. No change to GZip, uncompressed or custom codecs. */
    public static OutputStream fastStream(ChunkStreamVersion version, OutputStream buffer)
    {
        CheckpointWrites checkpoint = TERRAIN.get();
        if (checkpoint == null || version != ChunkStreamVersion.DEFLATE) return null;
        checkpoint.fastTerrain.incrementAndGet();
        return new BufferedOutputStream(new DeflaterOutputStream(buffer)
        {
            // Keep ownership with DeflaterOutputStream so close releases native state.
            { this.def.setLevel(Deflater.BEST_SPEED); this.buf = new byte[8192]; }
        });
    }

    private static final class Buffers extends ByteArrayOutputStream
    {
        final DataOutputStream output = new DataOutputStream(this);
        final byte[] block = new byte[4096];

        Buffers() { super(4096); }
        boolean oversized() { return this.buf.length > 65536; }

        boolean matches(DataInputStream in) throws IOException
        {
            if (in == null) return false;
            for (int offset = 0; offset < this.count; offset += this.block.length)
            {
                int n = Math.min(this.block.length, this.count - offset);
                if (in.readNBytes(this.block, 0, n) != n
                    || !Arrays.equals(this.buf, offset, offset + n, this.block, 0, n)) return false;
            }
            return in.read() == -1;
        }
    }

    @FunctionalInterface
    public interface OpenRecord
    {
        DataInputStream open(ChunkPos pos) throws IOException;
    }

    private final boolean synchronous;
    final AtomicInteger terrain = new AtomicInteger();
    final AtomicInteger fastTerrain = new AtomicInteger();
    final AtomicInteger candidates = new AtomicInteger();
    final AtomicInteger compared = new AtomicInteger();
    final AtomicInteger identical = new AtomicInteger();
    final AtomicInteger fallbacks = new AtomicInteger();

    CheckpointWrites(boolean synchronous) { this.synchronous = synchronous; }

    public void terrainWrite() { this.terrain.incrementAndGet(); }

    /** Run inside StorageIoWorker.write, after coalescing, before its normal future completion.
     * Never read via the worker's own queue here: it could deadlock or return a pending value.
     * The current record in this exact region must already contain the entire entity payload. */
    public boolean unchanged(ChunkPos pos, NbtCompound data, OpenRecord disk)
    {
        this.candidates.incrementAndGet();
        if (!this.synchronous || data == null) return false;
        // Moving mobs can change every record. Stop paying for extra reads in a completely
        // cold batch; the next checkpoint gets a fresh opportunity to compare.
        if (this.compared.get() >= 12 && this.identical.get() == 0) return false;

        Buffers scratch = LOCAL.get();
        try
        {
            if (!data.contains("Entities", NbtElement.LIST_TYPE) || !data.contains("Position", NbtElement.INT_ARRAY_TYPE)) return false;
            int[] at = data.getIntArray("Position");
            if (at.length != 2 || at[0] != pos.x || at[1] != pos.z) return false;
            if (data.getSizeInBytes() > 512 * 1024) return false;
            scratch.reset();
            NbtIo.write(data, scratch.output);
            this.compared.incrementAndGet();
            // Read at most the proposed size + 1, including an EOF check. Do not parse
            // or canonicalize the old record: even a trailing byte must force a rewrite.
            try (DataInputStream in = disk.open(pos))
            {
                if (!scratch.matches(in)) return false;
            }
            this.identical.incrementAndGet();
            return true;
        }
        catch (IOException | RuntimeException uncertain)
        {
            this.fallbacks.incrementAndGet();
            return false; // The original write and its error reporting are outside this catch.
        }
        finally
        {
            if (scratch.oversized()) LOCAL.remove();
        }
    }
}
