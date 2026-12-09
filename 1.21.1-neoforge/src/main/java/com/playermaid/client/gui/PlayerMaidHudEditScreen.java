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
 * Full-screen interactive drag-and-drop editor for positioning and scaling the Player Maid HUD.
 * Keeps the underlying game HUD clearly visible (no blur) with center-snap guides and arrow-key nudging.
 */
public class PlayerMaidHudEditScreen extends Screen {

    private static final int HIT_PADDING = 4;
    private static final int EDGE_MARGIN = 4;
    private static final double CENTER_SNAP_THRESHOLD = 6.0D;

    @Nullable
    private final Screen parentScreen;

    private boolean draftCustom;
    private double draftXRatio;
    private double draftYRatio;
    private PlayerMaidHudConfig.ScalePreset draftScalePreset;

    private boolean dragging = false;
    private boolean snappedCenter = false;
    private double dragOffsetX = 0.0D;
    private double dragOffsetY = 0.0D;

    private int[] lastBox = new int[]{0, 0, 100, 28};

    private Button scaleBtn;

    public PlayerMaidHudEditScreen(@Nullable Screen parentScreen) {
        super(Component.translatable("gui.companion_contract.hud_edit.title"));
        this.parentScreen = parentScreen;
        this.draftCustom = PlayerMaidHudConfig.isCustomPosition();
        this.draftXRatio = PlayerMaidHudConfig.getAnchorXRatio();
        this.draftYRatio = PlayerMaidHudConfig.getAnchorYRatio();
        this.draftScalePreset = PlayerMaidHudConfig.getScalePreset();
    }

    @Override
    protected void init() {
        super.init();

        int saveW = 76;
        int scaleW = 98;
        int resetW = 64;
        int cancelW = 52;
        int gap = 4;
        int totalW = saveW + scaleW + resetW + cancelW + gap * 3;
        int startX = (this.width - totalW) / 2;
        int btnY = 24;

        this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.hud_edit.save"),
                btn -> saveAndClose()
        ).bounds(startX, btnY, saveW, 18).build());

        int scaleX = startX + saveW + gap;
        this.scaleBtn = this.addRenderableWidget(Button.builder(
                buildScaleButtonLabel(),
                btn -> {
                    this.draftScalePreset = this.draftScalePreset.next();
                    btn.setMessage(buildScaleButtonLabel());
                }
        ).bounds(scaleX, btnY, scaleW, 18).build());

        int resetX = scaleX + scaleW + gap;
        this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.hud_edit.reset"),
                btn -> {
                    this.draftCustom = false;
                    this.draftXRatio = 0.5D;
                    this.draftYRatio = 0.75D;
                    this.snappedCenter = false;
                }
        ).bounds(resetX, btnY, resetW, 18).build());

        int cancelX = resetX + resetW + gap;
        this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.hud_edit.cancel"),
                btn -> returnToParent()
        ).bounds(cancelX, btnY, cancelW, 18).build());
    }

    private Component buildScaleButtonLabel() {
        return Component.translatable(
                "gui.companion_contract.hud_edit.scale",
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
        returnToParent();
    }

    private void returnToParent() {
        Minecraft.getInstance().setScreen(this.parentScreen);
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        // Intentionally skip Minecraft 1.21.1's Gaussian blur so the vanilla hotbar/hearts remain sharp for alignment
        guiGraphics.fill(0, 0, this.width, this.height, 0x38000000);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);

        // Top instruction banner
        Component hint = Component.translatable("gui.companion_contract.hud_edit.hint");
        int hintW = this.font.width(hint);
        int hintX = (this.width - hintW) / 2;
        guiGraphics.fill(hintX - 6, 7, hintX + hintW + 6, 19, 0x8814101C);
        guiGraphics.drawString(this.font, hint, hintX, 9, 0xFFEFF8FF, true);

        // Vertical center snap guide line while snapped during drag
        if (this.dragging && this.snappedCenter) {
            int centerX = this.width / 2;
            guiGraphics.fill(centerX, 46, centerX + 1, this.height - 4, 0xAAC084FC);
        }

        // Render live/sample HUD preview with exact shared scaling & bounds
        Minecraft mc = Minecraft.getInstance();
        PlayerMaidHudOverlay.HudLines lines = PlayerMaidHudOverlay.buildPreviewLines(mc.player);
        this.lastBox = PlayerMaidHudOverlay.renderHudAt(
                guiGraphics,
                this.font,
                this.width,
                this.height,
                lines.primary(),
                lines.secondary(),
                this.draftCustom,
                this.draftXRatio,
                this.draftYRatio,
                this.draftScalePreset.scale()
        );

        int bx = this.lastBox[0];
        int by = this.lastBox[1];
        int bw = this.lastBox[2];
        int bh = this.lastBox[3];

        boolean hovered = isInsideHitBox(mouseX, mouseY);
        int frameColor = this.dragging ? 0xFFFFD54F : (hovered ? 0xFF55FFFF : 0xCCDFD5F0);

        // 1px outer selection rectangle
        int x1 = bx - 1;
        int y1 = by - 1;
        int x2 = bx + bw + 1;
        int y2 = by + bh + 1;
        guiGraphics.fill(x1, y1, x2, y1 + 1, frameColor);
        guiGraphics.fill(x1, y2 - 1, x2, y2, frameColor);
        guiGraphics.fill(x1, y1, x1 + 1, y2, frameColor);
        guiGraphics.fill(x2 - 1, y1, x2, y2, frameColor);

        // Corner accent ticks
        int cornerLen = Math.min(5, Math.min(bw, bh) / 2);
        int cornerColor = this.dragging ? 0xFFFFF59D : 0xFFFFFFFF;
        // Top-left
        guiGraphics.fill(x1 - 1, y1 - 1, x1 + cornerLen, y1 + 1, cornerColor);
        guiGraphics.fill(x1 - 1, y1 - 1, x1 + 1, y1 + cornerLen, cornerColor);
        // Top-right
        guiGraphics.fill(x2 - cornerLen, y1 - 1, x2 + 1, y1 + 1, cornerColor);
        guiGraphics.fill(x2 - 1, y1 - 1, x2 + 1, y1 + cornerLen, cornerColor);
        // Bottom-left
        guiGraphics.fill(x1 - 1, y2 - 1, x1 + cornerLen, y2 + 1, cornerColor);
        guiGraphics.fill(x1 - 1, y2 - cornerLen, x1 + 1, y2 + 1, cornerColor);
        // Bottom-right
        guiGraphics.fill(x2 - cornerLen, y2 - 1, x2 + 1, y2 + 1, cornerColor);
        guiGraphics.fill(x2 - 1, y2 - cornerLen, x2 + 1, y2 + 1, cornerColor);
    }

    private boolean isInsideHitBox(double mouseX, double mouseY) {
        int bx = this.lastBox[0];
        int by = this.lastBox[1];
        int bw = this.lastBox[2];
        int bh = this.lastBox[3];
        return mouseX >= bx - HIT_PADDING && mouseX <= bx + bw + HIT_PADDING
                && mouseY >= by - HIT_PADDING && mouseY <= by + bh + HIT_PADDING;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0 && isInsideHitBox(mouseX, mouseY)) {
            this.dragging = true;
            double centerX = this.lastBox[0] + this.lastBox[2] / 2.0D;
            double centerY = this.lastBox[1] + this.lastBox[3] / 2.0D;
            this.dragOffsetX = mouseX - centerX;
            this.dragOffsetY = mouseY - centerY;
            this.snappedCenter = Math.abs(centerX - this.width / 2.0D) <= 1.0D;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == 0 && this.dragging) {
            double desiredCenterX = mouseX - this.dragOffsetX;
            double desiredCenterY = mouseY - this.dragOffsetY;

            // Horizontal magnetic snap to screen center within +-6px
            double screenCenterX = this.width / 2.0D;
            if (Math.abs(desiredCenterX - screenCenterX) <= CENTER_SNAP_THRESHOLD) {
                desiredCenterX = screenCenterX;
                this.snappedCenter = true;
            } else {
                this.snappedCenter = false;
            }

            applyCenterPixels(desiredCenterX, desiredCenterY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && this.dragging) {
            this.dragging = false;
            this.snappedCenter = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            returnToParent();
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
            double curCenterX = this.lastBox[0] + this.lastBox[2] / 2.0D;
            double curCenterY = this.lastBox[1] + this.lastBox[3] / 2.0D;
            this.snappedCenter = false;
            applyCenterPixels(curCenterX + dx, curCenterY + dy);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void applyCenterPixels(double centerX, double centerY) {
        if (this.width <= 0 || this.height <= 0) {
            return;
        }
        double halfW = this.lastBox[2] / 2.0D;
        double halfH = this.lastBox[3] / 2.0D;

        double minCenterX = EDGE_MARGIN + halfW;
        double maxCenterX = Math.max(minCenterX, this.width - EDGE_MARGIN - halfW);
        double minCenterY = EDGE_MARGIN + halfH;
        double maxCenterY = Math.max(minCenterY, this.height - EDGE_MARGIN - halfH);

        double clampedX = Mth.clamp(centerX, minCenterX, maxCenterX);
        double clampedY = Mth.clamp(centerY, minCenterY, maxCenterY);

        this.draftXRatio = Mth.clamp(clampedX / this.width, 0.0D, 1.0D);
        this.draftYRatio = Mth.clamp(clampedY / this.height, 0.0D, 1.0D);
        this.draftCustom = true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
