package com.movablecamera.client.world.mixin.voxy;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.movablecamera.client.world.VoxyHandoff;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "me.cortex.voxy.client.ClientSessionEvents", remap = false)
abstract class VoxySessionMixin
{
    @WrapWithCondition(method = "sessionStart()V", at = @At(value = "INVOKE",
        target = "Lme/cortex/voxy/commonImpl/VoxyCommon;createInstance()V"), require = 0)
    private static boolean movablecamera$deferHotSession()
    {
        return VoxyHandoff.startImmediately();
    }
}
