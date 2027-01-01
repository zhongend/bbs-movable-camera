package com.movablecamera.client.world.mixin;

import com.mojang.authlib.yggdrasil.YggdrasilAuthenticationService;
import net.minecraft.client.MinecraftClient;
import net.minecraft.network.ClientConnection;
import net.minecraft.server.integrated.IntegratedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MinecraftClient.class)
public interface ClientAccess
{
    @Accessor("authenticationService") YggdrasilAuthenticationService movablecamera$authentication();
    @Accessor("server") void movablecamera$server(IntegratedServer server);
    @Accessor("integratedServerRunning") void movablecamera$running(boolean running);
    @Accessor("integratedServerConnection") void movablecamera$connection(ClientConnection connection);
}
