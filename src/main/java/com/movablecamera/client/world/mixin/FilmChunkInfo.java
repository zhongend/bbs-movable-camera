package com.movablecamera.client.world.mixin;

import net.minecraft.client.render.chunk.ChunkBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "net.minecraft.client.render.WorldRenderer$ChunkInfo")
public interface FilmChunkInfo
{
    @Accessor("chunk") ChunkBuilder.BuiltChunk movablecamera$chunk();
}
