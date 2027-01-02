package com.movablecamera.client.world.mixin;

import com.movablecamera.client.world.CheckpointWrites;
import com.movablecamera.client.world.WorldSlot;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.scanner.NbtScanner;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.thread.TaskExecutor;
import net.minecraft.world.storage.StorageIoWorker;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

@Mixin(StorageIoWorker.class)
abstract class StorageWorkerMixin
{
    @Shadow @Final private TaskExecutor<?> executor;
    // Capture the constructing server once. A worker pool thread can serve multiple worlds.
    @Unique private final WorldSlot movablecamera$owner = WorldSlot.constructing();

    @Inject(method = "<init>", at = @At("RETURN"))
    private void movablecamera$bindStorageQueue(CallbackInfo ci)
    {
        if (this.movablecamera$owner != null && this.executor instanceof CheckpointWrites.Queue queue)
            queue.movablecamera$storageOwner(this.movablecamera$owner);
    }

    @Inject(method = "setResult", at = @At("HEAD"), cancellable = true)
    private void movablecamera$stage(ChunkPos pos, NbtCompound data, CallbackInfoReturnable<CompletableFuture<Void>> ci)
    {
        if (this.movablecamera$owner != null && this.movablecamera$owner.stage((StorageIoWorker) (Object) this, pos, data))
        {
            ci.setReturnValue(CompletableFuture.completedFuture(null));
        }
    }

    @Inject(method = "readChunkData", at = @At("HEAD"), cancellable = true)
    private void movablecamera$read(ChunkPos pos, CallbackInfoReturnable<CompletableFuture<Optional<NbtCompound>>> ci)
    {
        if (this.movablecamera$owner == null) return;
        var data = this.movablecamera$owner.staged((StorageIoWorker) (Object) this, pos);
        if (data != null) ci.setReturnValue(CompletableFuture.completedFuture(data));
    }

    @Inject(method = "scanChunk", at = @At("HEAD"), cancellable = true)
    private void movablecamera$scan(ChunkPos pos, NbtScanner scanner, CallbackInfoReturnable<CompletableFuture<Void>> ci)
    {
        if (this.movablecamera$owner == null) return;
        var data = this.movablecamera$owner.staged((StorageIoWorker) (Object) this, pos);
        if (data == null) return;
        data.ifPresent(nbt -> nbt.accept(scanner));
        ci.setReturnValue(CompletableFuture.completedFuture(null));
    }

    @Inject(method = "setResult", at = @At("RETURN"))
    private void movablecamera$watchWrite(CallbackInfoReturnable<CompletableFuture<?>> ci)
    {
        if (this.movablecamera$owner != null) this.movablecamera$owner.observe(ci.getReturnValue(), true);
    }

    @Inject(method = {"readChunkData", "completeAll"}, at = @At("RETURN"))
    private void movablecamera$watchStorage(CallbackInfoReturnable<CompletableFuture<?>> ci)
    {
        if (this.movablecamera$owner != null) this.movablecamera$owner.observe(ci.getReturnValue());
    }
}
