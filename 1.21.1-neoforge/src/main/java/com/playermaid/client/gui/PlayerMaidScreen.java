package com.playermaid.client.gui;

import com.playermaid.menu.PlayerMaidMenu;
import com.playermaid.network.SwitchMaidTabPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * Touhou Little Maid native-style inventory screen (Tab 0: Main Backpack).
 */
public class PlayerMaidScreen extends AbstractPlayerMaidScreen<PlayerMaidMenu> {

    public PlayerMaidScreen(PlayerMaidMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
    }

    @Override
    protected int getActiveTabIndex() {
        return SwitchMaidTabPayload.TAB_BACKPACK;
    }

    @Override
    protected void renderRightPanelBg(GuiGraphics guiGraphics, int left, int top) {
        // Draw 18x18 native TLM slot backgrounds for all maid slots (4 armor + 1 offhand + 36 inventory)
        for (int i = 0; i < PlayerMaidMenu.MASTER_INV_START && i < this.menu.slots.size(); i++) {
            Slot slot = this.menu.slots.get(i);
            guiGraphics.blit(BACKPACK, left + slot.x - 1, top + slot.y - 1, 8, 0, 18, 18);
        }
    }

    @Override
    protected void renderRightPanelLabels(GuiGraphics guiGraphics, String maidName) {
        Component backpackHeader = Component.translatable("gui.companion_contract.maid_backpack_label", maidName);
        String clippedHeader = clipText(backpackHeader.getString(), 160);
        guiGraphics.drawString(this.font, clippedHeader, 88, 34, 0x404040, false);

        Component offhandHint = Component.translatable("gui.companion_contract.equipment_label");
        String clippedHint = clipText(offhandHint.getString(), 58);
        guiGraphics.drawString(this.font, clippedHint, 190, 51, 0x606060, false);
    }
}
