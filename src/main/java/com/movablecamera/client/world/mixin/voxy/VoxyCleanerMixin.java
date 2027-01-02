package com.movablecamera.client.world.mixin.voxy;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.movablecamera.client.world.VoxyHandoff;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@Pseudo
@Mixin(targets = {"me.cortex.voxy.commonImpl.VoxyInstance", "me.cortex.voxy.client.core.model.ModelBakerySubsystem"}, remap = false)
abstract class VoxyCleanerMixin
{
    @Unique private final CountDownLatch movablecamera$stop = new CountDownLatch(1);

    // The world cleaner and model processor both clear their running flag before join.
    // Wake only the idle sleep, never interrupt processing or shorten join itself.
    @WrapOperation(method = {"lambda$new$1()V", "lambda$new$0()V"},
        at = @At(value = "INVOKE", target = "Ljava/lang/Thread;sleep(J)V"), require = 0)
    private void movablecamera$wait(long millis, Operation<Void> original) throws InterruptedException
    {
        if ((millis == 1000L || millis == 10L) && this.movablecamera$stop != null && VoxyHandoff.supported())
            this.movablecamera$stop.await(millis, TimeUnit.MILLISECONDS);
        else original.call(millis);
    }

    @Inject(method = "shutdown()V", at = @At(value = "INVOKE", target = "Ljava/lang/Thread;join()V"), require = 0)
    private void movablecamera$wakeOnShutdown(CallbackInfo ci)
    {
        if (VoxyHandoff.switching()) this.movablecamera$stop.countDown();
    }
}
