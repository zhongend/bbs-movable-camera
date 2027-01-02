package com.movablecamera.client.world.mixin;

import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.film.WorldVideoExportSession;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = BBSModClient.class, remap = false)
public interface FilmClientMixin
{
    @Accessor("worldExportSession")
    static WorldVideoExportSession movablecamera$exportSession() { throw new AssertionError(); }
}
