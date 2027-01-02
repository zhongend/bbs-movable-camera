package com.movablecamera.client.world.mixin;

import com.movablecamera.client.world.CheckpointWrites;
import com.movablecamera.client.world.WorldSlot;
import it.unimi.dsi.fastutil.ints.Int2BooleanFunction;
import net.minecraft.util.thread.TaskExecutor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(TaskExecutor.class)
abstract class StorageQueueMixin implements CheckpointWrites.Queue
{
    @Unique private WorldSlot movablecamera$storage;

    @Override
    public void movablecamera$storageOwner(WorldSlot owner)
    {
        this.movablecamera$storage = owner;
    }

    @ModifyArg(method = "run", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/util/thread/TaskExecutor;runWhile(Lit/unimi/dsi/fastutil/ints/Int2BooleanFunction;)I"))
    private Int2BooleanFunction movablecamera$checkpointBatch(Int2BooleanFunction vanilla)
    {
        WorldSlot owner = this.movablecamera$storage;
        if (owner == null) return vanilla;
        CheckpointWrites checkpoint = owner.checkpointWrites();
        return checkpoint == null ? vanilla : checkpoint.batch(owner, vanilla);
    }
}
