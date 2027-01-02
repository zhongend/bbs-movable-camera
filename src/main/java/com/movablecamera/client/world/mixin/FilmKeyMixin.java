package com.movablecamera.client.world.mixin;

import com.movablecamera.client.world.FilmTransitionCoordinator;
import mchorse.bbs_mod.BBSModClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BBSModClient.class, remap = false)
abstract class FilmKeyMixin
{
    @Inject(method = "getVideoRecorder", at = @At("HEAD"), cancellable = true)
    private static void movablecamera$exportClock(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<mchorse.bbs_mod.utils.VideoRecorder> ci)
    {
        var clock = com.movablecamera.client.world.CrossFilmExport.clock();
        if (clock != null) ci.setReturnValue(clock);
    }

    @Inject(method = "keyPlayFilm", at = @At("HEAD"), cancellable = true)
    private void movablecamera$stopFilm(CallbackInfo ci)
    {
        if (FilmTransitionCoordinator.control(false)) ci.cancel();
    }

    @Inject(method = "keyPauseFilm", at = @At("HEAD"), cancellable = true)
    private void movablecamera$pauseFilm(CallbackInfo ci)
    {
        if (FilmTransitionCoordinator.control(true)) ci.cancel();
    }

    @Inject(method = "keyPlayFilm", at = @At(value = "INVOKE",
        target = "Lmchorse/bbs_mod/film/Films;playFilm(Ljava/lang/String;Z)V"))
    private void movablecamera$userKey(CallbackInfo ci) { FilmTransitionCoordinator.playKey(); }
}
