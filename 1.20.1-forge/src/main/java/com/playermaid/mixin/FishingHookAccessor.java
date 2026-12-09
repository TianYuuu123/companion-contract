package com.playermaid.mixin;

import net.minecraft.world.entity.projectile.FishingHook;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Mixin accessor to safely read FishingHook#nibble for automated player-maid fishing.
 */
@Mixin(FishingHook.class)
public interface FishingHookAccessor {

    @Accessor("nibble")
    int playermaid$getNibble();
}
