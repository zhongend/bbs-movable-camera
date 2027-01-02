package com.movablecamera.client.world.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.movablecamera.client.world.CheckpointWrites;
import net.minecraft.world.storage.ChunkStreamVersion;
import net.minecraft.world.storage.RegionFile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.io.OutputStream;

@Mixin(RegionFile.class)
abstract class RegionCompressionMixin
{
    @WrapOperation(method = "getChunkOutputStream", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/storage/ChunkStreamVersion;wrap(Ljava/io/OutputStream;)Ljava/io/OutputStream;"))
    private OutputStream movablecamera$zlib(ChunkStreamVersion version, OutputStream buffer, Operation<OutputStream> original)
    {
        OutputStream fast = CheckpointWrites.fastStream(version, buffer);
        return fast != null ? fast : original.call(version, buffer);
    }
}
