package com.movablecamera.client.world.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.movablecamera.client.world.WorldKeysScreen;
import net.minecraft.client.option.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Map;

@Mixin(KeyBinding.class)
abstract class WorldBindingMixin
{
    // Vanilla registers every KeyBinding in two static maps, even an unbound one. A
    // temporary row must not retain its screen or displace another mod's binding.
    @WrapOperation(method = "<init>(Ljava/lang/String;Lnet/minecraft/client/util/InputUtil$Type;ILjava/lang/String;)V",
        at = @At(value = "INVOKE", target = "Ljava/util/Map;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"),
        require = 2)
    private static Object movablecamera$skipWorldRow(Map<?, ?> map, Object key, Object value, Operation<Object> original)
    {
        return value instanceof WorldKeysScreen.Binding ? null : original.call(map, key, value);
    }
}
