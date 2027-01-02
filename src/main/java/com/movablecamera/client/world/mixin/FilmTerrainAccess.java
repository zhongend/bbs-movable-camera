package com.movablecamera.client.world.mixin;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.chunk.ChunkBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

@Mixin(WorldRenderer.class)
public interface FilmTerrainAccess
{
    @Accessor("shouldUpdate") boolean movablecamera$pending();
    @Accessor("fullUpdateFuture") Future<?> movablecamera$update();
    @Accessor("updateFinished") AtomicBoolean movablecamera$dirty();
    @Accessor("builtChunks") BlockingQueue<ChunkBuilder.BuiltChunk> movablecamera$completed();
    @Accessor("chunkInfos") ObjectArrayList<?> movablecamera$visible();
}
