package com.movablecamera.client.world.mixin;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.world.level.LevelProperties;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LevelProperties.class)
public interface LevelPropertiesAccess
{
    @Accessor("playerData") void movablecamera$playerData(NbtCompound nbt);
}
