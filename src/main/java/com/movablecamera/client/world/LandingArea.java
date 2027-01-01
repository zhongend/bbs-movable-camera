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
    private long retainSpawnUntil;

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
        this.retainSpawnUntil = 0;
        return true;
    }

    /** A bound world may be entered and left again almost immediately. Start warming
     * vanilla's spawn ticket only after the small landing area is already usable. */
    void primeSpawn(IntegratedServer server)
    {
        var overworld = server.getOverworld();
        if (this.retainSpawnUntil == 0)
        {
            var chunks = overworld.getChunkManager();
            chunks.addTicket(ChunkTicketType.START, new ChunkPos(overworld.getSpawnPos()), 11, Unit.INSTANCE);
            chunks.tick(() -> false, false);
        }
        this.retainSpawnUntil = Util.getMeasuringTimeMs() + 60000L;
    }

    /** Limit the initial watch set only. GameJoin still advertises the real render distance,
     * so the client can keep a single renderer and a single worker pool. */
    void prepareStream(int distance)
    {
        this.requestedDistance = distance;
        this.streamingDistance = Math.min(2, distance);
        this.world.getChunkManager().applyViewDistance(this.streamingDistance);
    }

    static int nextDistance(int current, int target)
    {
        return Math.min(target, current + Math.max(1, current / 2));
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
        ServerWorld overworld = server.getOverworld();
        if (this.retainSpawnUntil == 0)
            overworld.getChunkManager().addTicket(ChunkTicketType.START, new ChunkPos(overworld.getSpawnPos()), 11, Unit.INSTANCE);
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

    boolean tickActive()
    {
        if (this.streamingDistance > 0 && this.streamingDistance < this.requestedDistance)
        {
            // A settings change or opening to LAN takes priority over the short ramp.
            int current = this.world.getServer().getPlayerManager().getViewDistance();
            if (this.world.getServer().isRemote() || current != this.requestedDistance)
            {
                this.world.getChunkManager().applyViewDistance(current);
                this.streamingDistance = 0;
            }
            else if (this.releaseTicks % 2 == 0 && this.releaseTicks < 20)
            {
                this.streamingDistance = nextDistance(this.streamingDistance, current);
                this.world.getChunkManager().applyViewDistance(this.streamingDistance);
            }
        }
        if (--this.releaseTicks > 0) return false;
        this.release();
        return true;
    }

    void release()
    {
        if (this.streamingDistance > 0 && this.streamingDistance != this.requestedDistance)
            this.world.getChunkManager().applyViewDistance(this.world.getServer().getPlayerManager().getViewDistance());
        this.world.getChunkManager().removeTicket(LANDING, this.center, this.radius + 1, this.center);
    }
}
