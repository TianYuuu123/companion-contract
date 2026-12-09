package com.playermaid.mixin;

import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Mixin accessor to reset ItemEntity#age during the Water Mirror Self-Contract ritual
 * so offered items never despawn while the player is gazing into the water.
 */
@Mixin(ItemEntity.class)
public interface ItemEntityAccessor {

    @Accessor("age")
    void playermaid$setAge(int age);
}
