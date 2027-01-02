package com.movablecamera.client.world.mixin;

import com.movablecamera.client.world.FilmTransitionCoordinator;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.Films;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Films.class, remap = false)
abstract class FilmPlaybackMixin
{
    @Inject(method = "playFilm(Ljava/lang/String;Z)V", at = @At("HEAD"))
    private static void movablecamera$request(String id, boolean camera, CallbackInfo ci)
    {
        FilmTransitionCoordinator.requestPlay(id, camera);
    }

    @Inject(method = "playFilm(Lmchorse/bbs_mod/film/Film;Z)V", at = @At("RETURN"))
    private static void movablecamera$playing(Film film, boolean camera, CallbackInfo ci)
    {
        FilmTransitionCoordinator.started(film, camera);
    }
}
