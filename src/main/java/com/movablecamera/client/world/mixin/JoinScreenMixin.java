package com.movablecamera.client.world.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.movablecamera.client.world.CrossFilmExport;
import net.minecraft.client.render.RenderTickCounter;
import com.movablecamera.client.world.ArrivalScreen;
import com.movablecamera.client.world.LocalWorld;
import com.movablecamera.client.world.WorldSlot;
import com.movablecamera.client.world.WorldSwitcher;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Vanilla forces a progress-screen render inside joinWorld before installing the new ClientWorld. */
@Mixin(MinecraftClient.class)
abstract class JoinScreenMixin
{
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MinecraftClient;runTasks()V"), require = 0)
    private void movablecamera$localReplies(boolean tick, CallbackInfo ci)
    {
        WorldSwitcher.pumpTransition((MinecraftClient) (Object) this);
    }

    // The ordinary call includes BBS's own recording injection. Only bypass it for a
    // cross-film sample so two clocks can never advance the same server tick.
    @WrapOperation(method = "render", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/render/RenderTickCounter;beginRenderTick(J)I"))
    private int movablecamera$movieClock(RenderTickCounter counter, long time, Operation<Integer> original)
    {
        var clock = CrossFilmExport.clock();
        if (clock == null) return original.call(counter, time);
        int ticks = clock.advance(time);
        ((FilmClockMixin) counter).movablecamera$previousTime(time);
        counter.tickDelta = clock.fraction();
        counter.lastFrameDuration = clock.duration();
        mchorse.bbs_mod.client.BBSRendering.canRender = clock.sampling();
        return ticks;
    }

    // After screens and BBS compositing, before the final blit. Also runs without a world or HUD.
    @Inject(method = "render", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gl/Framebuffer;endWrite()V"))
    private void movablecamera$cover(boolean tick, CallbackInfo ci)
    {
        com.movablecamera.client.world.FilmTransitionCoordinator.finalFrame((MinecraftClient) (Object) this);
    }

    // Vanilla limits the no-world menu to 60 fps. During the short local handshake,
    // drain login tasks at the player's gameplay frame limit, keeping VSync intact.
    @Inject(method = "getFramerateLimit", at = @At("HEAD"), cancellable = true, require = 0)
    private void movablecamera$loginFrames(CallbackInfoReturnable<Integer> ci)
    {
        MinecraftClient client = (MinecraftClient) (Object) this;
        if (client.world == null && client.currentScreen instanceof ArrivalScreen arrival && arrival.initialFrames()
            && client.isWindowFocused() && client.getOverlay() == null && client.getWindow().getFramerateLimit() > 60)
        {
            ci.setReturnValue(Math.min(240, client.getWindow().getFramerateLimit()));
        }
    }

    @ModifyArg(method = "disconnect()V", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/MinecraftClient;disconnect(Lnet/minecraft/client/gui/screen/Screen;)V"))
    private Screen movablecamera$departing(Screen vanilla)
    {
        return LocalWorld.detaching() ? new ArrivalScreen() : vanilla;
    }

    // reset() normally performs a nested render and buffer swap on both ends of login.
    // Retain its audio, camera, connection and screen cleanup, then draw on the normal frame.
    @WrapWithCondition(method = "reset", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/MinecraftClient;render(Z)V"))
    private boolean movablecamera$skipIntermediateFrame(MinecraftClient client, boolean tick)
    {
        return tick || !(client.currentScreen instanceof ArrivalScreen);
    }

    @ModifyArg(method = "joinWorld", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/MinecraftClient;reset(Lnet/minecraft/client/gui/screen/Screen;)V"))
    private Screen movablecamera$joining(Screen vanilla)
    {
        MinecraftClient client = (MinecraftClient) (Object) this;
        if (client.getServer() instanceof WorldSlot.Owner owner && owner.movablecamera$slot().joining())
            return new ArrivalScreen();
        return vanilla;
    }
}
