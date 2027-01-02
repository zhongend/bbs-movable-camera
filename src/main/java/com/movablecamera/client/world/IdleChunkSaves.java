package com.movablecamera.client.world;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;

import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/** Server-thread only. One budget per active server tick, one cursor per dimension.
 * The cursor stores only a key. A new snapshot can replace the old one whenever
 * players move, and the next visit can have a different set of chunks. */
public final class IdleChunkSaves
{
    public interface Inspection
    {
        boolean movablecamera$terrainClean();
    }

    static final int MAX_WRITES = 12;
    static final int MAX_SCAN = 512;
    static final long BUDGET_NS = 4_000_000L;
    private final LongSupplier clock;
    private long remaining;
    private int writes;
    private boolean running;
    private Runnable retry;

    IdleChunkSaves() { this(System::nanoTime); }
    IdleChunkSaves(LongSupplier clock) { this.clock = clock; }

    public static final class Cursor
    {
        private long last;
        private boolean positioned;
    }

    void reset()
    {
        this.writes = 0;
        this.remaining = BUDGET_NS;
    }

    /** Capture a retry only for writes synchronously issued by this vanilla save.
     * The I/O completion callback must enqueue the retry on the server thread. */
    public boolean save(BooleanSupplier vanilla, Runnable retry)
    {
        Runnable previous = this.retry;
        this.retry = retry;
        try { return vanilla.getAsBoolean(); }
        finally { this.retry = previous; }
    }

    Runnable retry() { return this.retry; }

    /** Vanilla records the next permitted time as last write + 10 s. During this
     * extra pass only, revisit dirty chunks after two seconds. Never change the map. */
    public static long earlierDeadline(long deadline)
    {
        return deadline > 8000L ? deadline - 8000L : deadline;
    }

    public <T> int drain(Cursor cursor, Long2ObjectLinkedOpenHashMap<T> holders,
                         BooleanSupplier spare, Predicate<T> trySave)
    {
        if (this.running || this.remaining <= 0 || this.writes >= MAX_WRITES || holders.isEmpty()) return 0;
        long start = this.clock.getAsLong();
        int before = this.writes;
        this.running = true;
        try
        {
            var keys = holders.keySet();
            var it = cursor.positioned && keys.contains(cursor.last) ? keys.iterator(cursor.last) : keys.iterator();
            int limit = Math.min(MAX_SCAN, holders.size());
            for (int i = 0; i < limit && this.writes < MAX_WRITES; i++)
            {
                if (!spare.getAsBoolean() || this.clock.getAsLong() - start >= this.remaining) break;
                if (!it.hasNext()) it = keys.iterator();
                cursor.last = it.nextLong();
                cursor.positioned = true;
                T holder = holders.get(cursor.last);
                if (holder != null && trySave.test(holder)) this.writes++;
            }
            return this.writes - before;
        }
        finally
        {
            this.running = false;
            this.remaining -= this.clock.getAsLong() - start;
        }
    }
}
