package com.movablecamera.client.world.mixin;

import com.movablecamera.client.world.HotSearchProvider;
import com.movablecamera.client.world.WorldSlot;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.search.SearchManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(MinecraftClient.class)
abstract class HotSearchMixin
{
    @ModifyArg(method = "initializeSearchProviders", index = 1, require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/search/SearchManager;put(Lnet/minecraft/client/search/SearchManager$Key;Lnet/minecraft/client/search/SearchManager$ProviderGetter;)V"))
    private <T> SearchManager.ProviderGetter<T> movablecamera$indexOnDemand(SearchManager.ProviderGetter<T> vanilla)
    {
        MinecraftClient client = (MinecraftClient) (Object) this;
        return values -> WorldSlot.arriving(client) == null ? vanilla.apply(values) : new HotSearchProvider<>(vanilla, values);
    }
}
