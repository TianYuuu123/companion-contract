package com.playermaid.mixin.client;

import com.github.tartaricacid.touhoulittlemaid.client.overlay.BroomTipsOverlay;
import com.github.tartaricacid.touhoulittlemaid.entity.item.EntityBroom;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Hides Touhou Little Maid's "Needs a maid to fly" broom overlay when a master (direct or superior)
 * and their contracted player maid are co-riding Marisa's Broom, or when a self-contracted player flies solo.
 */
@Mixin(value = BroomTipsOverlay.class, remap = false)
public abstract class BroomTipsOverlayMixin {

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void playermaid$hideTipsWhenCoRidingWithMaid(
            ForgeGui gui,
            GuiGraphics guiGraphics,
            float partialTick,
            int screenWidth,
            int screenHeight,
            CallbackInfo ci
    ) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !(player.getVehicle() instanceof EntityBroom broom)) {
            return;
        }
        if (MaidRelationManager.isSelfContract(player)) {
            ci.cancel();
            return;
        }
        List<Entity> passengers = broom.getPassengers();
        if (passengers.size() == 2
                && passengers.get(0) instanceof Player p0
                && passengers.get(1) instanceof Player p1) {
            if (MaidRelationManager.isSuperiorMaster(p0, p1) || MaidRelationManager.isSuperiorMaster(p1, p0)) {
                ci.cancel();
            }
        }
    }
}
