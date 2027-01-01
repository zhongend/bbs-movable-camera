package com.movablecamera.client.world.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.movablecamera.client.world.WorldKeysScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.option.ControlsListWidget;
import net.minecraft.client.gui.screen.option.KeybindsScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ControlsListWidget.class)
abstract class WorldControlsMixin
{
    @ModifyExpressionValue(method = "<init>", at = @At(value = "FIELD",
        target = "Lnet/minecraft/client/option/GameOptions;allKeys:[Lnet/minecraft/client/option/KeyBinding;"))
    private KeyBinding[] movablecamera$rows(KeyBinding[] keys, KeybindsScreen parent, MinecraftClient client)
    {
        return parent instanceof WorldKeysScreen screen ? screen.attach((ControlsListWidget) (Object) this) : keys;
    }

    // Leave the category translation intact. Save names are user text, never translation keys.
    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", ordinal = 1,
        target = "Lnet/minecraft/text/Text;translatable(Ljava/lang/String;)Lnet/minecraft/text/MutableText;"))
    private MutableText movablecamera$label(String label, Operation<MutableText> original, KeybindsScreen parent, MinecraftClient client)
    {
        return parent instanceof WorldKeysScreen ? Text.literal(label) : original.call(label);
    }
}
