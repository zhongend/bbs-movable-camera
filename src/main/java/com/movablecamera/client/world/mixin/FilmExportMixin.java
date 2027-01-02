package com.movablecamera.client.world.mixin;

import com.movablecamera.client.world.CrossFilmExport;
import mchorse.bbs_mod.ui.film.UIFilmRecorder;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = UIFilmRecorder.class, remap = false)
abstract class FilmExportMixin
{
    @Shadow public UIFilmPanel editor;

    @Inject(method = "startRecording(IIII)V", at = @At("HEAD"), cancellable = true)
    private void movablecamera$export(int duration, int texture, int width, int height, CallbackInfo ci)
    {
        if (CrossFilmExport.begin(editor, duration, width, height)) ci.cancel();
    }

    @Inject(method = "isExporting", at = @At("HEAD"), cancellable = true)
    private void movablecamera$owns(CallbackInfoReturnable<Boolean> ci)
    {
        if (CrossFilmExport.owns(editor)) ci.setReturnValue(true);
    }

    @Inject(method = {"cancel", "stop"}, at = @At("HEAD"), cancellable = true)
    private void movablecamera$cancel(CallbackInfo ci)
    {
        if (CrossFilmExport.owns(editor) && CrossFilmExport.escape()) ci.cancel();
    }
}
