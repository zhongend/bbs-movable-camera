package com.movablecamera.client.world;

import it.unimi.dsi.fastutil.longs.Long2ReferenceMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.world.chunk.WorldChunk;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Optional no-reload path for Sodium 0.5.13 + Voxy 0.2.14. The snapshot never holds a chunk or a mesh. */
final class VoxySections
{
    private final Method create;
    private final Method addSection;
    private final Method ingest;
    private final Field bounds;
    private final LongArrayList visible = new LongArrayList();
    private final LongArrayList columns = new LongArrayList();
    private int cursor;

    static VoxySections capture(MinecraftClient client)
    {
        boolean supported = FabricLoader.getInstance().getModContainer("sodium")
            .map(mod -> mod.getMetadata().getVersion().getFriendlyString().equals("0.5.13+mc1.20.1"))
            .orElse(false);
        if (!supported) return null;
        try
        {
            Class<?> iris = Class.forName("me.cortex.voxy.client.core.util.IrisUtil");
            if ((boolean) iris.getMethod("irisShaderPackEnabled").invoke(null)) return null;
            return new VoxySections(client);
        }
        catch (ReflectiveOperationException | RuntimeException | LinkageError mismatch)
        {
            WorldSwitcher.LOG.debug("Renderer does not expose the expected section layout; using normal reload", mismatch);
            return null;
        }
    }

    private VoxySections(MinecraftClient client) throws ReflectiveOperationException
    {
        Class<?> hook = Class.forName("me.cortex.voxy.client.core.IGetVoxyRenderSystem");
        this.create = hook.getMethod("voxy$createRenderer");
        this.bounds = Class.forName("me.cortex.voxy.client.core.VoxyRenderSystem").getField("chunkBoundRenderer");
        this.addSection = this.bounds.getType().getMethod("addSection", long.class);
        this.ingest = Class.forName("me.cortex.voxy.common.world.service.VoxelIngestService")
            .getMethod("tryAutoIngestChunk", WorldChunk.class);

        Class<?> renderer = Class.forName("me.jellysquid.mods.sodium.client.render.SodiumWorldRenderer");
        Object sodium = renderer.getMethod("instanceNullable").invoke(null);
        Object manager = renderer.getMethod("getRenderSectionManager").invoke(sodium);
        if (field(manager, "world") != client.world) throw new IllegalStateException("Stale section manager");
        var sections = (Long2ReferenceMap<?>) field(manager, "sectionByPosition");
        Method flags = Class.forName("me.jellysquid.mods.sodium.client.render.chunk.RenderSection").getMethod("getFlags");
        LongOpenHashSet seen = new LongOpenHashSet();
        // Match Voxy's normal on-upload rule: a zero-flag (empty) section is not an occluder.
        for (var section : sections.long2ReferenceEntrySet())
        {
            long pos = section.getLongKey();
            if ((int) flags.invoke(section.getValue()) != 0) this.visible.add(pos);
            long column = ChunkPos.toLong(ChunkSectionPos.unpackX(pos), ChunkSectionPos.unpackZ(pos));
            if (seen.add(column)) this.columns.add(column);
        }
    }

    private static Object field(Object instance, String name) throws ReflectiveOperationException
    {
        Field field = instance.getClass().getDeclaredField(name);
        if (!field.trySetAccessible()) throw new IllegalAccessException(name);
        return field.get(instance);
    }

    void attach(MinecraftClient client, Method renderer) throws ReflectiveOperationException
    {
        this.create.invoke(client.worldRenderer);
        Object system = renderer.invoke(null);
        if (system == null) throw new IllegalStateException("Voxy renderer unavailable");
        Object tracker = this.bounds.get(system);
        for (int i = 0; i < this.visible.size(); i++) this.addSection.invoke(tracker, this.visible.getLong(i));
        this.visible.clear();
    }

    /** Let Voxy ingest columns that were already loaded while its session was deferred.
     * Resolve them again on the client thread so an unloaded chunk is never generated or pinned. */
    boolean feed(ClientWorld world) throws ReflectiveOperationException
    {
        long stop = System.nanoTime() + 1000000L;
        int limit = Math.min(this.cursor + 4, this.columns.size());
        while (this.cursor < limit)
        {
            long pos = this.columns.getLong(this.cursor++);
            WorldChunk chunk = world.getChunkManager().getWorldChunk(ChunkPos.getPackedX(pos), ChunkPos.getPackedZ(pos), false);
            if (chunk != null) this.ingest.invoke(null, chunk);
            if (System.nanoTime() >= stop) break;
        }
        return this.cursor == this.columns.size();
    }
}
