package com.movablecamera.client.world.mixin;

import com.movablecamera.client.world.WorldSlot;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.scanner.NbtScanner;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.RegionBasedStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.file.Files;
import java.nio.file.Path;

@Mixin(RegionBasedStorage.class)
abstract class RegionReadMixin
{
    @Shadow @Final private Path directory;
    @Unique private final WorldSlot movablecamera$owner = WorldSlot.constructing();

    // Vanilla opens even a missing region with CREATE. During preload an absent file is an empty region.
    @Unique
    private boolean movablecamera$missing(ChunkPos pos)
    {
        return this.movablecamera$owner != null && this.movablecamera$owner.unvisited()
            && Files.notExists(this.directory.resolve("r." + pos.getRegionX() + "." + pos.getRegionZ() + ".mca"));
    }

    @Inject(method = "getTagAt", at = @At("HEAD"), cancellable = true)
    private void movablecamera$read(ChunkPos pos, CallbackInfoReturnable<NbtCompound> ci)
    {
        if (this.movablecamera$missing(pos)) ci.setReturnValue(null);
    }

    @Inject(method = "scanChunk", at = @At("HEAD"), cancellable = true)
    private void movablecamera$scan(ChunkPos pos, NbtScanner scanner, CallbackInfo ci)
    {
        if (this.movablecamera$missing(pos)) ci.cancel();
    }
}
