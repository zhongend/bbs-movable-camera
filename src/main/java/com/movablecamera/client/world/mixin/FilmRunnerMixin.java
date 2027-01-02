package com.movablecamera.client.world.mixin;

import com.movablecamera.client.world.FilmTransitionCoordinator;
import mchorse.bbs_mod.camera.controller.RunnerCameraController;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RunnerCameraController.class, remap = false)
abstract class FilmRunnerMixin
{
    @Shadow private UIFilmPanel panel;

    @Inject(method = "setCursor(F)V", at = @At("HEAD"))
    private void movablecamera$seek(float tick, CallbackInfo ci) { FilmTransitionCoordinator.seek(this); }

    @Inject(method = "setPlaying(Z)V", at = @At("HEAD"))
    private void movablecamera$pause(boolean playing, CallbackInfo ci)
    {
        if (!playing) FilmTransitionCoordinator.stopClock(this);
    }

    @Inject(method = "update()V", at = @At("RETURN"))
    private void movablecamera$advance(CallbackInfo ci) { FilmTransitionCoordinator.editorTick(panel); }
}
