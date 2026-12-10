package com.playermaid.client.gui;

import com.playermaid.client.MaidEmojiRegistry;
import com.playermaid.client.PlayerMaidClient;
import com.playermaid.network.ModNetwork;
import com.playermaid.network.SendMaidEmojiPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;

import java.util.List;

/**
 * Compact 5x4 grid emoji picker screen allowing muted player maids to send
 * Touhou Little Maid's built-in chat bubble emojis overhead.
 */
public class PlayerMaidEmojiScreen extends Screen {

    private static final int COLS = 5;
    private static final int ROWS = 4;
    private static final int PER_PAGE = COLS * ROWS;

    private static final int CELL_SIZE = 30;
    private static final int CELL_GAP = 4;
    private static final int ICON_SIZE = 24;
    private static final int PANEL_PADDING = 10;
    private static final int HEADER_HEIGHT = 22;

    private final List<ResourceLocation> emojis;
    private int currentPage = 0;

    private int panelLeft;
    private int panelTop;
    private int panelWidth;
    private int panelHeight;
    private int gridLeft;
    private int gridTop;

    private Button prevPageBtn;
    private Button nextPageBtn;

    public PlayerMaidEmojiScreen() {
        super(Component.translatable("gui.companion_contract.emoji.title"));
        this.emojis = MaidEmojiRegistry.getEmojis();
    }

    private int getMaxPage() {
        return Math.max(0, (this.emojis.size() - 1) / PER_PAGE);
    }

    @Override
    protected void init() {
        super.init();
        int gridW = COLS * CELL_SIZE + (COLS - 1) * CELL_GAP;
        int gridH = ROWS * CELL_SIZE + (ROWS - 1) * CELL_GAP;
        boolean paged = getMaxPage() > 0;
        int footerH = paged ? 24 : 4;

        this.panelWidth = gridW + PANEL_PADDING * 2;
        this.panelHeight = HEADER_HEIGHT + gridH + PANEL_PADDING + footerH;
        this.panelLeft = (this.width - this.panelWidth) / 2;
        this.panelTop = (this.height - this.panelHeight) / 2;
        this.gridLeft = this.panelLeft + PANEL_PADDING;
        this.gridTop = this.panelTop + HEADER_HEIGHT;

        if (paged) {
            int btnY = this.gridTop + gridH + 6;
            this.prevPageBtn = this.addRenderableWidget(Button.builder(Component.literal("<"), btn -> {
                if (this.currentPage > 0) {
                    this.currentPage--;
                    updatePageButtons();
                }
            }).bounds(this.gridLeft, btnY, 24, 16).build());

            this.nextPageBtn = this.addRenderableWidget(Button.builder(Component.literal(">"), btn -> {
                if (this.currentPage < getMaxPage()) {
                    this.currentPage++;
                    updatePageButtons();
                }
            }).bounds(this.gridLeft + gridW - 24, btnY, 24, 16).build());
            updatePageButtons();
        } else {
            this.prevPageBtn = null;
            this.nextPageBtn = null;
        }
    }

    private void updatePageButtons() {
        if (this.prevPageBtn != null) {
            this.prevPageBtn.active = this.currentPage > 0;
        }
        if (this.nextPageBtn != null) {
            this.nextPageBtn.active = this.currentPage < getMaxPage();
        }
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(guiGraphics);

        // Warm parchment-styled panel with soft crimson-brown border
        guiGraphics.fill(this.panelLeft, this.panelTop,
                this.panelLeft + this.panelWidth, this.panelTop + this.panelHeight, 0xEE7D4E57);
        guiGraphics.fill(this.panelLeft + 1, this.panelTop + 1,
                this.panelLeft + this.panelWidth - 1, this.panelTop + this.panelHeight - 1, 0xF5F6EBDC);
        guiGraphics.fill(this.panelLeft + PANEL_PADDING, this.panelTop + HEADER_HEIGHT - 3,
                this.panelLeft + this.panelWidth - PANEL_PADDING, this.panelTop + HEADER_HEIGHT - 2, 0xFFD2B896);

        // Title
        Component titleComp = this.getTitle();
        guiGraphics.drawString(
                this.font,
                titleComp,
                this.panelLeft + (this.panelWidth - this.font.width(titleComp)) / 2,
                this.panelTop + 7,
                0x3B2A1E,
                false
        );

        // 5x4 emoji cells
        int startIndex = this.currentPage * PER_PAGE;
        int endIndex = Math.min(this.emojis.size(), startIndex + PER_PAGE);
        for (int i = startIndex; i < endIndex; i++) {
            int local = i - startIndex;
            int col = local % COLS;
            int row = local / COLS;
            int cellX = this.gridLeft + col * (CELL_SIZE + CELL_GAP);
            int cellY = this.gridTop + row * (CELL_SIZE + CELL_GAP);

            boolean hovered = mouseX >= cellX && mouseX < cellX + CELL_SIZE
                    && mouseY >= cellY && mouseY < cellY + CELL_SIZE;

            int borderCol = hovered ? 0xFFC0394E : 0xFFC9B08E;
            int fillCol = hovered ? 0xFFFFF8EE : 0xFFEFE1CB;
            guiGraphics.fill(cellX, cellY, cellX + CELL_SIZE, cellY + CELL_SIZE, borderCol);
            guiGraphics.fill(cellX + 1, cellY + 1, cellX + CELL_SIZE - 1, cellY + CELL_SIZE - 1, fillCol);

            ResourceLocation tex = this.emojis.get(i);
            int iconX = cellX + (CELL_SIZE - ICON_SIZE) / 2;
            int iconY = cellY + (CELL_SIZE - ICON_SIZE) / 2;
            guiGraphics.blit(tex, iconX, iconY, 0.0F, 0.0F, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
        }

        if (getMaxPage() > 0) {
            int gridH = ROWS * CELL_SIZE + (ROWS - 1) * CELL_GAP;
            String pageStr = (this.currentPage + 1) + " / " + (getMaxPage() + 1);
            guiGraphics.drawString(
                    this.font,
                    pageStr,
                    this.panelLeft + (this.panelWidth - this.font.width(pageStr)) / 2,
                    this.gridTop + gridH + 10,
                    0x5E4534,
                    false
            );
        }

        super.render(guiGraphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int startIndex = this.currentPage * PER_PAGE;
            int endIndex = Math.min(this.emojis.size(), startIndex + PER_PAGE);
            for (int i = startIndex; i < endIndex; i++) {
                int local = i - startIndex;
                int col = local % COLS;
                int row = local / COLS;
                int cellX = this.gridLeft + col * (CELL_SIZE + CELL_GAP);
                int cellY = this.gridTop + row * (CELL_SIZE + CELL_GAP);
                if (mouseX >= cellX && mouseX < cellX + CELL_SIZE
                        && mouseY >= cellY && mouseY < cellY + CELL_SIZE) {
                    Minecraft.getInstance().getSoundManager().play(
                            SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F)
                    );
                    ModNetwork.sendToServer(new SendMaidEmojiPacket(this.emojis.get(i)));
                    this.onClose();
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (PlayerMaidClient.OPEN_EMOJI_KEY.matches(keyCode, scanCode)) {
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
