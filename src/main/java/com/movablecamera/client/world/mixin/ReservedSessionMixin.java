package com.movablecamera.client.world.mixin;

import com.movablecamera.client.world.LocalWorld;
import net.minecraft.server.integrated.IntegratedServerLoader;
import net.minecraft.world.level.storage.LevelStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(IntegratedServerLoader.class)
abstract class ReservedSessionMixin implements LocalWorld.ReservedLoader
{
    @Unique private LevelStorage.Session movablecamera$reserved;

    @Override
    public void movablecamera$reserve(LevelStorage.Session session)
    {
        this.movablecamera$reserved = session;
    }

    @Inject(method = "createSession", at = @At("HEAD"), cancellable = true)
    private void movablecamera$takeSession(String id, CallbackInfoReturnable<LevelStorage.Session> ci)
    {
        if (this.movablecamera$reserved != null && id.equals(this.movablecamera$reserved.getDirectoryName()))
        {
            ci.setReturnValue(this.movablecamera$reserved);
            this.movablecamera$reserved = null;
        }
    }
}
