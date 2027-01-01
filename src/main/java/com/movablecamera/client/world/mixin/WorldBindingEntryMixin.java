package com.movablecamera.client.world.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.movablecamera.client.world.WorldKeysScreen;
import net.minecraft.client.gui.screen.option.ControlsListWidget;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ControlsListWidget.KeyBindingEntry.class)
abstract class WorldBindingEntryMixin
{
    @Shadow @Final private KeyBinding binding;
    @Shadow @Final private ButtonWidget editButton;
    @Shadow private boolean duplicate;

    @Inject(method = "update", at = @At("TAIL"))
    private void movablecamera$fullName(CallbackInfo ci)
    {
        if (!this.duplicate && this.binding instanceof WorldKeysScreen.Binding row)
            this.editButton.setTooltip(Tooltip.of(row.description()));
    }

    @WrapOperation(method = "method_19870", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/option/GameOptions;setKeyCode(Lnet/minecraft/client/option/KeyBinding;Lnet/minecraft/client/util/InputUtil$Key;)V"))
    private void movablecamera$resetRow(GameOptions options, KeyBinding key, InputUtil.Key code, Operation<Void> original)
    {
        if (key instanceof WorldKeysScreen.Binding) key.setBoundKey(code);
        else original.call(options, key, code);
    }
}
