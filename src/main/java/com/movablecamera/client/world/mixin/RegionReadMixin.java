package com.movablecamera.client.world.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import com.movablecamera.client.world.WorldSlot;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.scanner.NbtScanner;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.RegionBasedStorage;
import net.minecraft.world.storage.RegionFile;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

@Mixin(RegionBasedStorage.class)
abstract class RegionReadMixin
{
    @Shadow @Final private Path directory;
    @Unique private final WorldSlot movablecamera$owner = WorldSlot.constructing();

    @WrapMethod(method = "write", require = 0)
    private void movablecamera$terrain(ChunkPos pos, NbtCompound data, Operation<Void> original) throws IOException
    {
        var save = this.movablecamera$owner == null ? null : this.movablecamera$owner.checkpointWrites();
        if (save != null && data != null && this.directory.endsWith("region"))
            save.terrain(data, () -> original.call(pos, data));
        else original.call(pos, data);
    }

    // Vanilla has already selected the actual open region on its serial worker. Only
    // skip the physical output stream, never a deletion, queue entry or final sync.
    @Inject(method = "write", cancellable = true, require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/storage/RegionFile;getChunkOutputStream(Lnet/minecraft/util/math/ChunkPos;)Ljava/io/DataOutputStream;"))
    private void movablecamera$unchangedEntity(ChunkPos pos, NbtCompound data, CallbackInfo ci, @Local RegionFile file)
    {
        if (this.movablecamera$owner == null) return;
        var checkpoint = this.movablecamera$owner.checkpointWrites();
        if (checkpoint == null) return;
        if (this.directory.endsWith("region")) checkpoint.terrainWrite();
        else if (this.directory.endsWith("entities")
            && checkpoint.unchanged(pos, data, file::getChunkInputStream)) ci.cancel();
    }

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
