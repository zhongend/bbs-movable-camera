package com.movablecamera.client.world.mixin;

import net.minecraft.world.level.storage.LevelStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LevelStorage.Session.class)
public interface SessionAccess
{
    @Invoker("checkValid") void movablecamera$checkLock();
}
