package com.movablecamera.client.world.mixin;

import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ApiServices;
import net.minecraft.world.level.storage.LevelStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(MinecraftServer.class)
public interface ServerAccess
{
    @Accessor("apiServices") ApiServices movablecamera$services();
    @Accessor("session") LevelStorage.Session movablecamera$session();
    @Invoker("updateMobSpawnOptions") void movablecamera$updateSpawning();
}
