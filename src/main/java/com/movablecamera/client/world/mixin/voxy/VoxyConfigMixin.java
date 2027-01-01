package com.movablecamera.client.world.mixin.voxy;

import com.movablecamera.client.world.VoxyHandoff;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "me.cortex.voxy.client.config.VoxyConfig", remap = false)
abstract class VoxyConfigMixin
{
    // Report the render gate without writing to Voxy's config or changing the selected distance.
    @Inject(method = "isRenderingEnabled()Z", at = @At("RETURN"), cancellable = true, require = 0)
    private void movablecamera$deferDistantRenderer(CallbackInfoReturnable<Boolean> ci)
    {
        if (ci.getReturnValueZ() && VoxyHandoff.deferred(MinecraftClient.getInstance())) ci.setReturnValue(false);
    }
}
