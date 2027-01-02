package com.movablecamera.client.world.mixin;

import com.movablecamera.client.world.MovieRendering;
import net.minecraft.client.render.chunk.ChunkBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkBuilder.class)
abstract class FilmBuilderMixin implements MovieRendering.Workers
{
    @Unique private int movablecamera$buffers;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void movablecamera$init(CallbackInfo ci)
    {
        movablecamera$buffers = ((ChunkBuilder) (Object) this).getFreeBufferCount();
    }

    @Override public int movablecamera$capacity() { return movablecamera$buffers; }
}
