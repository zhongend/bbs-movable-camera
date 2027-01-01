package com.movablecamera.client.world.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.movablecamera.client.world.LandingArea;
import com.movablecamera.client.world.WorldSlot;
import net.minecraft.network.packet.s2c.play.ChunkDataS2CPacket;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ThreadedAnvilChunkStorage;
import net.minecraft.util.math.ChunkPos;
import org.apache.commons.lang3.mutable.MutableObject;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ThreadedAnvilChunkStorage.class)
abstract class FirstChunkMixin
{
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
