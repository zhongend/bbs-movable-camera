package com.movablecamera.client.world.mixin;

import com.movablecamera.client.world.CrossFilmExport;
import mchorse.bbs_mod.client.BBSRendering;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BBSRendering.class, remap = false)
abstract class FilmTextureMixin
{
    @Inject(method = "onRenderBeforeScreen", at = @At("RETURN"))
    private static void movablecamera$blit(CallbackInfo ci) { CrossFilmExport.blit(); }
}
