package com.movablecamera.client.world.mixin.voxy;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.movablecamera.client.world.LocalWorld;
import com.movablecamera.client.world.VoxyHandoff;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "me.cortex.voxy.client.VoxyClientInstance", remap = false)
abstract class VoxyClientMixin
{
    @WrapOperation(method = "shutdown()V", at = @At(value = "INVOKE",
        target = "Lme/cortex/voxy/client/core/RenderResourceReuse;clearResources()V"), require = 0)
    private void movablecamera$cacheBuffers(Operation<Void> original)
    {
        if (VoxyHandoff.switching()) LocalWorld.clearRenderCache(() -> original.call());
        else original.call();
    }
}
