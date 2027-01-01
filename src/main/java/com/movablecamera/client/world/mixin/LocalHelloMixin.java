package com.movablecamera.client.world.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.movablecamera.client.world.WorldSlot;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.packet.c2s.login.LoginQueryResponseC2SPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerLoginNetworkHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLoginNetworkHandler.class)
abstract class LocalHelloMixin
{
    @Shadow @Final private MinecraftServer server;
    @Shadow @Final private ClientConnection connection;

    // Wake the parked server when its local hello arrives. All login checks still run in vanilla.
    @Inject(method = "onHello", at = @At("RETURN"))
    private void movablecamera$wakeLogin(CallbackInfo ci)
    {
        this.movablecamera$wakeIfWaiting();
    }

    // Fabric handles query answers in a cancellable HEAD injection. Wrap the completed
    // handler so the normal handshake can continue without waiting for another 50 ms tick.
    @WrapMethod(method = "onQueryResponse", require = 0)
    private void movablecamera$answered(LoginQueryResponseC2SPacket packet, Operation<Void> original)
    {
        original.call(packet);
        this.movablecamera$wakeIfWaiting();
    }

    @Unique
    private void movablecamera$wakeIfWaiting()
    {
        if (this.connection.isLocal() && this.server instanceof WorldSlot.Owner owner
            && owner.movablecamera$slot().joining() && !this.server.isOnThread())
        {
            this.server.execute(() ->
            {
                if (owner.movablecamera$slot().joining() && this.connection.isOpen()
                    && this.connection.getPacketListener() == (Object) this && this.server.getCurrentPlayerCount() == 0)
                    this.server.getNetworkIo().tick();
            });
        }
    }
}
