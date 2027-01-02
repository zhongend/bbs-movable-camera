package com.movablecamera.client.world.mixin;

import com.movablecamera.client.world.WorldSlot;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.Util;
import net.minecraft.util.crash.CrashReport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BooleanSupplier;

@Mixin(IntegratedServer.class)
abstract class IntegratedServerMixin implements WorldSlot.Owner
{
    @Shadow private boolean paused;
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

    @Inject(method = "tick", at = @At("RETURN"))
    private void movablecamera$pauseComplete(BooleanSupplier keepTicking, CallbackInfo ci)
    {
        this.movablecamera$slot.catchUpPause((IntegratedServer) (Object) this, this.paused);
        this.movablecamera$slot.finishedTick(this.paused);
        com.movablecamera.client.world.CrossFilmExport.serverTickEnded((IntegratedServer) (Object) this);
    }

    /** Upgrade the single vanilla pause save when a ready-world picker opens. */
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/integrated/IntegratedServer;saveAll(ZZZ)Z"))
    private boolean movablecamera$preparePause(IntegratedServer server, boolean quiet, boolean flush,
                                                boolean force, Operation<Boolean> original)
    {
        if (this.movablecamera$slot.consumeEarlyPause(server)) return true;
        if (!this.movablecamera$slot.takePauseRequest(server)) return original.call(server, quiet, flush, force);
        long started = Util.getEpochTimeMs();
        boolean saved = this.movablecamera$slot.flushCheckpoint(server.syncChunkWrites(),
            () -> original.call(server, quiet, true, true));
        if (saved) this.movablecamera$slot.verifyPause(server, started);
        return saved;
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
