package com.playermaid.client.gui;

import com.playermaid.network.ContractResponsePayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.UUID;

/**
 * Confirmation modal shown to a player when another player offers a cake maid contract.
 */
public class ContractRequestScreen extends Screen {

    private static final int PANEL_WIDTH = 240;
    private static final int PANEL_HEIGHT = 122;

    private final UUID masterUuid;
    private final String masterName;
    private final long timeoutMs;
    private final long openedAtMs;

    private boolean responded = false;

    public ContractRequestScreen(UUID masterUuid, String masterName, int timeoutSeconds) {
        super(Component.translatable("gui.companion_contract.contract_request.title"));
        this.masterUuid = masterUuid;
        this.masterName = masterName;
        this.timeoutMs = Math.max(1, timeoutSeconds) * 1000L;
        this.openedAtMs = System.currentTimeMillis();
    }

    @Override
    protected void init() {
        super.init();
        int left = (this.width - PANEL_WIDTH) / 2;
        int top = (this.height - PANEL_HEIGHT) / 2;

        int buttonWidth = 92;
        int buttonHeight = 20;
        int buttonY = top + PANEL_HEIGHT - 30;

        this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.companion_contract.contract_request.accept"),
                        btn -> sendResponseAndClose(true))
                .bounds(left + 20, buttonY, buttonWidth, buttonHeight)
                .build());

        this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.companion_contract.contract_request.reject"),
                        btn -> sendResponseAndClose(false))
                .bounds(left + PANEL_WIDTH - 20 - buttonWidth, buttonY, buttonWidth, buttonHeight)
                .build());
    }

    @Override
    public void tick() {
        super.tick();
        if (!responded && getRemainingMs() <= 0L) {
            sendResponseAndClose(false);
        }
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(guiGraphics, mouseX, mouseY, partialTick);

        int left = (this.width - PANEL_WIDTH) / 2;
        int top = (this.height - PANEL_HEIGHT) / 2;

        // Outer border and warm parchment/TLM-inspired dark-framed dialog card
        guiGraphics.fill(left - 2, top - 2, left + PANEL_WIDTH + 2, top + PANEL_HEIGHT + 2, 0xFF2B2B2B);
        guiGraphics.fill(left - 1, top - 1, left + PANEL_WIDTH + 1, top + PANEL_HEIGHT + 1, 0xFFD6D6D6);
        guiGraphics.fill(left, top, left + PANEL_WIDTH, top + PANEL_HEIGHT, 0xFFC6C6C6);

        // Header bar
        guiGraphics.fill(left, top, left + PANEL_WIDTH, top + 24, 0xFF3E3546);
        guiGraphics.fill(left, top + 24, left + PANEL_WIDTH, top + 25, 0xFF8B5E83);

        // Countdown progress bar background
        int barX = left + 20;
        int barY = top + 74;
        int barWidth = PANEL_WIDTH - 40;
        int barHeight = 6;
        guiGraphics.fill(barX - 1, barY - 1, barX + barWidth + 1, barY + barHeight + 1, 0xFF373737);
        guiGraphics.fill(barX, barY, barX + barWidth, barY + barHeight, 0xFF555555);

        float progress = Math.clamp((float) getRemainingMs() / (float) timeoutMs, 0.0F, 1.0F);
        int fillWidth = Math.round(barWidth * progress);
        int fillColor = progress > 0.33F ? 0xFFE86A92 : 0xFFE04848;
        if (fillWidth > 0) {
            guiGraphics.fill(barX, barY, barX + fillWidth, barY + barHeight, fillColor);
        }
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);

        int left = (this.width - PANEL_WIDTH) / 2;
        int top = (this.height - PANEL_HEIGHT) / 2;
        int centerX = left + PANEL_WIDTH / 2;

        // Title in header
        guiGraphics.drawCenteredString(this.font, this.title, centerX, top + 8, 0xFFFFFF);

        // Request body text (wrapped cleanly)
        Component body = Component.translatable("gui.companion_contract.contract_request.message", this.masterName);
        List<FormattedCharSequence> lines = this.font.split(body, PANEL_WIDTH - 28);
        int textY = top + 34;
        for (int i = 0; i < Math.min(lines.size(), 2); i++) {
            guiGraphics.drawCenteredString(this.font, lines.get(i), centerX, textY + i * 11, 0x2B2B2B);
        }

        // Remaining seconds label
        int remainingSec = (int) Math.ceil(getRemainingMs() / 1000.0D);
        Component countdown = Component.translatable("gui.companion_contract.contract_request.countdown", Math.max(0, remainingSec));
        guiGraphics.drawCenteredString(this.font, countdown, centerX, top + 61, 0x555555);
    }

    private long getRemainingMs() {
        long elapsed = System.currentTimeMillis() - this.openedAtMs;
        return Math.max(0L, this.timeoutMs - elapsed);
    }

    private void sendResponseAndClose(boolean accepted) {
        if (!this.responded) {
            this.responded = true;
            PacketDistributor.sendToServer(new ContractResponsePayload(this.masterUuid, accepted));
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
