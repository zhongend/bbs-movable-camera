package com.movablecamera.client.world;

import com.movablecamera.client.world.mixin.FilmChunkInfo;
import com.movablecamera.client.world.mixin.FilmTerrainAccess;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.chunk.ChunkBuilder;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.ChunkSectionPos;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Fabric's frex_flawless_frames entrypoint is called by compatible renderers
 * (including Sodium). Each provider gives this addon its own independent token.
 */
public final class MovieRendering implements Consumer<Function<String, Consumer<Boolean>>>
{
    private static final List<Consumer<Boolean>> providers = new ArrayList<>();

    @Override public void accept(Function<String, Consumer<Boolean>> provider)
    {
        providers.add(provider.apply("movablecamera"));
    }

    static void enable()
    {
        for (var provider : providers) provider.accept(true);
    }

    static void release()
    {
        for (var provider : providers)
        {
            try { provider.accept(false); }
            catch (RuntimeException ex) { WorldSwitcher.LOG.warn("Failed to release movie rendering", ex); }
        }
    }

    public interface Workers { int movablecamera$capacity(); }

    static boolean quiet(ClientWorld world, WorldRenderer renderer)
    {
        if (!world.hasNoChunkUpdaters() || world.getLightingProvider().hasUpdates()
            || !renderer.isTerrainRenderComplete()) return false;
        // Sodium substitutes its own renderer and does not maintain the vanilla
        // visibility graph. Its Flawless Frames path drains jobs and uploads.
        if (!providers.isEmpty()) return true;
        var builder = renderer.getChunkBuilder();
        if (builder == null) return false;
        var access = (FilmTerrainAccess) renderer;
        var graph = access.movablecamera$update();
        // ChunkBuilder.isEmpty() omits workers which already dequeued a job.
        return builder.getFreeBufferCount() == ((Workers) builder).movablecamera$capacity()
            && !access.movablecamera$pending() && (graph == null || graph.isDone() && !graph.isCancelled())
            && access.movablecamera$completed().isEmpty() && !access.movablecamera$dirty().get();
    }

    static boolean meshesReady(ClientWorld world, WorldRenderer renderer, ChunkPos player, int view, boolean outsideHeight)
    {
        if (!providers.isEmpty()) return true;
        // Only demand geometry in the actual visible list. Occluded underground
        // sections never get scheduled. A compiled all-air section is valid too.
        var visible = ((FilmTerrainAccess) renderer).movablecamera$visible();
        for (int i = 0; i < visible.size(); i++)
        {
            var chunk = ((FilmChunkInfo) visible.get(i)).movablecamera$chunk();
            if (!chunk.needsRebuild() && chunk.getData() != ChunkBuilder.ChunkData.EMPTY) continue;
            // Above/below the build limit vanilla seeds a square of sections,
            // including unsent corners. Never waive a received or watched column.
            if (!outsideHeight) return false;
            var origin = chunk.getOrigin();
            int x = ChunkSectionPos.getSectionCoord(origin.getX());
            int z = ChunkSectionPos.getSectionCoord(origin.getZ());
            if (ExportFrames.required(x - player.x, z - player.z, view, true)
                || world.getChunkManager().getWorldChunk(x, z, false) != null) return false;
        }
        return true;
    }
}
