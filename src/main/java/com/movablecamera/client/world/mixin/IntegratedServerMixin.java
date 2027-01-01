package com.movablecamera.client.world.mixin;

import com.movablecamera.client.world.WorldSlot;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.crash.CrashReport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BooleanSupplier;

@Mixin(IntegratedServer.class)
abstract class IntegratedServerMixin implements WorldSlot.Owner
{
    @Unique private final WorldSlot movablecamera$slot = new WorldSlot();

    @Override
    public WorldSlot movablecamera$slot()
    {
        return this.movablecamera$slot;
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void movablecamera$standby(BooleanSupplier keepTicking, CallbackInfo ci)
    {
        if (this.movablecamera$slot.idleTick((IntegratedServer) (Object) this, keepTicking)) ci.cancel();
    }

    @Inject(method = "stop", at = @At("HEAD"), cancellable = true)
    private void movablecamera$hostLogout(boolean wait, CallbackInfo ci)
    {
        IntegratedServer server = (IntegratedServer) (Object) this;
        if (!wait && server.isOnThread() && this.movablecamera$slot.consumeLogout(server)) ci.cancel();
    }

    @Inject(method = "setCrashReport", at = @At("HEAD"), cancellable = true)
    private void movablecamera$backgroundFailure(CrashReport report, CallbackInfo ci)
    {
        if (this.movablecamera$slot.backgroundFailure(report)) ci.cancel();
    }
}
