package com.movablecamera.client.world.mixin;

import com.movablecamera.client.world.WorldSlot;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.film.FilmManager;
import mchorse.bbs_mod.utils.manager.BaseManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BaseManager.class, remap = false)
abstract class FilmSaveMixin
{
    @Inject(method = "save(Ljava/lang/String;Lmchorse/bbs_mod/data/types/MapType;)Z", at = @At("RETURN"))
    private void movablecamera$checkFilm(String id, MapType data, CallbackInfoReturnable<Boolean> ci)
    {
        if ((Object) this instanceof FilmManager) WorldSlot.filmSaved(id, ci.getReturnValueZ());
    }
}
