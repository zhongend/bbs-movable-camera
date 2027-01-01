package com.movablecamera.client.world.mixin;

import com.movablecamera.client.world.WorldSlot;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.WorldGenerationProgressListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
abstract class SpawnRegionMixin
{
    @Inject(method = "prepareStartRegion", at = @At("HEAD"), cancellable = true)
    private void movablecamera$deferSpawn(WorldGenerationProgressListener listener, CallbackInfo ci)
    {
        if ((Object) this instanceof WorldSlot.Owner owner && owner.movablecamera$slot().unvisited())
        {
            owner.movablecamera$slot().deferSpawn();
            ci.cancel();
        }
    }
}
