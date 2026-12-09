package com.playermaid.client.gui;

import com.playermaid.menu.PlayerMaidBaubleMenu;
import com.playermaid.network.SwitchMaidTabPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * Touhou Little Maid native-style Baubles screen (Tab 1: 9-slot maid bauble inventory).
 */
public class PlayerMaidBaubleScreen extends AbstractPlayerMaidScreen<PlayerMaidBaubleMenu> {

    public PlayerMaidBaubleScreen(PlayerMaidBaubleMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
    }

    @Override
    protected int getActiveTabIndex() {
        return SwitchMaidTabPayload.TAB_BAUBLES;
    }

    @Override
    protected boolean showBackpackTab() {
        return !this.menu.isSelfOpened();
    }

    @Override
    protected boolean canChangeTask() {
        return super.canChangeTask() || this.menu.isSelfContract();
    }

    @Override
    protected void renderRightPanelBg(GuiGraphics guiGraphics, int left, int top) {
        // Decorative TLM-inspired crimson/gold framed panel around the 3x3 bauble grid
        int frameLeft = left + 135;
        int frameTop = top + 65;
        int frameRight = left + 201;
        int frameBottom = top + 131;
        guiGraphics.fill(frameLeft - 1, frameTop - 1, frameRight + 1, frameBottom + 1, 0xFF3E2228);
        guiGraphics.fill(frameLeft, frameTop, frameRight, frameBottom, 0xFF7B333C);
        guiGraphics.fill(frameLeft + 2, frameTop + 2, frameRight - 2, frameBottom - 2, 0xFF8C424B);

        // Draw 18x18 native TLM slot backgrounds for all 9 bauble slots
        for (int i = PlayerMaidBaubleMenu.BAUBLE_START; i < PlayerMaidBaubleMenu.BAUBLE_END && i < this.menu.slots.size(); i++) {
            Slot slot = this.menu.slots.get(i);
            guiGraphics.blit(BACKPACK, left + slot.x - 1, top + slot.y - 1, 8, 0, 18, 18);
        }
    }

    @Override
    protected void renderRightPanelLabels(GuiGraphics guiGraphics, String maidName) {
        Component header = Component.translatable("gui.companion_contract.maid_baubles_label", maidName);
        String clippedHeader = clipText(header.getString(), 160);
        guiGraphics.drawString(this.font, clippedHeader, 88, 34, 0x404040, false);

        Component desc = Component.translatable("gui.companion_contract.maid_baubles_hint");
        String clippedDesc = clipText(desc.getString(), 162);
        int descX = 168 - this.font.width(clippedDesc) / 2;
        guiGraphics.drawString(this.font, clippedDesc, descX, 49, 0x606060, false);

        Component footer = Component.translatable("gui.companion_contract.maid_baubles_active");
        String clippedFooter = clipText(footer.getString(), 162);
        int footerX = 168 - this.font.width(clippedFooter) / 2;
        guiGraphics.drawString(this.font, clippedFooter, footerX, 141, 0x4A5A4A, false);
    }
}
