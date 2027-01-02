package com.movablecamera.client.world.mixin;

import com.movablecamera.client.world.WorldSwitcher;
import net.minecraft.client.Keyboard;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.BitSet;

@Mixin(Keyboard.class)
abstract class WorldKeyMixin
{
    @Unique private final BitSet movablecamera$consumed = new BitSet();

    @Inject(method = "onKey", at = @At("HEAD"), cancellable = true)
    private void movablecamera$direct(long window, int key, int scan, int action, int mods, CallbackInfo ci)
    {
        if (key < 0) return;
        if (action == GLFW.GLFW_RELEASE)
        {
            this.movablecamera$consumed.clear(key);
            return;
        }
        if (action == GLFW.GLFW_PRESS)
            this.movablecamera$consumed.set(key,
                key == GLFW.GLFW_KEY_ESCAPE && com.movablecamera.client.world.FilmTransitionCoordinator.escape()
                || WorldSwitcher.directKey(window, key, scan, mods));
        // Repeats must not reach the hotbar or V menu if a modifier is released first.
        if (this.movablecamera$consumed.get(key)) ci.cancel();
    }
}
