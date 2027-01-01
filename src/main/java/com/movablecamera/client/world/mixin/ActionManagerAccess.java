package com.movablecamera.client.world.mixin;

import mchorse.bbs_mod.actions.ActionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;
import java.util.Map;

@Mixin(value = ActionManager.class, remap = false)
public interface ActionManagerAccess
{
    @Accessor("players") List<?> movablecamera$players();
    @Accessor("recorders") Map<?, ?> movablecamera$recorders();
}
