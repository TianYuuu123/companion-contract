package com.playermaid.client.gui;

import com.playermaid.network.BoardGameInviteResponsePayload;
import com.playermaid.network.OpenBoardGameInvitePayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * 30-second countdown invitation modal for two-player Gomoku / Chinese Chess / Western Chess.
 */
public class BoardGameInviteScreen extends Screen {

    private static final int PANEL_WIDTH = 248;
    private static final int PANEL_HEIGHT = 122;

    private final OpenBoardGameInvitePayload payload;
    private final long timeoutMs;
    private final long openedAtMs;
    private boolean responded = false;

    public BoardGameInviteScreen(OpenBoardGameInvitePayload payload) {
        super(Component.translatable("gui.companion_contract.board_game.invite.title"));
        this.payload = payload;
        this.timeoutMs = Math.max(1, payload.timeoutSeconds()) * 1000L;
        this.openedAtMs = System.currentTimeMillis();
    }

    @Override
    protected void init() {
        super.init();
        int left = (this.width - PANEL_WIDTH) / 2;
        int top = (this.height - PANEL_HEIGHT) / 2;
        int btnY = top + PANEL_HEIGHT - 30;

        this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.companion_contract.contract_request.accept"),
                        btn -> sendResponseAndClose(true))
                .bounds(left + 22, btnY, 92, 20)
                .build());

        this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.companion_contract.contract_request.reject"),
                        btn -> sendResponseAndClose(false))
                .bounds(left + PANEL_WIDTH - 22 - 92, btnY, 92, 20)
                .build());
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.responded && getRemainingMs() <= 0L) {
            sendResponseAndClose(false);
        }
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(guiGraphics, mouseX, mouseY, partialTick);

        int left = (this.width - PANEL_WIDTH) / 2;
        int top = (this.height - PANEL_HEIGHT) / 2;

        guiGraphics.fill(left - 2, top - 2, left + PANEL_WIDTH + 2, top + PANEL_HEIGHT + 2, 0xFF2B2B2B);
        guiGraphics.fill(left - 1, top - 1, left + PANEL_WIDTH + 1, top + PANEL_HEIGHT + 1, 0xFFD6D6D6);
        guiGraphics.fill(left, top, left + PANEL_WIDTH, top + PANEL_HEIGHT, 0xFFC6C6C6);

        guiGraphics.fill(left, top, left + PANEL_WIDTH, top + 24, 0xFF3E3546);
        guiGraphics.fill(left, top + 24, left + PANEL_WIDTH, top + 25, 0xFF8B5E83);

        int barX = left + 20;
        int barY = top + 74;
        int barW = PANEL_WIDTH - 40;
        guiGraphics.fill(barX - 1, barY - 1, barX + barW + 1, barY + 7, 0xFF373737);
        guiGraphics.fill(barX, barY, barX + barW, barY + 6, 0xFF555555);

        float progress = Math.clamp((float) getRemainingMs() / (float) this.timeoutMs, 0.0F, 1.0F);
        int fillW = Math.round(barW * progress);
        if (fillW > 0) {
            guiGraphics.fill(barX, barY, barX + fillW, barY + 6, progress > 0.33F ? 0xFF5C9CE6 : 0xFFE04848);
        }
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);

        int left = (this.width - PANEL_WIDTH) / 2;
        int top = (this.height - PANEL_HEIGHT) / 2;
        int centerX = left + PANEL_WIDTH / 2;

        guiGraphics.drawCenteredString(this.font, this.title, centerX, top + 8, 0xFFFFFF);

        Component gameName = Component.translatable(this.payload.gameType().getTranslationKey());
        Component body = Component.translatable("gui.companion_contract.board_game.invite.message", this.payload.hostName(), gameName);
        List<FormattedCharSequence> lines = this.font.split(body, PANEL_WIDTH - 24);
        for (int i = 0; i < Math.min(lines.size(), 2); i++) {
            guiGraphics.drawCenteredString(this.font, lines.get(i), centerX, top + 34 + i * 11, 0x2B2B2B);
        }

        int sec = (int) Math.ceil(getRemainingMs() / 1000.0D);
        Component countdown = Component.translatable("gui.companion_contract.contract_request.countdown", Math.max(0, sec));
        guiGraphics.drawCenteredString(this.font, countdown, centerX, top + 61, 0x555555);
    }

    private long getRemainingMs() {
        return Math.max(0L, this.timeoutMs - (System.currentTimeMillis() - this.openedAtMs));
    }

    private void sendResponseAndClose(boolean accepted) {
        if (!this.responded) {
            this.responded = true;
            PacketDistributor.sendToServer(new BoardGameInviteResponsePayload(
                    this.payload.dimension(),
                    this.payload.centerPos(),
                    accepted
            ));
        }
        super.onClose();
    }

    @Override
    public void onClose() {
        sendResponseAndClose(false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
