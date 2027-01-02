package com.movablecamera.client.world.mixin;

import com.movablecamera.client.world.FilmTransitionCoordinator;
import mchorse.bbs_mod.ui.film.FilmQueueExporter;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = UIFilmPanel.class, remap = false)
abstract class FilmPanelMixin implements FilmTransitionCoordinator.QueueStatus
{
    @Shadow private FilmQueueExporter queueExporter;
    @Override public boolean movablecamera$exporting() { return queueExporter != null; }

    @Inject(method = "updateLogic", at = @At("HEAD"), cancellable = true)
    private void movablecamera$exportRange(CallbackInfo ci)
    {
        // Export owns its half-open interval. Editor looping would seek at end - 1.
        if (com.movablecamera.client.world.CrossFilmExport.owns((UIFilmPanel) (Object) this)) ci.cancel();
    }

    @Inject(method = "leaveEditing", at = @At("HEAD"))
    private void movablecamera$leave(CallbackInfo ci)
    {
        FilmTransitionCoordinator.stopClock(((UIFilmPanel) (Object) this).getRunner());
    }

    /* Both the play button and Keys.PLAUSE use this exact callback. Recorders call
       togglePlayback directly, so they never acquire a playback session. */
    @Inject(method = "<init>", at = @At("RETURN"))
    private void movablecamera$bindPlay(CallbackInfo ci)
    {
        UIFilmPanel panel = (UIFilmPanel) (Object) this;
        var button = panel.preview.plause;
        var original = button.callback;
        button.callback = icon ->
        {
            original.accept(icon);
            FilmTransitionCoordinator.playButton(panel);
        };
    }
}
