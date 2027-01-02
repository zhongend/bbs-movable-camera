package com.movablecamera.client.world.mixin;

import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RenderTickCounter.class)
public interface FilmClockMixin
{
    @Accessor("prevTimeMillis")
    void movablecamera$previousTime(long time);
}
