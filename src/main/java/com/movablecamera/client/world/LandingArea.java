package com.movablecamera.client.world;

import com.movablecamera.client.world.mixin.ServerAccess;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.Unit;
import net.minecraft.util.Util;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.ForcedChunkState;
import net.minecraft.world.World;

import java.io.IOException;
import java.util.Comparator;
import java.util.function.BooleanSupplier;

/** Called on the server thread. A radius r+1 ticket makes the inner (2r+1)^2 chunks sendable. */
public final class LandingArea
{
    /** Swap two watch positions, preserving the exact set of vanilla chunk and entity updates. */
    public static ChunkPos centerFirst(ChunkPos first, ChunkPos center, ChunkPos pos)
    {
        if (pos.equals(first)) return center;
        if (pos.equals(center)) return first;
        return pos;
    }

    private static final ChunkTicketType<ChunkPos> LANDING = ChunkTicketType.create("movablecamera_landing", Comparator.comparingLong(ChunkPos::toLong));
    private final ServerWorld world;
    private final ChunkPos center;
    private final int radius;
    private int releaseTicks;
    private int streamingDistance;
    private int requestedDistance;
    private boolean rapidReturn;
    private long retainSpawnUntil;
    private boolean spawnTicket;
    private final DeferredStart spawn = new DeferredStart();
    private boolean released;

    record Location(String dimension, int x, int z) {}

    static Location location(NbtCompound player, int spawnX, int spawnZ)
    {
        if (player == null) return new Location("minecraft:overworld", spawnX >> 4, spawnZ >> 4);
        var pos = player.getList("Pos", NbtElement.DOUBLE_TYPE);
        double x = pos.getDouble(0);
        double z = pos.getDouble(2);
        if (pos.size() != 3 || !Double.isFinite(x) || !Double.isFinite(z) || Math.abs(x) >= 30000000 || Math.abs(z) >= 30000000)
            throw new IllegalArgumentException("Invalid saved position");
        return new Location(player.getString("Dimension"), (int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
    }

    LandingArea(IntegratedServer server, int radius, boolean first, boolean keepSpawn) throws IOException
    {
        ServerWorld overworld = server.getOverworld();
        var spawn = overworld.getSpawnPos();
        var player = WorldProtection.landingPlayer(server);
        Location location = location(player, spawn.getX(), spawn.getZ());
        Identifier id = Identifier.tryParse(location.dimension());
        if (id == null) throw new IllegalArgumentException("Invalid saved dimension");
        RegistryKey<World> key = RegistryKey.of(RegistryKeys.WORLD, id);
        this.world = server.getWorld(key);
        if (this.world == null) throw new IllegalArgumentException("Missing saved dimension " + id);
        this.center = new ChunkPos(location.x(), location.z());
        this.radius = radius;
        this.world.getChunkManager().addTicket(LANDING, this.center, radius + 1, this.center);
        if (!first)
        {
            this.spawnTicket = keepSpawn;
            if (keepSpawn) this.retainSpawnUntil = Util.getMeasuringTimeMs() + 20000L;
            else overworld.getChunkManager().removeTicket(ChunkTicketType.START, new ChunkPos(spawn), 11, Unit.INSTANCE);
        }
    }

    boolean trimSpawn(IntegratedServer server)
    {
        if (this.retainSpawnUntil == 0) return false;
        if (Util.getMeasuringTimeMs() < this.retainSpawnUntil && WorldSelections.headroom() >= (768L << 20)) return false;
        var overworld = server.getOverworld();
        overworld.getChunkManager().removeTicket(ChunkTicketType.START, new ChunkPos(overworld.getSpawnPos()), 11, Unit.INSTANCE);
        this.spawnTicket = false;
        this.retainSpawnUntil = 0;
        return true;
    }

    /** Keep a paid-for START ticket warm. Do not turn an unvisited destination into
     * hundreds of pending terrain writes just because it has a shortcut. */
    void primeSpawn(IntegratedServer server)
    {
        if (this.spawnTicket) this.retainSpawnUntil = Util.getMeasuringTimeMs() + 60000L;
    }

    /** Limit the initial watch set only. GameJoin still advertises the real render distance,
     * so the client can keep a single renderer and a single worker pool. */
    void prepareStream(int distance, boolean rapidReturn)
    {
        this.rapidReturn = rapidReturn;
        this.requestedDistance = distance;
        this.streamingDistance = Math.min(2, distance);
        this.world.getChunkManager().applyViewDistance(this.streamingDistance);
    }

    static int nextDistance(int current, int target)
    {
        return Math.min(target, current + Math.max(1, current / 2));
    }

    static boolean rapidReturn(long departure, long now)
    {
        return departure != 0 && now >= departure && now - departure < 2000L;
    }

    /** Runs at ticks 20, 18, ... 2 of the landing ticket. Send already-warm chunks first.
     * Under load or when bouncing between worlds, avoid building distant meshes just
     * to discard them at logout. Preserve enough steps to restore the full view. */
    static int streamStep(int current, int target, int warm, int remaining, boolean defer)
    {
        if (remaining == 20) return Math.min(target, Math.max(current, warm));
        int next = nextDistance(current, target);
        if (!defer || remaining <= 12) return next;
        int reachable = current;
        for (int step = remaining - 2; step > 0 && reachable < target; step -= 2)
            reachable = nextDistance(reachable, target);
        return reachable >= target ? current : next;
    }

    int warm(BooleanSupplier budget)
    {
        var chunks = this.world.getChunkManager();
        chunks.tick(budget, false);
        int ready = 0;
        for (int x = this.center.x - this.radius; x <= this.center.x + this.radius; x++)
        {
            for (int z = this.center.z - this.radius; z <= this.center.z + this.radius; z++)
            {
                if (chunks.isTickingFutureReady(ChunkPos.toLong(x, z))) ready++;
            }
        }
        int side = 2 * this.radius + 1;
        return 100 * ready / (side * side);
    }

    void resume(IntegratedServer server, boolean deferredSpawn)
    {
        this.retainSpawnUntil = 0;
        if (deferredSpawn)
        {
            for (ServerWorld dimension : server.getWorlds())
            {
                ForcedChunkState forced = dimension.getPersistentStateManager().get(ForcedChunkState::fromNbt, "chunks");
                if (forced == null) continue;
                for (long pos : forced.getChunks()) dimension.getChunkManager().setChunkForced(new ChunkPos(pos), true);
            }
            ((ServerAccess) server).movablecamera$updateSpawning();
        }
        this.releaseTicks = 20;
    }

    boolean hasSpawnTicket() { return this.spawnTicket; }

    boolean streamReady() { return this.released; }

    /** Each temporary spawn ticket used to generate real dirty terrain, even if the
     * player immediately returned to the picker. Do no speculative generation at all
     * on short visits. The landing and explicit forced tickets are independent. */
    static final class DeferredStart
    {
        private int age;
        private boolean issued;

        boolean advance(boolean remote, boolean busy)
        {
            if (this.issued) return false;
            if (!remote && ++this.age < (busy ? 60 : 38)) return false;
            this.issued = true;
            return true;
        }
    }

    boolean tickActive(boolean storageBusy)
    {
        var server = this.world.getServer();
        if (!this.spawnTicket && this.spawn.advance(server.isRemote(), storageBusy))
        {
            var overworld = server.getOverworld();
            overworld.getChunkManager().addTicket(ChunkTicketType.START, new ChunkPos(overworld.getSpawnPos()), 11, Unit.INSTANCE);
            this.spawnTicket = true;
        }
        if (this.released) return this.spawnTicket;
        if (this.streamingDistance > 0 && this.streamingDistance < this.requestedDistance)
        {
            // A settings change or opening to LAN takes priority over the short ramp.
            int current = this.world.getServer().getPlayerManager().getViewDistance();
            if (this.world.getServer().isRemote() || current != this.requestedDistance)
            {
                this.world.getChunkManager().applyViewDistance(current);
                this.streamingDistance = 0;
            }
            else if (this.releaseTicks % 2 == 0)
            {
                int next = streamStep(this.streamingDistance, current, this.radius, this.releaseTicks,
                    storageBusy || this.rapidReturn);
                if (next != this.streamingDistance)
                {
                    this.streamingDistance = next;
                    this.world.getChunkManager().applyViewDistance(next);
                }
            }
        }
        if (--this.releaseTicks > 0) return false;
        this.release();
        return this.spawnTicket;
    }

    void release()
    {
        if (this.released) return;
        if (this.streamingDistance > 0 && this.streamingDistance != this.requestedDistance)
            this.world.getChunkManager().applyViewDistance(this.world.getServer().getPlayerManager().getViewDistance());
        this.world.getChunkManager().removeTicket(LANDING, this.center, this.radius + 1, this.center);
        this.released = true;
    }
}
