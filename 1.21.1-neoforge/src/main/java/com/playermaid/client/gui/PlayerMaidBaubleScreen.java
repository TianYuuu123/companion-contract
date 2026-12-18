package com.playermaid.client.gui;

import com.playermaid.favorability.FavorabilityManager;
import com.playermaid.item.ModItems;
import com.playermaid.menu.PlayerMaidBaubleMenu;
import com.playermaid.network.RequestOpenDiaryPayload;
import com.playermaid.network.SwitchMaidTabPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * Touhou Little Maid native-style Baubles screen (Tab 1: 30-slot 5x6 maid bauble inventory,
 * with progressive row unlocking by favorability level and lock overlays).
 */
public class PlayerMaidBaubleScreen extends AbstractPlayerMaidScreen<PlayerMaidBaubleMenu> {

    private static final ResourceLocation BAUBLE_TEX =
            ResourceLocation.fromNamespaceAndPath("touhou_little_maid", "textures/gui/maid_gui_bauble.png");
    private static final ItemStack DIARY_ICON_STACK = new ItemStack(ModItems.TEATIME_DIARY.get());

    private Button diaryButton;

    public PlayerMaidBaubleScreen(PlayerMaidBaubleMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
    }

    @Override
    protected void init() {
        super.init();
        int btnX = this.leftPos + 230;
        int btnY = this.topPos + 52;
        this.diaryButton = this.addRenderableWidget(Button.builder(Component.empty(), btn -> {
            Player maid = this.menu.getMaidPlayer();
            if (maid == null && this.menu.isSelfOpened()) {
                maid = Minecraft.getInstance().player;
            }
            if (maid != null) {
                PacketDistributor.sendToServer(new RequestOpenDiaryPayload(maid.getUUID(), !this.menu.isSelfOpened()));
            }
        }).bounds(btnX, btnY, 22, 20).build());
    }

    private boolean isDiaryEquippedInUnlockedSlots() {
        int unlockedCount = this.menu.getUnlockedSlotCount();
        for (int i = PlayerMaidBaubleMenu.BAUBLE_START; i < unlockedCount && i < this.menu.slots.size(); i++) {
            ItemStack stack = this.menu.slots.get(i).getItem();
            if (!stack.isEmpty() && stack.is(ModItems.TEATIME_DIARY.get())) {
                return true;
            }
        }
        return false;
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
        // Decorative TLM-inspired crimson/gold framed panel wrapping the 6x5 bauble grid
        int frameLeft = left + 109;
        int frameTop = top + 51;
        int frameRight = left + 226;
        int frameBottom = top + 150;
        guiGraphics.fill(frameLeft - 1, frameTop - 1, frameRight + 1, frameBottom + 1, 0xFF3E2228);
        guiGraphics.fill(frameLeft, frameTop, frameRight, frameBottom, 0xFF7B333C);
        guiGraphics.fill(frameLeft + 2, frameTop + 2, frameRight - 2, frameBottom - 2, 0xFF8C424B);

        int unlockedCount = this.menu.getUnlockedSlotCount();

        // Draw 18x18 native TLM slot backgrounds for all 30 bauble slots (+ dark mask on locked slots)
        for (int i = PlayerMaidBaubleMenu.BAUBLE_START; i < PlayerMaidBaubleMenu.BAUBLE_END && i < this.menu.slots.size(); i++) {
            Slot slot = this.menu.slots.get(i);
            int sx = left + slot.x - 1;
            int sy = top + slot.y - 1;
            guiGraphics.blit(BACKPACK, sx, sy, 8, 0, 18, 18);
            if (i >= unlockedCount) {
                guiGraphics.fill(sx, sy, sx + 18, sy + 18, 0xAA22181C);
            }
        }

        // Draw centered TLM lock icon on each locked row
        for (int row = 0; row < PlayerMaidBaubleMenu.GRID_ROWS; row++) {
            if (row * PlayerMaidBaubleMenu.GRID_COLS >= unlockedCount) {
                int lockX = left + PlayerMaidBaubleMenu.GRID_X + (PlayerMaidBaubleMenu.GRID_COLS * 18 - 11) / 2;
                int lockY = top + PlayerMaidBaubleMenu.GRID_Y + row * 18 + 3;
                guiGraphics.blit(BAUBLE_TEX, lockX, lockY, 165, 0, 11, 11);
            }
        }
    }

    @Override
    protected void renderRightPanelLabels(GuiGraphics guiGraphics, String maidName) {
        int unlockedCount = this.menu.getUnlockedSlotCount();
        int favLevel = this.menu.getMaidFavorabilityLevel();
        Component header = Component.translatable(
                "gui.companion_contract.maid_baubles_header",
                unlockedCount,
                PlayerMaidBaubleMenu.BAUBLE_END,
                favLevel
        );
        String clippedHeader = clipText(header.getString(), 164);
        int headerX = 168 - this.font.width(clippedHeader) / 2;
        guiGraphics.drawString(this.font, clippedHeader, headerX, 36, 0x404040, false);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        if (this.diaryButton != null && this.diaryButton.visible) {
            guiGraphics.renderItem(DIARY_ICON_STACK, this.diaryButton.getX() + 3, this.diaryButton.getY() + 2);
        }
    }

    @Override
    protected void renderTooltip(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        if (this.menu.getCarried().isEmpty() && this.diaryButton != null && this.diaryButton.isHovered()) {
            boolean equipped = isDiaryEquippedInUnlockedSlots();
            guiGraphics.renderComponentTooltip(
                    this.font,
                    List.of(
                            Component.translatable("gui.companion_contract.bauble_diary_btn_title")
                                    .withStyle(ChatFormatting.GOLD),
                            Component.translatable(equipped
                                    ? "gui.companion_contract.diary.status_recording"
                                    : "gui.companion_contract.diary.status_paused")
                                    .withStyle(equipped ? ChatFormatting.GREEN : ChatFormatting.GRAY)
                    ),
                    mouseX,
                    mouseY
            );
            return;
        }
        if (this.menu.getCarried().isEmpty()
                && this.hoveredSlot != null
                && this.hoveredSlot.index >= PlayerMaidBaubleMenu.BAUBLE_START
                && this.hoveredSlot.index < PlayerMaidBaubleMenu.BAUBLE_END) {
            int slotIndex = this.hoveredSlot.index;
            int unlockedCount = this.menu.getUnlockedSlotCount();
            if (slotIndex >= unlockedCount && !this.hoveredSlot.hasItem()) {
                int reqLevel = FavorabilityManager.getRequiredLevelForSlot(slotIndex);
                int curLevel = this.menu.getMaidFavorabilityLevel();
                guiGraphics.renderTooltip(
                        this.font,
                        Component.translatable("gui.companion_contract.bauble_slot_locked", reqLevel, curLevel)
                                .withStyle(ChatFormatting.YELLOW),
                        mouseX,
                        mouseY
                );
                return;
            }
        }
        super.renderTooltip(guiGraphics, mouseX, mouseY);
    }
}
