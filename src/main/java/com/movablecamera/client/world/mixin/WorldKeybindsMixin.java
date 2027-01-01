package com.movablecamera.client.world.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.movablecamera.client.world.WorldKeysScreen;
import net.minecraft.client.gui.screen.option.KeybindsScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.option.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeybindsScreen.class)
abstract class WorldKeybindsMixin
{
    @ModifyExpressionValue(method = "render", at = @At(value = "FIELD",
        target = "Lnet/minecraft/client/option/GameOptions;allKeys:[Lnet/minecraft/client/option/KeyBinding;"))
    private KeyBinding[] movablecamera$resetState(KeyBinding[] keys)
    {
        return (Object) this instanceof WorldKeysScreen screen ? screen.bindings() : keys;
    }

    // Reset All normally iterates GameOptions.allKeys. Replace that action with one atomic world-only write.
    @Inject(method = "method_38532", at = @At("HEAD"), cancellable = true)
    private void movablecamera$resetWorlds(ButtonWidget button, CallbackInfo ci)
    {
        if ((Object) this instanceof WorldKeysScreen screen)
        {
            ci.cancel();
            screen.resetBindings();
        }
    }
}
