package com.movablecamera.client.world.mixin;

import com.movablecamera.client.world.ArrivalScreen;
import com.movablecamera.client.world.WorldSlot;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.DownloadingTerrainScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
abstract class ClientArrivalMixin
{
    @Inject(method = "onGameJoin", at = @At("HEAD"))
    private void movablecamera$joinStart(CallbackInfo ci)
    {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!client.isOnThread()) return;
        WorldSlot slot = WorldSlot.arriving(client);
        if (slot != null) slot.startClientJoin();
    }

    @Inject(method = "onGameJoin", at = @At("RETURN"))
    private void movablecamera$worldCreated(CallbackInfo ci)
    {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!client.isOnThread() || client.getNetworkHandler() != (Object) this) return;
        WorldSlot slot = WorldSlot.arriving(client);
        if (slot != null) slot.clientWorldCreated();
    }

    @ModifyArg(method = "onGameJoin", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/MinecraftClient;setScreen(Lnet/minecraft/client/gui/screen/Screen;)V"))
    private Screen movablecamera$fastEntry(Screen screen)
    {
        if (screen instanceof DownloadingTerrainScreen && WorldSlot.arriving(MinecraftClient.getInstance()) != null)
            return new ArrivalScreen();
        return screen;
    }

    @Inject(method = "onPlayerPositionLook", at = @At("RETURN"))
    private void movablecamera$positioned(CallbackInfo ci)
    {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.getNetworkHandler() != (Object) this) return;
        WorldSlot slot = WorldSlot.arriving(client);
        if (slot == null) return;
        slot.receivedPosition();
        ArrivalScreen.checkLanding(client);
    }

    @Inject(method = "onChunkData", at = @At("RETURN"))
    private void movablecamera$chunkArrived(CallbackInfo ci)
    {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.currentScreen instanceof ArrivalScreen && client.getNetworkHandler() == (Object) this)
            ArrivalScreen.checkLanding(client);
    }
}
