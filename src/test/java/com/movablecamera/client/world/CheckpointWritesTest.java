package com.movablecamera.client.world;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.RegionFile;
import net.minecraft.world.storage.ChunkStreamVersion;
import net.minecraft.world.storage.StorageIoWorker;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;

/** Real region streams and synthetic entities only. No world startup, client or game directory. */
final class CheckpointWritesTest
{
    private static void check(boolean ok, String why)
    {
        if (!ok) throw new AssertionError(why);
    }

    static void run(Path temp) throws IOException
    {
        lifecycle();
        backpressure();
        fallback();
        roundTrip(temp);
        idleWork(temp);
        compression(temp);
    }

    private static void idleWork(Path temp) throws IOException
    {
        WorldSlot slot = new WorldSlot();
        slot.prepareWhilePlaying(true);
        slot.idleTick(null, () -> false);
        check(!slot.canSaveEarly(), "no early writes before backup");
        slot.backup = temp;
        check(slot.canSaveEarly(), "active backed-up world can use spare time");
        check(!slot.canWriteAhead(temp), "path without a backup must not permit extra writes");
        var backed = new WorldSlot();
        backed.backup = Files.createFile(temp.resolve("test-snapshot.zip"));
        check(backed.canWriteAhead(temp), "spare disk and existing backup");
        var operation = new CompletableFuture<Void>();
        for (int i = 0; i < 10; i++) slot.observe(operation, true);
        check(!slot.canSaveEarly(), "stop queue growth");
        operation.complete(null);
        check(slot.canSaveEarly(), "resume after pressure");
        slot.armPause();
        check(!slot.canSaveEarly() && !slot.canStartBetweenTicks(), "never start inside an active tick");
        slot.disarmPause();
        check(slot.canSaveEarly(), "cancelled menu does not disable idle saves");
        slot.armPause();
        slot.finishedTick(false);
        check(slot.canStartBetweenTicks(), "start once the tick has ended");
        var hold = new java.util.concurrent.atomic.AtomicReference<CompletableFuture<Void>>();
        slot.runBetweenTicks(() -> {
            check(!slot.canStartBetweenTicks(), "no nested pause save");
            hold.set(slot.holdForSwitch(Runnable::run));
            check(!hold.get().isDone(), "hold cannot overtake the pause save");
        });
        check(slot.ownsHold(hold.get()) && !slot.canStartBetweenTicks(), "hand over after save");
        slot.releaseHold();
        slot.suspend();
        check(!slot.canStartBetweenTicks() && !slot.canSaveEarly(), "standby stays idle");

        var failedSlot = new WorldSlot();
        int[] retries = {0};
        var writes = failedSlot.idleSaves();
        var firstWrite = new CompletableFuture<Void>();
        var secondWrite = new CompletableFuture<Void>();
        writes.save(() -> {
            failedSlot.observe(firstWrite, true, writes.retry());
            return true;
        }, () -> retries[0]++);
        writes.save(() -> {
            failedSlot.observe(secondWrite, true, writes.retry());
            return true;
        }, () -> retries[0] += 10);
        check(writes.retry() == null, "retry scoped to its own save");
        secondWrite.complete(null);
        firstWrite.completeExceptionally(new IOException("simulated failure after return"));
        check(retries[0] == 1 && failedSlot.storageBusy(), "retry correct chunk, keep switching blocked");

        long[] time = {0};
        var budget = new IdleChunkSaves(() -> time[0]);
        var first = new IdleChunkSaves.Cursor();
        var second = new IdleChunkSaves.Cursor();
        var holders = new Long2ObjectLinkedOpenHashMap<String>();
        for (int i = 0; i < 1024; i++) holders.put(i, String.valueOf(i));
        budget.reset();
        check(budget.drain(first, holders, () -> false, x -> true) == 0, "no time left");
        check(budget.drain(first, holders, () -> true, x -> { time[0] += 1_000_000L; return true; }) == 4,
            "stop after four milliseconds");
        check(budget.drain(second, holders, () -> true, x -> true) == 0, "shared time across dimensions");
        budget.reset();
        check(budget.drain(first, holders, () -> true, x -> true) == 12, "per-tick write bound");
        check(budget.drain(second, holders, () -> true, x -> true) == 0, "shared count across dimensions");
        budget.reset();
        int[] scans = {0};
        check(budget.drain(first, holders, () -> true, x -> {
            if (scans[0]++ == 0) check("16".equals(x), "continue where previous pass stopped");
            return false;
        }) == 0 && scans[0] == 512, "scan bound even with no writes");
        holders.clear();
        holders.put(-1L, "replaced");
        check(budget.drain(first, holders, () -> true, "replaced"::equals) == 1, "cursor removed during unload");
        check(IdleChunkSaves.earlierDeadline(11000L) == 3000L && IdleChunkSaves.earlierDeadline(-1) == -1,
            "preserve absent cooldown");
        System.out.println("Bounded idle saves, rotating cursors and overlapping pause clicks passed.");
    }

    private static void compression(Path temp) throws IOException
    {
        var save = new CheckpointWrites(true);
        var out = new ByteArrayOutputStream();
        check(CheckpointWrites.fastStream(ChunkStreamVersion.DEFLATE, out) == null, "ordinary zlib unchanged");
        NbtCompound data = new NbtCompound();
        byte[] blocks = new byte[98304];
        var random = new java.util.Random(17);
        for (int i = 0; i < blocks.length; i++) blocks[i] = (byte)(random.nextInt(16) == 0 ? random.nextInt() : 0);
        data.putByteArray("blocks", blocks);
        data.putLong("LastUpdate", 19000L);
        save.terrain(data, () -> {
            check(CheckpointWrites.fastStream(ChunkStreamVersion.GZIP, out) == null, "keep gzip");
            check(CheckpointWrites.fastStream(ChunkStreamVersion.UNCOMPRESSED, out) == null, "keep uncompressed");
            save.terrain(data, () -> check(CheckpointWrites.fastStream(ChunkStreamVersion.DEFLATE, out) == null,
                "nested save cannot inherit compression"));
            try (var stream = new DataOutputStream(CheckpointWrites.fastStream(ChunkStreamVersion.DEFLATE, out)))
            {
                NbtIo.write(data, stream);
            }
        });
        try (var input = new DataInputStream(ChunkStreamVersion.DEFLATE.wrap(new ByteArrayInputStream(out.toByteArray()))))
        {
            check(data.equals(NbtIo.read(input)) && input.read() == -1, "vanilla reads full zlib bytes");
        }
        try { save.terrain(data, () -> { throw new IOException("test failure"); }); }
        catch (IOException expected) { check("test failure".equals(expected.getMessage()), "propagate write failure"); }
        check(CheckpointWrites.fastStream(ChunkStreamVersion.DEFLATE, out) == null, "no leaked compression mode");
        var large = new NbtCompound();
        large.putByteArray("large", new byte[600000]);
        save.terrain(large, () -> check(CheckpointWrites.fastStream(ChunkStreamVersion.DEFLATE, out) == null,
            "oversized chunks keep normal compression"));
        Path directory = Files.createDirectory(temp.resolve("fast-terrain"));
        Path path = directory.resolve("r.0.0.mca");
        class TestRegion extends RegionFile
        {
            TestRegion() throws IOException { super(path, directory, true); }
            void compressed(ChunkPos pos, byte[] bytes) throws IOException
            {
                var frame = java.nio.ByteBuffer.allocate(bytes.length + 5);
                frame.putInt(bytes.length + 1).put((byte)ChunkStreamVersion.DEFLATE.getId()).put(bytes).flip();
                this.writeChunk(pos, frame);
            }
        }
        try (var region = new TestRegion())
        {
            write(region, at(0), record(at(0), 33));
            region.compressed(at(1), out.toByteArray());
            region.sync();
        }
        try (var region = new RegionFile(path, directory, true);
             var other = region.getChunkInputStream(at(0)); var input = region.getChunkInputStream(at(1)))
        {
            check(NbtIo.read(other).equals(record(at(0), 33)) && NbtIo.read(input).equals(data),
                "reopen mixed vanilla and fast zlib region");
        }
        System.out.println("Vanilla zlib, region reopen, codec fallback and failure cleanup passed.");
        compareCompression(data);
        compareIdleWrites(temp, data);
    }

    /** Same input and output format. Include the NBT size guard and stream close in
     * the measurement. Elapsed times are observations, never pass/fail thresholds. */
    private static void compareCompression(NbtCompound data) throws IOException
    {
        var save = new CheckpointWrites(true);
        var out = new ByteArrayOutputStream();
        long[][] times = new long[2][7];
        int[] sizes = new int[2];
        for (int round = -2; round < times[0].length; round++)
        {
            for (int pass = 0; pass < 2; pass++)
            {
                int mode = (pass + round) & 1;
                long start = System.nanoTime();
                for (int i = 0; i < 32; i++)
                {
                    out.reset();
                    if (mode == 0)
                    {
                        try (var stream = new DataOutputStream(ChunkStreamVersion.DEFLATE.wrap(out)))
                        {
                            NbtIo.write(data, stream);
                        }
                    }
                    else save.terrain(data, () -> {
                        try (var stream = new DataOutputStream(CheckpointWrites.fastStream(ChunkStreamVersion.DEFLATE, out)))
                        {
                            NbtIo.write(data, stream);
                        }
                    });
                }
                if (round >= 0) times[mode][round] = System.nanoTime() - start;
                sizes[mode] = out.size();
                try (var input = new DataInputStream(ChunkStreamVersion.DEFLATE.wrap(new ByteArrayInputStream(out.toByteArray()))))
                {
                    check(data.equals(NbtIo.read(input)) && input.read() == -1, "compression benchmark round trip");
                }
            }
        }
        Arrays.sort(times[0]);
        Arrays.sort(times[1]);
        System.out.printf("Synthetic NBT, 32 x 96 KiB, median of 7 batches: vanilla %.2f ms (%d B each), fast %.2f ms (%d B each)%n",
            times[0][3] / 1e6, sizes[0], times[1][3] / 1e6, sizes[1]);
    }

    /** Isolate the effect of moving work before selection. Both paths use real vanilla
     * StorageIoWorker with the normal codec. A re-edit must win even after pre-saving. */
    private static void compareIdleWrites(Path temp, NbtCompound data) throws IOException
    {
        final int count = 64;
        long[][] waits = new long[2][5];
        long[][] totals = new long[2][5];
        for (int round = -1; round < waits[0].length; round++)
        {
            for (int pass = 0; pass < 2; pass++)
            {
                int mode = (pass + round) & 1;
                var dir = Files.createDirectory(temp.resolve("idle-" + round + "-" + pass));
                var tags = new Long2ObjectLinkedOpenHashMap<NbtCompound>();
                for (int i = 0; i < count; i++)
                {
                    var tag = data.copy();
                    tag.putInt("index", i);
                    tags.put(i, tag);
                }
                var slot = new WorldSlot();
                slot.backup = temp;
                slot.prepareWhilePlaying(true);
                var cursor = new IdleChunkSaves.Cursor();
                boolean[] dirty = new boolean[count];
                Arrays.fill(dirty, true);
                try (var worker = new StorageIoWorker(dir, true, "idle-test") {})
                {
                    long start = System.nanoTime();
                    int done = 0;
                    if (mode == 1)
                    {
                        for (int tick = 0; tick < 128 && done < 56; tick++)
                        {
                            slot.idleTick(null, () -> true);
                            int left = 56 - done;
                            int[] submitted = {0};
                            done += slot.idleSaves().drain(cursor, tags, () -> submitted[0] < left && slot.canSaveEarly(), tag -> {
                                int id = tag.getInt("index");
                                if (!dirty[id]) return false;
                                slot.observe(worker.setResult(at(id), tag), true);
                                submitted[0]++;
                                dirty[id] = false;
                                return true;
                            });
                            slot.finishedTick(false);
                            worker.completeAll(false).join(); // model idle gaps, no extra file sync
                        }
                        check(done == 56 && !dirty[0], "idle batch incomplete");
                    }
                    var changed = tags.get(0L).copy();
                    changed.putLong("LastUpdate", 19001L);
                    tags.put(0L, changed);
                    dirty[0] = true;
                    long selected = System.nanoTime();
                    for (int i = 0; i < count; i++)
                        if (dirty[i]) slot.observe(worker.setResult(at(i), tags.get(i)), true);
                    worker.completeAll(true).join();
                    long end = System.nanoTime();
                    slot.checkStorage();
                    if (round >= 0)
                    {
                        waits[mode][round] = end - selected;
                        totals[mode][round] = end - start;
                    }
                }
                try (var region = new RegionFile(dir.resolve("r.0.0.mca"), dir, true))
                {
                    for (int i = 0; i < count; i++)
                    {
                        try (var input = region.getChunkInputStream(at(i)))
                        {
                            check(input != null && tags.get(i).equals(NbtIo.read(input)), "missing or stale terrain " + i);
                        }
                    }
                }
            }
        }
        for (long[] samples : waits) Arrays.sort(samples);
        for (long[] samples : totals) Arrays.sort(samples);
        System.out.printf("Synthetic DSYNC storage, 64 records, median of 5 batches: all at once %.2f ms, 56 early + 1 re-edit %.2f ms remaining (%.2f ms total)%n",
            waits[0][2] / 1e6, waits[1][2] / 1e6, totals[1][2] / 1e6);
    }

    private static void backpressure()
    {
        WorldSlot source = new WorldSlot();
        WorldSlot other = new WorldSlot();
        var queued = new CompletableFuture<Void>();
        for (int i = 0; i < 20; i++) source.observe(queued);
        check(source.storageBusy() && !other.storageBusy(), "storage pressure must stay with the source");
        queued.complete(null);
        check(!source.storageBusy(), "completed operations must release pressure");
        source.observe(CompletableFuture.failedFuture(new IOException("write failed")));
        check(source.storageBusy(), "no opportunistic work after a failed operation");
        check(!LandingArea.rapidReturn(0, 800) && !LandingArea.rapidReturn(500, 2500)
            && LandingArea.rapidReturn(500, 2499), "only throttle rapid reentry");
        check(LandingArea.streamStep(3, 8, 3, 14, true) == 3
            && LandingArea.streamStep(3, 8, 3, 12, true) == 4, "resume expansion after at most six extra ticks");
        check(LandingArea.streamStep(2, 16, 4, 20, true) == 4, "use prewarmed area immediately");
        check(LandingArea.streamStep(4, 16, 4, 18, true) == 4, "hold expansion under load");
        check(LandingArea.streamStep(4, 16, 4, 18, false) == 6, "normal ramp when idle");
        for (int radius = 2; radius <= 4; radius++)
        {
            for (int target = 2; target <= 32; target++)
            {
                for (int pressure = 0; pressure < 16; pressure++)
                {
                    int distance = 2;
                    for (int tick = 20; tick > 0; tick -= 2)
                    {
                        boolean busy = (pressure & (1 << ((20 - tick) / 2))) != 0;
                        int next = LandingArea.streamStep(distance, target, radius, tick, busy);
                        check(next >= distance && next <= target, "nonmonotonic stream");
                        distance = next;
                    }
                    check(distance == target, "pressure stranded a reduced view distance");
                }
            }
        }
    }

    private static void lifecycle()
    {
        WorldSlot source = new WorldSlot();
        check(source.checkpointWrites() == null && !source.canSaveEarly(), "ordinary saves are unchanged");
        check(!source.flushCheckpoint(true, () -> {
            var active = source.checkpointWrites();
            check(active != null, "missing save window");
            var batch = active.batch(source, n -> n == 0);
            check(batch.get(0) && !batch.get(32), "keep vanilla first entry and bound the continuation");
            check(!active.batch(new WorldSlot(), n -> false).get(1), "batch cannot transfer between worlds");
            check(active.batch(source, n -> true).get(33), "never truncate an existing queue policy");
            check(WorldSlot.yieldTrim(100, 2048L << 20) && !WorldSlot.yieldTrim(99, 2048L << 20)
                && !WorldSlot.yieldTrim(100, 512L << 20), "only ready background trim yields to a foreground flush");
            check(source.flushCheckpoint(true, () -> source.checkpointWrites() == active), "nested save replaced window");
            return false;
        }), "never turn a failed save into success");
        check(source.checkpointWrites() == null, "failed window leaked");
        var ended = new CheckpointWrites(true);
        check(!ended.batch(source, n -> n == 0).get(1), "no batching outside a protected checkpoint");
        IllegalStateException expected = new IllegalStateException("simulated flush failure");
        try
        {
            source.flushCheckpoint(true, () -> { throw expected; });
            throw new AssertionError("swallowed flush failure");
        }
        catch (IllegalStateException error) { check(error == expected, "wrong exception"); }
        check(source.checkpointWrites() == null && !WorldSlot.yieldTrim(100, 2048L << 20), "exception leaked window");
        source.armPause();
        check(!source.needsPauseCatchup(true), "not inside an active server tick");
        check(!source.idleTick(null, () -> false), "regular active tick");
        check(!source.needsPauseCatchup(false) && source.needsPauseCatchup(true), "only an armed paused tick catches up");
        source.finishedTick(true);
        check(!source.needsPauseCatchup(true), "never save between ticks");
        source.suspend();
        check(source.flushCheckpoint(true, () -> source.checkpointWrites() == null), "never optimize a standby save");
        source.beginLogin(false);
        check(source.flushCheckpoint(true, () -> source.checkpointWrites() == null), "never optimize an unvisited world");
        for (int busyFor = 0; busyFor <= 65; busyFor++)
        {
            var start = new LandingArea.DeferredStart();
            int issuedAt = 0;
            for (int t = 1; t <= 70; t++)
            {
                if (!start.advance(false, t <= busyFor)) continue;
                check(issuedAt == 0 && t >= 38, "no temporary generation or duplicate START");
                issuedAt = t;
            }
            check(issuedAt == Math.min(60, Math.max(38, busyFor + 1)) && !start.advance(true, true), "restore under load");
        }
        var lan = new LandingArea.DeferredStart();
        check(lan.advance(true, true) && !lan.advance(true, true), "immediate LAN restoration");
    }

    private static NbtCompound record(ChunkPos pos, int value)
    {
        NbtCompound entity = new NbtCompound();
        entity.putString("id", "minecraft:armor_stand");
        entity.putInt("marker", value);
        entity.putIntArray("UUID", new int[] {1, 2, pos.x, pos.z});
        NbtList list = new NbtList();
        list.add(entity);
        NbtCompound tag = new NbtCompound();
        tag.putIntArray("Position", new int[] {pos.x, pos.z});
        tag.putInt("DataVersion", 3465);
        tag.put("Entities", list);
        return tag;
    }

    private static void fallback() throws IOException
    {
        ChunkPos pos = new ChunkPos(-31, 2);
        NbtCompound tag = record(pos, 7);
        var out = new ByteArrayOutputStream();
        NbtIo.write(tag, new DataOutputStream(out));
        byte[] bytes = out.toByteArray();
        CheckpointWrites.OpenRecord never = ignored -> { throw new AssertionError("unexpected comparison"); };
        CheckpointWrites.OpenRecord valid = ignored -> new DataInputStream(new ByteArrayInputStream(bytes));
        var save = new CheckpointWrites(true);
        check(!new CheckpointWrites(false).unchanged(pos, tag, never), "no extra reads for buffered storage");
        check(!save.unchanged(pos, null, never) && !save.unchanged(pos, new NbtCompound(), never), "deletion or non-entity");
        check(!save.unchanged(new ChunkPos(1, 2), tag, never), "wrong coordinates");
        check(!save.unchanged(pos, tag, ignored -> null), "new record");
        check(save.unchanged(pos, tag, valid), "exact record");
        check(!save.unchanged(pos, record(pos, 8), valid), "changed nested NBT");
        check(!save.unchanged(pos, tag, ignored -> { throw new IOException("bad sector"); }), "read error");
        check(!save.unchanged(pos, tag, ignored -> { throw new IllegalArgumentException("bad compression"); }), "bad record");
        for (int n : new int[] {0, bytes.length - 1, bytes.length + 1})
            check(!save.unchanged(pos, tag, ignored -> new DataInputStream(new ByteArrayInputStream(Arrays.copyOf(bytes, n)))), "size mismatch");
        check(save.fallbacks.get() == 2 && save.identical.get() == 1, "comparison counters");
        var cold = new CheckpointWrites(true);
        for (int i = 0; i < 12; i++) check(!cold.unchanged(pos, record(pos, 8), valid), "different bytes");
        check(!cold.unchanged(pos, tag, never), "avoid extra reads after consecutive misses");
        check(new CheckpointWrites(true).unchanged(pos, tag, valid), "reset on next checkpoint");
        for (int length : new int[] {4096, 8800, 120000, 24})
        {
            tag.putByteArray("extra", new byte[length]);
            out.reset();
            NbtIo.write(tag, new DataOutputStream(out));
            byte[] multi = out.toByteArray();
            CheckpointWrites.OpenRecord stream = ignored -> new DataInputStream(new ByteArrayInputStream(multi));
            check(save.unchanged(pos, tag, stream), "reuse after buffer resize");
            multi[multi.length - 2] ^= 1;
            check(!save.unchanged(pos, tag, stream), "difference in final partial block");
        }
        tag.putByteArray("extra", new byte[600000]);
        check(!save.unchanged(pos, tag, never), "oversized tags use vanilla output");
    }

    private static ChunkPos at(int i) { return new ChunkPos(i % 8, i / 8); }

    private static void write(RegionFile region, ChunkPos pos, NbtCompound tag) throws IOException
    {
        try (DataOutputStream out = region.getChunkOutputStream(pos)) { NbtIo.write(tag, out); }
    }

    private static void roundTrip(Path temp) throws IOException
    {
        Path dir = Files.createDirectory(temp.resolve("checkpoint-entities"));
        Path file = dir.resolve("r.0.0.mca");
        int count = 64;
        var save = new CheckpointWrites(true);
        try (RegionFile region = new RegionFile(file, dir, true))
        {
            for (int i = 0; i < count; i++) write(region, at(i), record(at(i), i));
            region.sync();
            long start = System.nanoTime();
            for (int i = 0; i < count; i++) write(region, at(i), record(at(i), i));
            region.sync();
            long base = System.nanoTime();
            for (int i = 0; i < count; i++)
            {
                ChunkPos pos = at(i);
                NbtCompound tag = record(pos, i);
                if (!save.unchanged(pos, tag, region::getChunkInputStream)) write(region, pos, tag);
            }
            region.sync();
            long fast = System.nanoTime();
            check(save.identical.get() == count, "missed identical region data");
            System.out.printf("Temporary DSYNC region: %d identical entity records, rewrite %.2f ms, compare+sync %.2f ms%n",
                count, (base - start) / 1e6, (fast - base) / 1e6);
            // Same physical file; no cached proof may survive edits, another write, or deletion.
            for (int i = 0; i < count; i++)
            {
                ChunkPos pos = at(i);
                NbtCompound tag = record(pos, i % 8 == 0 ? i + count : i);
                if (!save.unchanged(pos, tag, region::getChunkInputStream)) write(region, pos, tag);
            }
            check(save.identical.get() == count + 56, "only 56 records unchanged in mixed batch");
            check(!save.unchanged(at(0), record(at(0), 0), region::getChunkInputStream), "old value after edit");
            region.delete(at(1));
            check(!save.unchanged(at(1), record(at(1), 1), region::getChunkInputStream), "deleted record");
            region.sync();
        }
        try (RegionFile reopened = new RegionFile(file, dir, true))
        {
            for (int i = 0; i < count; i++)
            {
                try (var in = reopened.getChunkInputStream(at(i)))
                {
                    if (i == 1) check(in == null, "lost deletion");
                    else check(in != null && NbtIo.read(in).equals(record(at(i), i % 8 == 0 ? i + count : i)), "lost change " + i);
                }
            }
        }
        System.out.println("Mixed entity writes, deletion, exact bytes, fallbacks and reopen checks passed.");
    }
}
