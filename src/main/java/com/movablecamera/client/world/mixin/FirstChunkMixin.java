package com.movablecamera.client.world.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.movablecamera.client.world.LandingArea;
import com.movablecamera.client.world.IdleChunkSaves;
import com.movablecamera.client.world.WorldSlot;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.network.packet.s2c.play.ChunkDataS2CPacket;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkHolder;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.server.world.ThreadedAnvilChunkStorage;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.WorldChunk;
import org.apache.commons.lang3.mutable.MutableObject;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.BooleanSupplier;

@Mixin(ThreadedAnvilChunkStorage.class)
abstract class FirstChunkMixin implements IdleChunkSaves.Inspection
{
    @Shadow @Final private ServerWorld world;

    // Vanilla clears the dirty flag before serialization and catches exceptions here,
    // before StorageIoWorker has a future to observe. Preserve the chunk for retry.
    @Inject(method = "save(Lnet/minecraft/world/chunk/Chunk;)Z", require = 0, at = @At(value = "INVOKE",
        target = "Lorg/slf4j/Logger;error(Ljava/lang/String;[Ljava/lang/Object;)V", remap = false))
    private void movablecamera$serializationFailed(Chunk chunk, CallbackInfoReturnable<Boolean> ci)
    {
        if (this.world.getServer() instanceof WorldSlot.Owner owner)
        {
            owner.movablecamera$slot().storageFailure();
            chunk.setNeedsSaving(true);
        }
    }

    @Shadow private volatile Long2ObjectLinkedOpenHashMap<ChunkHolder> chunkHolders;
    @Shadow protected abstract ChunkHolder getCurrentChunkHolder(long pos);
    @Shadow private boolean save(ChunkHolder holder) { throw new AssertionError(); }
    @Unique private final IdleChunkSaves.Cursor movablecamera$cursor = new IdleChunkSaves.Cursor();
    @Unique private boolean movablecamera$early;

    @Override
    public boolean movablecamera$terrainClean()
    {
        var holders = this.chunkHolders;
        for (ChunkHolder holder : holders.values())
        {
            if (!holder.isAccessible()) continue;
            var future = holder.getSavingFuture();
            if (!future.isDone() || future.isCompletedExceptionally()) return false;
            Chunk chunk = future.getNow(null);
            if (chunk == null || chunk instanceof WorldChunk && chunk.needsSaving()) return false;
        }
        return holders == this.chunkHolders;
    }

    // C2ME can replace the entire autosave loop inside unloadChunks. At this point
    // the vanilla snapshot and its save(ChunkHolder) path are still available.
    @Inject(method = "tick", at = @At("TAIL"), require = 0)
    private void movablecamera$drainWhilePlaying(BooleanSupplier spare, CallbackInfo ci)
    {
        var server = this.world.getServer();
        if (!(server instanceof WorldSlot.Owner owner) || !server.isOnThread() || server.isSaving()
            || server.isRemote() || this.world.isSavingDisabled()) return;
        WorldSlot slot = owner.movablecamera$slot();
        if (!slot.canSaveEarly()) return;
        var holders = this.chunkHolders;
        slot.advancedChunks(slot.idleSaves().drain(this.movablecamera$cursor, holders,
            () -> holders == this.chunkHolders && slot.canSaveEarly() && spare.getAsBoolean(),
            this::movablecamera$tryEarlySave));
    }

    @Unique
    private boolean movablecamera$tryEarlySave(ChunkHolder holder)
    {
        if (!holder.isAccessible()) return false;
        var ready = holder.getSavingFuture();
        if (!ready.isDone() || ready.isCompletedExceptionally()) return false;
        Chunk chunk = ready.getNow(null);
        if (!(chunk instanceof WorldChunk) || !chunk.needsSaving() || this.getCurrentChunkHolder(chunk.getPos().toLong()) != holder)
            return false;
        var server = this.world.getServer();
        var slot = ((WorldSlot.Owner) server).movablecamera$slot();
        if (!slot.canWriteAhead(server.getSavePath(WorldSavePath.ROOT))) return false;
        this.movablecamera$early = true;
        try
        {
            return slot.idleSaves().save(() -> this.save(holder), () -> server.execute(() ->
            {
                // Vanilla clears the dirty flag before queuing I/O. If the early
                // write failed, let a later vanilla save retry the same live chunk.
                // Never put an unloaded or replaced holder back into the world.
                if (this.getCurrentChunkHolder(chunk.getPos().toLong()) == holder) chunk.setNeedsSaving(true);
            }));
        }
        finally { this.movablecamera$early = false; }
    }

    @ModifyExpressionValue(method = "save(Lnet/minecraft/server/world/ChunkHolder;)Z", require = 0,
        at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/longs/Long2LongMap;getOrDefault(JJ)J", remap = false))
    private long movablecamera$shorterCooldown(long deadline)
    {
        return this.movablecamera$early ? IdleChunkSaves.earlierDeadline(deadline) : deadline;
    }

    @WrapOperation(method = "handlePlayerAddedOrRemoved", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/world/ThreadedAnvilChunkStorage;sendWatchPackets(Lnet/minecraft/server/network/ServerPlayerEntity;Lnet/minecraft/util/math/ChunkPos;Lorg/apache/commons/lang3/mutable/MutableObject;ZZ)V"))
    private void movablecamera$centerFirst(ThreadedAnvilChunkStorage storage, ServerPlayerEntity player, ChunkPos pos,
        MutableObject<ChunkDataS2CPacket> packet, boolean oldView, boolean newView, Operation<Void> original,
        @Share("first") LocalRef<ChunkPos> first)
    {
        // Latch the decision for this watch pass. The client may acknowledge the first
        // chunk and finish its login while the server is still iterating the other chunks.
        if (first.get() == null && !oldView && newView && player.getServer() instanceof WorldSlot.Owner owner
            && owner.movablecamera$slot().joining()) first.set(pos);
        if (first.get() != null) pos = LandingArea.centerFirst(first.get(), player.getChunkPos(), pos);
        original.call(storage, player, pos, packet, oldView, newView);
    }
}
