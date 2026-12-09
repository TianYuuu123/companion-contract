package com.playermaid.client.gui;

import com.playermaid.game.BoardGameStatus;
import com.playermaid.network.BoardGameActionPayload;
import com.playermaid.network.BoardGameMovePayload;
import com.playermaid.network.SyncBoardGamePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;

/**
 * Shared base screen for two-player Gomoku, Chinese Chess, and Western Chess.
 */
public abstract class AbstractBoardGameScreen extends Screen {

    protected static final int PANEL_WIDTH = 344;
    protected static final int PANEL_HEIGHT = 236;
    protected static final int BOARD_AREA_WIDTH = 220;
    protected static final int SIDEBAR_X_OFFSET = 230;
    protected static final int SIDEBAR_WIDTH = 104;

    protected SyncBoardGamePayload state;
    private Button resignBtn;
    private Button restartBtn;

    protected AbstractBoardGameScreen(SyncBoardGamePayload state) {
        super(Component.translatable(state.gameType().getTranslationKey()));
        this.state = state;
    }

    public boolean matchesBoard(SyncBoardGamePayload payload) {
        return this.state.dimension().equals(payload.dimension())
                && this.state.centerPos().equals(payload.centerPos())
                && this.state.gameType() == payload.gameType();
    }

    public void updateState(SyncBoardGamePayload payload) {
        this.state = payload;
        onStateUpdated(payload);
        if (this.resignBtn != null) {
            this.resignBtn.active = (payload.status() == BoardGameStatus.PLAYING);
        }
    }

    protected abstract void onStateUpdated(SyncBoardGamePayload payload);

    protected abstract Component getFirstSideLabel();

    protected abstract Component getSecondSideLabel();

    protected abstract void renderBoard(GuiGraphics guiGraphics, int left, int top, int mouseX, int mouseY);

    @Override
    protected void init() {
        super.init();
        int left = (this.width - PANEL_WIDTH) / 2;
        int top = (this.height - PANEL_HEIGHT) / 2;
        int sideX = left + SIDEBAR_X_OFFSET;

        this.resignBtn = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.companion_contract.board_game.resign"),
                        btn -> PacketDistributor.sendToServer(new BoardGameActionPayload(
                                this.state.dimension(), this.state.centerPos(), BoardGameActionPayload.ACTION_RESIGN)))
                .bounds(sideX + 4, top + PANEL_HEIGHT - 50, SIDEBAR_WIDTH - 8, 18)
                .build());
        this.resignBtn.active = (this.state.status() == BoardGameStatus.PLAYING);

        this.restartBtn = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.companion_contract.board_game.restart"),
                        btn -> PacketDistributor.sendToServer(new BoardGameActionPayload(
                                this.state.dimension(), this.state.centerPos(), BoardGameActionPayload.ACTION_RESTART)))
                .bounds(sideX + 4, top + PANEL_HEIGHT - 28, SIDEBAR_WIDTH - 8, 18)
                .build());
    }

    protected boolean isLocalPlayersTurn() {
        if (this.state.status() != BoardGameStatus.PLAYING) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return false;
        }
        UUID localUuid = mc.player.getUUID();
        return this.state.firstPlayerTurn()
                ? this.state.firstPlayerUuid().equals(localUuid)
                : this.state.secondPlayerUuid().equals(localUuid);
    }

    protected void sendMove(int from, int to) {
        PacketDistributor.sendToServer(new BoardGameMovePayload(
                this.state.dimension(),
                this.state.centerPos(),
                from,
                to
        ));
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(guiGraphics, mouseX, mouseY, partialTick);

        int left = (this.width - PANEL_WIDTH) / 2;
        int top = (this.height - PANEL_HEIGHT) / 2;

        guiGraphics.fill(left - 2, top - 2, left + PANEL_WIDTH + 2, top + PANEL_HEIGHT + 2, 0xFF2B2B2B);
        guiGraphics.fill(left - 1, top - 1, left + PANEL_WIDTH + 1, top + PANEL_HEIGHT + 1, 0xFFDFDFDF);
        guiGraphics.fill(left, top, left + PANEL_WIDTH, top + PANEL_HEIGHT, 0xFFC6C6C6);

        // Header bar
        guiGraphics.fill(left, top, left + PANEL_WIDTH, top + 20, 0xFF3E3546);
        guiGraphics.fill(left, top + 20, left + PANEL_WIDTH, top + 21, 0xFF8B5E83);

        // Board area backing
        guiGraphics.fill(left + 6, top + 25, left + BOARD_AREA_WIDTH + 4, top + PANEL_HEIGHT - 6, 0xFF4A3D34);

        // Right info sidebar
        int sideX = left + SIDEBAR_X_OFFSET;
        guiGraphics.fill(sideX - 1, top + 25, sideX + SIDEBAR_WIDTH + 1, top + PANEL_HEIGHT - 6, 0xFF555555);
        guiGraphics.fill(sideX, top + 26, sideX + SIDEBAR_WIDTH, top + PANEL_HEIGHT - 7, 0xFFD4D4D4);

        // Active player cards
        drawPlayerCard(guiGraphics, sideX + 4, top + 34, SIDEBAR_WIDTH - 8,
                this.state.status() == BoardGameStatus.PLAYING && this.state.firstPlayerTurn());
        drawPlayerCard(guiGraphics, sideX + 4, top + 72, SIDEBAR_WIDTH - 8,
                this.state.status() == BoardGameStatus.PLAYING && !this.state.firstPlayerTurn());
    }

    private static void drawPlayerCard(GuiGraphics guiGraphics, int x, int y, int width, boolean active) {
        int border = active ? 0xFFE86A92 : 0xFF777777;
        int bg = active ? 0xFFF3E4EA : 0xFFC4C4C4;
        guiGraphics.fill(x - 1, y - 1, x + width + 1, y + 31, border);
        guiGraphics.fill(x, y, x + width, y + 30, bg);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);

        int left = (this.width - PANEL_WIDTH) / 2;
        int top = (this.height - PANEL_HEIGHT) / 2;

        // Title
        guiGraphics.drawCenteredString(this.font, this.title, left + PANEL_WIDTH / 2, top + 6, 0xFFFFFF);

        // Render game-specific board & pieces
        renderBoard(guiGraphics, left, top, mouseX, mouseY);

        // Sidebar player names & status
        int sideX = left + SIDEBAR_X_OFFSET + 8;
        int maxTextW = SIDEBAR_WIDTH - 16;

        guiGraphics.drawString(this.font, getFirstSideLabel(), sideX, top + 38, 0x4A2B36, false);
        guiGraphics.drawString(this.font, clip(this.state.firstPlayerName(), maxTextW), sideX, top + 50, 0x222222, false);

        guiGraphics.drawString(this.font, getSecondSideLabel(), sideX, top + 76, 0x4A2B36, false);
        guiGraphics.drawString(this.font, clip(this.state.secondPlayerName(), maxTextW), sideX, top + 88, 0x222222, false);

        // Status text
        Component statusText;
        int statusColor;
        switch (this.state.status()) {
            case FIRST_WIN -> {
                statusText = Component.translatable("gui.companion_contract.board_game.win", this.state.firstPlayerName());
                statusColor = 0xFF1B7A2F;
            }
            case SECOND_WIN -> {
                statusText = Component.translatable("gui.companion_contract.board_game.win", this.state.secondPlayerName());
                statusColor = 0xFF1B7A2F;
            }
            case DRAW -> {
                statusText = Component.translatable("gui.companion_contract.board_game.draw");
                statusColor = 0xFF8A6D1B;
            }
            default -> {
                String turnName = this.state.firstPlayerTurn() ? this.state.firstPlayerName() : this.state.secondPlayerName();
                statusText = isLocalPlayersTurn()
                        ? Component.translatable("gui.companion_contract.board_game.your_turn")
                        : Component.translatable("gui.companion_contract.board_game.turn", turnName);
                statusColor = isLocalPlayersTurn() ? 0xFFC2185B : 0xFF333333;
            }
        }

        int statusY = top + 116;
        guiGraphics.drawWordWrap(this.font, statusText, sideX, statusY, maxTextW, statusColor);

        if (this.state.status() == BoardGameStatus.PLAYING && this.state.inCheck()) {
            guiGraphics.drawString(
                    this.font,
                    Component.translatable("gui.companion_contract.board_game.check"),
                    sideX,
                    top + 148,
                    0xFFC62828,
                    false
            );
        }
    }

    protected String clip(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        return this.font.plainSubstrByWidth(text, Math.max(0, maxWidth - this.font.width(ellipsis))) + ellipsis;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
