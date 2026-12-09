package com.playermaid.client.gui;

import com.playermaid.client.hud.PlayerMaidHudConfig;
import com.playermaid.client.hud.PlayerMaidHudOverlay;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * Full-screen transparent drag-and-drop position & scale editor for the player maid status HUD.
 * Reuses {@link PlayerMaidHudOverlay#renderHudAt} so the preview matches in-game rendering pixel-for-pixel.
 */
public class PlayerMaidHudEditScreen extends Screen {

    private static final int SNAP_CENTER_THRESHOLD = 6;
    private static final int EDGE_MARGIN = PlayerMaidHudOverlay.SCREEN_EDGE_MARGIN;

    @Nullable
    private final Screen parentScreen;

    private boolean draftCustom;
    private double draftXRatio;
    private double draftYRatio;
    private PlayerMaidHudConfig.ScalePreset draftScalePreset;

    private int lastBoxX;
    private int lastBoxY;
    private int lastBoxW = 120;
    private int lastBoxH = 28;

    private boolean dragging = false;
    private double dragOffsetX = 0.0D;
    private double dragOffsetY = 0.0D;
    private boolean snappedCenterX = false;

    private Button scaleBtn;

    public PlayerMaidHudEditScreen(@Nullable Screen parentScreen) {
        super(Component.translatable("gui.companion_contract.hud.edit.title"));
        this.parentScreen = parentScreen;
        this.draftCustom = PlayerMaidHudConfig.isCustomPosition();
        this.draftXRatio = PlayerMaidHudConfig.getAnchorXRatio();
        this.draftYRatio = PlayerMaidHudConfig.getAnchorYRatio();
        this.draftScalePreset = PlayerMaidHudConfig.getScalePreset();
    }

    @Override
    protected void init() {
        super.init();

        int btnH = 18;
        int gap = 5;
        int saveW = 82;
        int scaleW = 92;
        int resetW = 68;
        int cancelW = 54;
        int totalW = saveW + scaleW + resetW + cancelW + gap * 3;
        int startX = Math.max(4, (this.width - totalW) / 2);
        int btnY = 26;

        this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.hud.edit.save"),
                btn -> saveAndClose()
        ).bounds(startX, btnY, saveW, btnH).build());

        this.scaleBtn = this.addRenderableWidget(Button.builder(
                buildScaleButtonLabel(),
                btn -> {
                    this.draftScalePreset = this.draftScalePreset.next();
                    btn.setMessage(buildScaleButtonLabel());
                }
        ).bounds(startX + saveW + gap, btnY, scaleW, btnH).build());

        this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.hud.edit.reset"),
                btn -> {
                    this.draftCustom = false;
                    this.draftXRatio = 0.5D;
                    this.draftYRatio = 0.75D;
                    this.snappedCenterX = false;
                }
        ).bounds(startX + saveW + scaleW + gap * 2, btnY, resetW, btnH).build());

        this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.hud.edit.cancel"),
                btn -> onClose()
        ).bounds(startX + saveW + scaleW + resetW + gap * 3, btnY, cancelW, btnH).build());
    }

    private Component buildScaleButtonLabel() {
        return Component.translatable(
                "gui.companion_contract.hud.edit.scale",
                Component.translatable(this.draftScalePreset.getTranslationKey())
        );
    }

    private void saveAndClose() {
        PlayerMaidHudConfig.setScalePreset(this.draftScalePreset);
        if (this.draftCustom) {
            PlayerMaidHudConfig.setCustomPosition(this.draftXRatio, this.draftYRatio);
        } else {
            PlayerMaidHudConfig.resetPosition();
        }
        onClose();
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics) {
        // Ultra-light translucent veil so underlying hearts/hunger/hotbar stay clearly visible for alignment
        guiGraphics.fill(0, 0, this.width, this.height, 0x38000000);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(guiGraphics);

        // Horizontal center snap guide line
        if (this.snappedCenterX) {
            int centerX = this.width / 2;
            guiGraphics.fill(centerX, 0, centerX + 1, this.height, 0x99C084FC);
        }

        // Render pixel-exact HUD preview via shared overlay renderer
        Minecraft mc = Minecraft.getInstance();
        Component[] previewLines = PlayerMaidHudOverlay.buildPreviewLines(mc.player);
        int[] box = PlayerMaidHudOverlay.renderHudAt(
                guiGraphics,
                this.font,
                this.width,
                this.height,
                previewLines[0],
                previewLines[1],
                this.draftCustom,
                this.draftXRatio,
                this.draftYRatio,
                this.draftScalePreset.scale()
        );
        this.lastBoxX = box[0];
        this.lastBoxY = box[1];
        this.lastBoxW = box[2];
        this.lastBoxH = box[3];

        // Highlight selection frame around draggable HUD preview
        boolean hovered = isInsideHudBox(mouseX, mouseY);
        int outlineColor = this.dragging ? 0xFFFACC15 : (hovered ? 0xFFE9D5FF : 0xAAFFFFFF);
        drawSelectionFrame(guiGraphics, this.lastBoxX - 2, this.lastBoxY - 2, this.lastBoxW + 4, this.lastBoxH + 4, outlineColor);

        // Top instruction banner
        Component hint = Component.translatable("gui.companion_contract.hud.edit.hint");
        int hintW = this.font.width(hint);
        int hintX = (this.width - hintW) / 2;
        int hintY = 8;
        guiGraphics.fill(hintX - 6, hintY - 3, hintX + hintW + 6, hintY + 11, 0x991A1423);
        guiGraphics.drawString(this.font, hint, hintX, hintY, 0xFFF3E8FF, true);

        // Coordinates / mode status readout just below top control buttons
        Component posStatus = this.draftCustom
                ? Component.translatable(
                "gui.companion_contract.hud.pos_custom",
                Math.round(this.draftXRatio * 100.0D),
                Math.round(this.draftYRatio * 100.0D)
        )
                : Component.translatable("gui.companion_contract.hud.pos_default");
        int statusW = this.font.width(posStatus);
        int statusX = (this.width - statusW) / 2;
        int statusY = 49;
        guiGraphics.fill(statusX - 5, statusY - 2, statusX + statusW + 5, statusY + 10, 0x771A1423);
        guiGraphics.drawString(this.font, posStatus, statusX, statusY, 0xFFE2D4F0, true);

        super.render(guiGraphics, mouseX, mouseY, partialTick);
    }

    private static void drawSelectionFrame(GuiGraphics guiGraphics, int x, int y, int w, int h, int color) {
        guiGraphics.fill(x, y, x + w, y + 1, color);
        guiGraphics.fill(x, y + h - 1, x + w, y + h, color);
        guiGraphics.fill(x, y + 1, x + 1, y + h - 1, color);
        guiGraphics.fill(x + w - 1, y + 1, x + w, y + h - 1, color);

        // Corner handles
        guiGraphics.fill(x - 1, y - 1, x + 2, y + 2, color);
        guiGraphics.fill(x + w - 2, y - 1, x + w + 1, y + 2, color);
        guiGraphics.fill(x - 1, y + h - 2, x + 2, y + h + 1, color);
        guiGraphics.fill(x + w - 2, y + h - 2, x + w + 1, y + h + 1, color);
    }

    private boolean isInsideHudBox(double mouseX, double mouseY) {
        return mouseX >= this.lastBoxX - 2 && mouseX <= this.lastBoxX + this.lastBoxW + 2
                && mouseY >= this.lastBoxY - 2 && mouseY <= this.lastBoxY + this.lastBoxH + 2;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0 && isInsideHudBox(mouseX, mouseY)) {
            this.dragging = true;
            this.dragOffsetX = mouseX - this.lastBoxX;
            this.dragOffsetY = mouseY - this.lastBoxY;
            this.snappedCenterX = false;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (this.dragging && button == 0) {
            int rawX = (int) Math.round(mouseX - this.dragOffsetX);
            int rawY = (int) Math.round(mouseY - this.dragOffsetY);
            applyBoxPosition(rawX, rawY, true);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && this.dragging) {
            this.dragging = false;
            this.snappedCenterX = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        int step = Screen.hasShiftDown() ? 5 : 1;
        int dx = 0;
        int dy = 0;
        if (keyCode == GLFW.GLFW_KEY_LEFT) {
            dx = -step;
        } else if (keyCode == GLFW.GLFW_KEY_RIGHT) {
            dx = step;
        } else if (keyCode == GLFW.GLFW_KEY_UP) {
            dy = -step;
        } else if (keyCode == GLFW.GLFW_KEY_DOWN) {
            dy = step;
        }
        if (dx != 0 || dy != 0) {
            applyBoxPosition(this.lastBoxX + dx, this.lastBoxY + dy, false);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void applyBoxPosition(int desiredBoxX, int desiredBoxY, boolean allowCenterSnap) {
        if (this.width <= 0 || this.height <= 0) {
            return;
        }
        int boxX = desiredBoxX;
        if (allowCenterSnap) {
            double centerX = boxX + this.lastBoxW / 2.0D;
            if (Math.abs(centerX - this.width / 2.0D) <= SNAP_CENTER_THRESHOLD) {
                boxX = (this.width - this.lastBoxW) / 2;
                this.snappedCenterX = true;
            } else {
                this.snappedCenterX = false;
            }
        } else {
            this.snappedCenterX = false;
        }

        int maxX = Math.max(EDGE_MARGIN, this.width - this.lastBoxW - EDGE_MARGIN);
        int maxY = Math.max(EDGE_MARGIN, this.height - this.lastBoxH - EDGE_MARGIN);
        boxX = Mth.clamp(boxX, EDGE_MARGIN, maxX);
        int boxY = Mth.clamp(desiredBoxY, EDGE_MARGIN, maxY);

        this.draftCustom = true;
        this.draftXRatio = Mth.clamp((boxX + this.lastBoxW / 2.0D) / this.width, 0.0D, 1.0D);
        this.draftYRatio = Mth.clamp((boxY + this.lastBoxH / 2.0D) / this.height, 0.0D, 1.0D);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(this.parentScreen);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
