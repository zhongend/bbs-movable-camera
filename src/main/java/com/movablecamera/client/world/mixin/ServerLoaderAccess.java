package com.movablecamera.client.world.mixin;

import net.minecraft.resource.ResourcePackManager;
import net.minecraft.server.SaveLoader;
import net.minecraft.server.integrated.IntegratedServerLoader;
import net.minecraft.world.level.storage.LevelStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(IntegratedServerLoader.class)
public interface ServerLoaderAccess
{
    @Invoker("createSaveLoader")
    SaveLoader movablecamera$load(LevelStorage.Session session, boolean safeMode, ResourcePackManager packs) throws Exception;
}
