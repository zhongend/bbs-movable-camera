package com.movablecamera.client.world.mixin.voxy;

import com.movablecamera.client.world.VoxyHandoff;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Pseudo
@Mixin(targets = "me.cortex.voxy.common.thread.UnifiedServiceThreadPool", remap = false)
abstract class VoxyWorkerPoolMixin
{
    // 0.2.14-alpha polls the synchronized worker list *after* stopping services and
    // releasing the workers. Retain every check and the wait until the list is empty.
    @ModifyArg(method = "shutdown()V", at = @At(value = "INVOKE", target = "Ljava/lang/Thread;sleep(J)V"), require = 0)
    private long movablecamera$pollDepartingWorkers(long millis)
    {
        return millis == 100L && VoxyHandoff.switching() ? 1L : millis;
    }
}
