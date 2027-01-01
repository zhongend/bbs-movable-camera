package com.movablecamera.client.world.mixin.voxy;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.movablecamera.client.world.VoxyHandoff;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "me.cortex.voxy.client.core.VoxyRenderSystem", remap = false)
abstract class VoxyRendererMixin
{
    @WrapWithCondition(method = "<init>", at = @At(value = "INVOKE", target = "Ljava/lang/System;gc()V"), require = 0)
    private boolean movablecamera$allowManualCollection()
    {
        return VoxyHandoff.allowExplicitGc();
    }
}
