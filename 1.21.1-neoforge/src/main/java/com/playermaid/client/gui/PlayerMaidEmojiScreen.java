package com.playermaid.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.playermaid.client.MaidEmojiRegistry;
import com.playermaid.client.PlayerMaidClient;
import com.playermaid.network.SendMaidEmojiPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Compact 5x4 grid picker allowing muted player maids to send Touhou Little Maid built-in emojis
 * as overhead bubbles (supports pagination automatically if resource packs add more than 20 emojis).
 */
public class PlayerMaidEmojiScreen extends Screen {

    private static final int COLS = 5;
    private static final int ROWS = 4;
    private static final int PAGE_SIZE = COLS * ROWS;
    private static final int CELL_SIZE = 32;
    private static final int CELL_GAP = 4;
    private static final int ICON_SIZE = 24;
    private static final int ICON_HOVER_SIZE = 28;
    private static final int PADDING_X = 12;
    private static final int HEADER_H = 26;
    private static final int FOOTER_H = 18;

    private final List<ResourceLocation> emojis;
    private int currentPage = 0;

    private Button prevBtn;
    private Button nextBtn;

    public PlayerMaidEmojiScreen() {
        super(Component.translatable("gui.companion_contract.emoji.title"));
        this.emojis = MaidEmojiRegistry.getEmojis();
    }

    private int getTotalPages() {
        return Math.max(1, (this.emojis.size() + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    private int getGridWidth() {
        return COLS * CELL_SIZE + (COLS - 1) * CELL_GAP;
    }

    private int getGridHeight() {
        return ROWS * CELL_SIZE + (ROWS - 1) * CELL_GAP;
    }

    private int getPanelWidth() {
        return getGridWidth() + PADDING_X * 2;
    }

    private int getPanelHeight() {
        return HEADER_H + getGridHeight() + FOOTER_H + (getTotalPages() > 1 ? 14 : 0);
    }

    @Override
    protected void init() {
        super.init();
        if (getTotalPages() > 1) {
            int panelW = getPanelWidth();
            int panelH = getPanelHeight();
            int left = (this.width - panelW) / 2;
            int top = (this.height - panelH) / 2;
            int btnY = top + panelH - 22;

            this.prevBtn = this.addRenderableWidget(Button.builder(Component.literal("<"), btn -> {
                if (this.currentPage > 0) {
                    this.currentPage--;
                    updatePageButtons();
                }
            }).bounds(left + PADDING_X, btnY, 22, 16).build());

            this.nextBtn = this.addRenderableWidget(Button.builder(Component.literal(">"), btn -> {
                if (this.currentPage < getTotalPages() - 1) {
                    this.currentPage++;
                    updatePageButtons();
                }
            }).bounds(left + panelW - PADDING_X - 22, btnY, 22, 16).build());

            updatePageButtons();
        }
    }

    private void updatePageButtons() {
        if (this.prevBtn != null) {
            this.prevBtn.active = this.currentPage > 0;
        }
        if (this.nextBtn != null) {
            this.nextBtn.active = this.currentPage < getTotalPages() - 1;
        }
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        guiGraphics.fill(0, 0, this.width, this.height, 0x28000000);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        int panelW = getPanelWidth();
        int panelH = getPanelHeight();
        int left = (this.width - panelW) / 2;
        int top = (this.height - panelH) / 2;

        // Soft rounded-corner deep plum / parchment framed panel
        drawRoundedPanel(guiGraphics, left, top, panelW, panelH);

        // Header title & subtle divider
        guiGraphics.drawString(
                this.font,
                this.title,
                left + (panelW - this.font.width(this.title)) / 2,
                top + 9,
                0xFFF6E8D8,
                true
        );
        guiGraphics.fill(left + PADDING_X, top + 21, left + panelW - PADDING_X, top + 22, 0xAA9A6D92);

        // 5x4 Emoji grid
        int gridLeft = left + PADDING_X;
        int gridTop = top + HEADER_H;
        int start = this.currentPage * PAGE_SIZE;
        int end = Math.min(this.emojis.size(), start + PAGE_SIZE);

        for (int idx = start; idx < end; idx++) {
            int local = idx - start;
            int col = local % COLS;
            int row = local / COLS;
            int cx = gridLeft + col * (CELL_SIZE + CELL_GAP);
            int cy = gridTop + row * (CELL_SIZE + CELL_GAP);

            boolean hovered = mouseX >= cx && mouseX < cx + CELL_SIZE
                    && mouseY >= cy && mouseY < cy + CELL_SIZE;

            int cellBorder = hovered ? 0xFFFFD57A : 0x889C7998;
            int cellFill = hovered ? 0xCC4B3354 : 0xAA2F2138;
            guiGraphics.fill(cx, cy, cx + CELL_SIZE, cy + CELL_SIZE, cellBorder);
            guiGraphics.fill(cx + 1, cy + 1, cx + CELL_SIZE - 1, cy + CELL_SIZE - 1, cellFill);

            ResourceLocation tex = this.emojis.get(idx);
            int drawSize = hovered ? ICON_HOVER_SIZE : ICON_SIZE;
            int iconX = cx + (CELL_SIZE - drawSize) / 2;
            int iconY = cy + (CELL_SIZE - drawSize) / 2;
            guiGraphics.blit(tex, iconX, iconY, 0, 0, drawSize, drawSize, drawSize, drawSize);
        }

        // Footer hint or page number
        if (getTotalPages() > 1) {
            String pageStr = (this.currentPage + 1) + " / " + getTotalPages();
            guiGraphics.drawString(
                    this.font,
                    pageStr,
                    left + (panelW - this.font.width(pageStr)) / 2,
                    top + panelH - 18,
                    0xFFDCC8D8,
                    false
            );
        } else {
            Component hint = Component.translatable("gui.companion_contract.emoji.hint");
            guiGraphics.drawString(
                    this.font,
                    hint,
                    left + (panelW - this.font.width(hint)) / 2,
                    top + panelH - 13,
                    0xFFCBB6C8,
                    false
            );
        }

        super.render(guiGraphics, mouseX, mouseY, partialTick);
    }

    private static void drawRoundedPanel(GuiGraphics g, int x, int y, int w, int h) {
        int border = 0xDD9A6D92;
        int innerBg = 0xE2221828;
        int innerTrim = 0x66F3D7B6;

        // Outer rounded silhouette (clip 1px corners)
        g.fill(x + 1, y, x + w - 1, y + h, border);
        g.fill(x, y + 1, x + w, y + h - 1, border);
        // Inner body
        g.fill(x + 2, y + 1, x + w - 2, y + h - 1, innerBg);
        g.fill(x + 1, y + 2, x + w - 1, y + h - 2, innerBg);
        // Subtle warm inner highlight
        g.fill(x + 3, y + 2, x + w - 3, y + 3, innerTrim);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0) {
            int panelW = getPanelWidth();
            int panelH = getPanelHeight();
            int left = (this.width - panelW) / 2;
            int top = (this.height - panelH) / 2;
            int gridLeft = left + PADDING_X;
            int gridTop = top + HEADER_H;

            int start = this.currentPage * PAGE_SIZE;
            int end = Math.min(this.emojis.size(), start + PAGE_SIZE);
            for (int idx = start; idx < end; idx++) {
                int local = idx - start;
                int col = local % COLS;
                int row = local / COLS;
                int cx = gridLeft + col * (CELL_SIZE + CELL_GAP);
                int cy = gridTop + row * (CELL_SIZE + CELL_GAP);
                if (mouseX >= cx && mouseX < cx + CELL_SIZE && mouseY >= cy && mouseY < cy + CELL_SIZE) {
                    ResourceLocation chosen = this.emojis.get(idx);
                    Minecraft.getInstance().getSoundManager().play(
                            SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.15F)
                    );
                    PacketDistributor.sendToServer(new SendMaidEmojiPayload(chosen));
                    this.onClose();
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE
                || PlayerMaidClient.OPEN_EMOJI_KEY.isActiveAndMatches(InputConstants.getKey(keyCode, scanCode))) {
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
