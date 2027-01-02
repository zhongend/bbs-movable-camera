package com.movablecamera.client.world.mixin;

import mchorse.bbs_mod.BBSMod;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.io.File;

/** Inspect the supplier's current root before calling any BBS API that could create a folder. */
@Mixin(value = BBSMod.class, remap = false)
public interface FilmRootAccess
{
    @Accessor("worldFolder")
    static File movablecamera$worldFolder() { throw new AssertionError(); }
}
