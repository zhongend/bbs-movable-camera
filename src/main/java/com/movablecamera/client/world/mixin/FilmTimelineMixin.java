package com.movablecamera.client.world.mixin;

import com.movablecamera.client.world.FilmTransitionCoordinator;
import mchorse.bbs_mod.ui.film.UIClips;
import mchorse.bbs_mod.ui.framework.UIContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = UIClips.class, remap = false)
abstract class FilmTimelineMixin
{
    /* Disarm before a drag can move a cue under a running cursor, even before edit commit. */
    @Inject(method = "handleLeftClick", at = @At("HEAD"))
    private void movablecamera$edit(UIContext context, int x, int y, boolean ctrl, boolean shift,
                                    boolean alt, CallbackInfoReturnable<Boolean> ci)
    {
        FilmTransitionCoordinator.timeline();
    }
}
