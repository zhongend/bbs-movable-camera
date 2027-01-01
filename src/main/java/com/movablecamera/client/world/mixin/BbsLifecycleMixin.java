package com.movablecamera.client.world.mixin;

import com.movablecamera.client.world.WorldSlot;
import mchorse.bbs_mod.BBSMod;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(value = BBSMod.class, remap = false)
abstract class BbsLifecycleMixin
{
    /* BBS 2.7 owns one global film root and one action manager. Filter only its two
       lifecycle callbacks. Avoid synthetic lambda names, which change between builds. */
    @ModifyArg(method = "registerEvents", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/fabricmc/fabric/api/event/Event;register(Ljava/lang/Object;)V"))
    private Object movablecamera$isolateWorlds(Object listener)
    {
        return WorldSlot.guardBbsListener(listener);
    }
}
