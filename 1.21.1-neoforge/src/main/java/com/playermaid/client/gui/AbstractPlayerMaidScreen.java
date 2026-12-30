package com.playermaid.client.gui;

import com.playermaid.attachment.MaidRelationData;
import com.playermaid.client.sound.PlayerMaidVoiceClient;
import com.playermaid.favorability.FavorabilityManager;
import com.playermaid.menu.AbstractPlayerMaidMenu;
import com.playermaid.menu.PlayerMaidBaubleMenu;
import com.playermaid.network.SetMaidTaskPayload;
import com.playermaid.network.SwitchMaidTabPayload;
import com.playermaid.network.UpdateMaidVoicePayload;
import com.playermaid.relation.MaidRelationManager;
import com.playermaid.task.PlayerMaidTask;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Shared Touhou Little Maid native-style container screen providing:
 * - Left info panel (3D preview, name, health/food/armor bars, master box, task switch button)
 * - Pop-out native paginated task list panel (maid_gui_task.png, 12 tasks/page)
 * - Top 2 tabs: Main Backpack (x+94, y+5) and Baubles (x+119, y+5)
 */
public abstract class AbstractPlayerMaidScreen<T extends AbstractPlayerMaidMenu> extends AbstractContainerScreen<T> {

    protected static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath("touhou_little_maid", "textures/gui/maid_gui_main.png");
    protected static final ResourceLocation SIDE =
            ResourceLocation.fromNamespaceAndPath("touhou_little_maid", "textures/gui/maid_gui_side.png");
    protected static final ResourceLocation BACKPACK =
            ResourceLocation.fromNamespaceAndPath("touhou_little_maid", "textures/gui/maid_gui_backpack.png");
    protected static final ResourceLocation TASK_TEX =
            ResourceLocation.fromNamespaceAndPath("touhou_little_maid", "textures/gui/maid_gui_task.png");

    private static final DecimalFormat HP_FORMAT = new DecimalFormat("0.#");

    // Top tab bounds relative to (leftPos, topPos)
    protected static final int TAB_BACKPACK_X = 94;
    protected static final int TAB_BAUBLES_X = 119;
    protected static final int TAB_Y = 5;
    protected static final int TAB_WIDTH = 24;
    protected static final int TAB_HEIGHT = 25;

    // Top-right voice toggle / pack switcher button bounds relative to (leftPos, topPos)
    private static final int VOICE_BTN_X = 148;
    private static final int VOICE_BTN_Y = 7;
    private static final int VOICE_BTN_W = 58;
    private static final int VOICE_BTN_H = 18;

    // Left info bar positions relative to (leftPos, topPos)
    private static final int INFO_LEFT = 7;
    private static final int BAR_X = 18;
    private static final int HP_ROW_Y = 125;
    private static final int FOOD_ROW_Y = 146;
    private static final int ARMOR_ROW_Y = 167;

    // Task switcher button bounds relative to (leftPos, topPos)
    private static final int TASK_BTN_X = 6;
    private static final int TASK_BTN_Y = 225;
    private static final int TASK_BTN_W = 66;
    private static final int TASK_BTN_H = 22;

    // Pop-out task list panel (native maid_gui_task.png dimensions)
    private static final int TASK_PANEL_W = 92;
    private static final int TASK_PANEL_H = 251;
    private static final int TASKS_PER_PAGE = 12;
    private static final int TASK_ROW_H = 19;

    // Persist task panel open/page state seamlessly across tab switches
    private static boolean taskListOpen = false;
    private static int taskPage = 0;

    protected AbstractPlayerMaidScreen(T menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = 256;
        this.imageHeight = 256;
    }

    protected abstract int getActiveTabIndex();

    protected boolean showBackpackTab() {
        return true;
    }

    protected boolean canChangeTask() {
        return showBackpackTab();
    }

    protected abstract void renderRightPanelBg(GuiGraphics guiGraphics, int left, int top);

    protected abstract void renderRightPanelLabels(GuiGraphics guiGraphics, String maidName);

    private int getTaskPanelX() {
        return Math.max(2, this.leftPos - TASK_PANEL_W - 1);
    }

    private int getTaskPanelY() {
        return this.topPos + 5;
    }

    private static List<PlayerMaidTask> getVisibleTasks() {
        List<PlayerMaidTask> visible = new ArrayList<>();
        for (PlayerMaidTask task : PlayerMaidTask.values()) {
            if (task.isAvailable()) {
                visible.add(task);
            }
        }
        return visible;
    }

    private int getTotalTaskPages() {
        return Math.max(1, (getVisibleTasks().size() + TASKS_PER_PAGE - 1) / TASKS_PER_PAGE);
    }

    private PlayerMaidTask getCurrentTask() {
        return this.menu.getMaidTask();
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        this.renderTaskOverlays(guiGraphics, mouseX, mouseY);
        this.renderTooltip(guiGraphics, mouseX, mouseY);
        this.renderExtraTooltips(guiGraphics, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics guiGraphics, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        // 1. Main Touhou Little Maid background frame
        guiGraphics.blit(BG, x, y, 0, 0, this.imageWidth, this.imageHeight);

        // 2. Top dual tabs & optional voice button
        drawTopTabs(guiGraphics, x, y);
        if (canChangeTask()) {
            drawVoiceButtonBg(guiGraphics, x, y, mouseX, mouseY);
        }

        // 3. Subclass-specific right upper panel
        renderRightPanelBg(guiGraphics, x, y);

        // 4. 3D player maid preview
        Player maid = this.menu.getMaidPlayer();
        if (maid != null) {
            InventoryScreen.renderEntityInInventoryFollowsMouse(
                    guiGraphics,
                    x + 6, y + 12,
                    x + 72, y + 106,
                    32, 0.0625F,
                    mouseX, mouseY,
                    maid
            );
        }

        // 5. Left panel stat bars, master box, and task switch button frame
        drawLeftInfoGraphics(guiGraphics, x, y, mouseX, mouseY);

        // 6. Pop-out task list panel background
        if (taskListOpen && canChangeTask()) {
            drawTaskListPanelBg(guiGraphics, mouseX, mouseY);
        }
    }

    private void drawTopTabs(GuiGraphics guiGraphics, int x, int y) {
        int activeTab = getActiveTabIndex();

        if (showBackpackTab()) {
            if (activeTab == SwitchMaidTabPayload.TAB_BACKPACK) {
                guiGraphics.blit(SIDE, x + TAB_BACKPACK_X, y + TAB_Y, 107, 22, TAB_WIDTH, TAB_HEIGHT);
                guiGraphics.blit(SIDE, x + TAB_BACKPACK_X + 4, y + TAB_Y + 5, 107, 47, 16, 16);
            } else {
                guiGraphics.blit(SIDE, x + TAB_BACKPACK_X, y + TAB_Y + 1, 107, 0, TAB_WIDTH, 22);
                guiGraphics.blit(SIDE, x + TAB_BACKPACK_X + 4, y + TAB_Y + 5, 107, 47, 16, 16);
            }
        }

        if (activeTab == SwitchMaidTabPayload.TAB_BAUBLES) {
            guiGraphics.blit(SIDE, x + TAB_BAUBLES_X, y + TAB_Y, 132, 22, TAB_WIDTH, TAB_HEIGHT);
            guiGraphics.blit(SIDE, x + TAB_BAUBLES_X + 4, y + TAB_Y + 5, 157, 47, 16, 16);
        } else {
            guiGraphics.blit(SIDE, x + TAB_BAUBLES_X, y + TAB_Y + 1, 132, 0, TAB_WIDTH, 22);
            guiGraphics.blit(SIDE, x + TAB_BAUBLES_X + 4, y + TAB_Y + 5, 157, 47, 16, 16);
        }
    }

    private void drawVoiceButtonBg(GuiGraphics guiGraphics, int x, int y, int mouseX, int mouseY) {
        int bx = x + VOICE_BTN_X;
        int by = y + VOICE_BTN_Y;
        boolean hovered = mouseX >= bx && mouseX < bx + VOICE_BTN_W
                && mouseY >= by && mouseY < by + VOICE_BTN_H;
        boolean voiceOn = this.menu.isMaidVoiceEnabled();
        int border = voiceOn ? 0xFF3E2620 : 0xFF4A4A4A;
        int fill = voiceOn
                ? (hovered ? 0xFF8C7B60 : 0xFF6B5D47)
                : (hovered ? 0xFF6A6A6A : 0xFF525252);
        guiGraphics.fill(bx, by, bx + VOICE_BTN_W, by + VOICE_BTN_H, border);
        guiGraphics.fill(bx + 1, by + 1, bx + VOICE_BTN_W - 1, by + VOICE_BTN_H - 1, fill);
    }

    private void drawLeftInfoGraphics(GuiGraphics guiGraphics, int x, int y, int mouseX, int mouseY) {
        guiGraphics.fill(x + 7, y + 121, x + 71, y + 122, 0xFF9E9E9E);
        guiGraphics.fill(x + 7, y + 122, x + 71, y + 123, 0xFFE6E6E6);

        float health = this.menu.getMaidHealth();
        float maxHealth = this.menu.getMaidMaxHealth();
        int food = this.menu.getMaidFoodLevel();
        int armor = this.menu.getMaidArmorValue();

        drawStatBar(guiGraphics, x, y + HP_ROW_Y, 0, 18, Mth.clamp(health / maxHealth, 0.0F, 1.0F));
        drawStatBar(guiGraphics, x, y + FOOD_ROW_Y, 18, 28, Mth.clamp(food / 20.0F, 0.0F, 1.0F));
        drawStatBar(guiGraphics, x, y + ARMOR_ROW_Y, 9, 23, Mth.clamp(armor / 20.0F, 0.0F, 1.0F));

        // Master separator & compact box
        guiGraphics.fill(x + 7, y + 188, x + 71, y + 189, 0xFF9E9E9E);
        guiGraphics.fill(x + 7, y + 189, x + 71, y + 190, 0xFFE6E6E6);

        guiGraphics.fill(x + 6, y + 201, x + 72, y + 217, 0xFF555555);
        guiGraphics.fill(x + 7, y + 202, x + 71, y + 216, 0xFFDDDDDD);

        // Task switch button frame at bottom of left panel
        boolean hovered = canChangeTask()
                && mouseX >= x + TASK_BTN_X && mouseX < x + TASK_BTN_X + TASK_BTN_W
                && mouseY >= y + TASK_BTN_Y && mouseY < y + TASK_BTN_Y + TASK_BTN_H;
        int border = (taskListOpen && canChangeTask()) ? 0xFF0077A8 : 0xFF3A2E20;
        int fill;
        if (!canChangeTask()) {
            fill = 0xFFB8B8B8;
        } else if (taskListOpen) {
            fill = 0xFF5F4F3C;
        } else if (hovered) {
            fill = 0xFF8C7B60;
        } else {
            fill = 0xFF6B5D47;
        }
        guiGraphics.fill(x + TASK_BTN_X, y + TASK_BTN_Y, x + TASK_BTN_X + TASK_BTN_W, y + TASK_BTN_Y + TASK_BTN_H, border);
        guiGraphics.fill(x + TASK_BTN_X + 1, y + TASK_BTN_Y + 1, x + TASK_BTN_X + TASK_BTN_W - 1, y + TASK_BTN_Y + TASK_BTN_H - 1, fill);
    }

    private void drawStatBar(GuiGraphics guiGraphics, int baseX, int rowY, int iconU, int fillV, float ratio) {
        guiGraphics.blit(SIDE, baseX + INFO_LEFT, rowY, iconU, 0, 9, 9);
        guiGraphics.blit(SIDE, baseX + BAR_X, rowY, 0, 9, 47, 9);
        int fillWidth = Math.round(43.0F * ratio);
        if (fillWidth > 0) {
            guiGraphics.blit(SIDE, baseX + BAR_X + 2, rowY + 2, 2, fillV, fillWidth, 5);
        }
    }

    private void drawTaskListPanelBg(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        int px = getTaskPanelX();
        int py = getTaskPanelY();

        // Main native TLM task panel
        guiGraphics.blit(TASK_TEX, px, py, 0, 0, TASK_PANEL_W, TASK_PANEL_H);

        // Top buttons: Down (Next), Up (Prev), Close (X)
        boolean hoverNext = mouseX >= px + 4 && mouseX < px + 20 && mouseY >= py + 3 && mouseY < py + 16;
        boolean hoverPrev = mouseX >= px + 21 && mouseX < px + 37 && mouseY >= py + 3 && mouseY < py + 16;
        boolean hoverClose = mouseX >= px + 75 && mouseX < px + 88 && mouseY >= py + 3 && mouseY < py + 16;

        guiGraphics.blit(TASK_TEX, px + 4, py + 3, 93, hoverNext ? 14 : 0, 16, 13);
        guiGraphics.blit(TASK_TEX, px + 21, py + 3, 110, hoverPrev ? 14 : 0, 16, 13);
        guiGraphics.blit(TASK_TEX, px + 75, py + 3, 127, hoverClose ? 14 : 0, 13, 13);

        // Task row highlights
        List<PlayerMaidTask> visibleTasks = getVisibleTasks();
        int totalPages = Math.max(1, (visibleTasks.size() + TASKS_PER_PAGE - 1) / TASKS_PER_PAGE);
        if (taskPage >= totalPages) {
            taskPage = totalPages - 1;
        }
        PlayerMaidTask current = getCurrentTask();
        int start = taskPage * TASKS_PER_PAGE;
        int end = Math.min(visibleTasks.size(), start + TASKS_PER_PAGE);

        for (int i = start; i < end; i++) {
            int row = i - start;
            int rx = px + 4;
            int ry = py + 18 + row * TASK_ROW_H;
            boolean selected = visibleTasks.get(i) == current;
            boolean hovered = mouseX >= rx && mouseX < rx + 83 && mouseY >= ry && mouseY < ry + TASK_ROW_H;

            if (selected) {
                guiGraphics.blit(TASK_TEX, rx, ry, 93, 48, 83, TASK_ROW_H);
            } else if (hovered) {
                guiGraphics.blit(TASK_TEX, rx, ry, 93, 28, 83, TASK_ROW_H);
            }
        }
    }

    /**
     * Renders task item icons & labels on top of the screen so icons render with proper depth.
     */
    private void renderTaskOverlays(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        PlayerMaidTask current = getCurrentTask();

        // Current task icon inside the bottom-left button
        guiGraphics.renderFakeItem(current.getIcon(), this.leftPos + TASK_BTN_X + 2, this.topPos + TASK_BTN_Y + 3);
        String taskLabel = Component.translatable(current.getTranslationKey()).getString();
        String clippedTask = clipText(taskLabel, TASK_BTN_W - 22);
        int textColor = canChangeTask() ? 0xFFF5ECD7 : 0xFF333333;
        guiGraphics.drawString(this.font, clippedTask, this.leftPos + TASK_BTN_X + 20, this.topPos + TASK_BTN_Y + 7, textColor, false);

        if (canChangeTask()) {
            boolean voiceOn = this.menu.isMaidVoiceEnabled();
            Component voiceLabel = Component.translatable(
                    voiceOn ? "gui.companion_contract.voice.btn_on" : "gui.companion_contract.voice.btn_off"
            );
            String clippedVoice = clipText(voiceLabel.getString(), VOICE_BTN_W - 6);
            int vx = this.leftPos + VOICE_BTN_X + (VOICE_BTN_W - this.font.width(clippedVoice)) / 2;
            int vy = this.topPos + VOICE_BTN_Y + 5;
            guiGraphics.drawString(this.font, clippedVoice, vx, vy, voiceOn ? 0xFFF5ECD7 : 0xFFCCCCCC, false);
        }

        if (!taskListOpen || !canChangeTask()) {
            return;
        }

        int px = getTaskPanelX();
        int py = getTaskPanelY();

        // Page counter ("1/2" or "2/2")
        List<PlayerMaidTask> visibleTasks = getVisibleTasks();
        int totalPages = Math.max(1, (visibleTasks.size() + TASKS_PER_PAGE - 1) / TASKS_PER_PAGE);
        if (taskPage >= totalPages) {
            taskPage = totalPages - 1;
        }
        String pageText = (taskPage + 1) + "/" + totalPages;
        guiGraphics.drawString(this.font, pageText, px + 44, py + 6, 0x3A3A3A, false);

        int start = taskPage * TASKS_PER_PAGE;
        int end = Math.min(visibleTasks.size(), start + TASKS_PER_PAGE);

        for (int i = start; i < end; i++) {
            int row = i - start;
            PlayerMaidTask task = visibleTasks.get(i);
            int rx = px + 4;
            int ry = py + 18 + row * TASK_ROW_H;

            guiGraphics.renderFakeItem(task.getIcon(), rx + 1, ry + 1);
            String name = Component.translatable(task.getTranslationKey()).getString();
            int color = (task == current) ? 0xFFFFFF : 0xF2E9D8;
            guiGraphics.drawString(this.font, clipText(name, 59), rx + 21, ry + 6, color, false);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        String maidName = this.menu.getMaidDisplayName();

        // Compact favorability badge at top-left of 3D preview frame
        String favBadge = "♥Lv." + this.menu.getMaidFavorabilityLevel();
        guiGraphics.drawString(this.font, favBadge, 9, 14, 0xCC4477, false);

        // Maid name below 3D preview
        String clippedMaidName = clipText(maidName, 64);
        int nameX = 39 - this.font.width(clippedMaidName) / 2;
        guiGraphics.drawString(this.font, clippedMaidName, nameX, 110, 0x333333, false);

        // Stat numbers
        String hpText = HP_FORMAT.format(this.menu.getMaidHealth()) + "/" + HP_FORMAT.format(this.menu.getMaidMaxHealth());
        String foodText = this.menu.getMaidFoodLevel() + "/20";
        String armorText = String.valueOf(this.menu.getMaidArmorValue());

        guiGraphics.drawString(this.font, hpText, BAR_X, HP_ROW_Y + 10, 0x4A4A4A, false);
        guiGraphics.drawString(this.font, foodText, BAR_X, FOOD_ROW_Y + 10, 0x4A4A4A, false);
        guiGraphics.drawString(this.font, armorText, BAR_X, ARMOR_ROW_Y + 10, 0x4A4A4A, false);

        // Master label & name
        Component masterLabel = Component.translatable("gui.companion_contract.master_label");
        int masterLabelX = 39 - this.font.width(masterLabel) / 2;
        guiGraphics.drawString(this.font, masterLabel, masterLabelX, 191, 0x555555, false);

        String masterName = this.menu.isSelfContract()
                ? Component.translatable("gui.companion_contract.master_self_contract").getString()
                : this.menu.getMasterDisplayName();
        String clippedMasterName = clipText(masterName, 62);
        int masterNameX = 39 - this.font.width(clippedMasterName) / 2;
        int masterTextColor = this.menu.isSelfContract() ? 0x1A6B84 : 0x2B2B2B;
        guiGraphics.drawString(this.font, clippedMasterName, masterNameX, 205, masterTextColor, false);

        // Right panel header & hints
        renderRightPanelLabels(guiGraphics, maidName);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int relX = (int) (mouseX - this.leftPos);
        int relY = (int) (mouseY - this.topPos);

        // Voice toggle (left-click) / sound pack cycle + preview (right-click)
        if ((button == 0 || button == 1)
                && canChangeTask()
                && relX >= VOICE_BTN_X && relX < VOICE_BTN_X + VOICE_BTN_W
                && relY >= VOICE_BTN_Y && relY < VOICE_BTN_Y + VOICE_BTN_H) {
            UUID maidUuid = this.menu.getMaidUuid();
            if (maidUuid != null) {
                playClickSound();
                boolean curEnabled = this.menu.isMaidVoiceEnabled();
                String curPack = this.menu.getMaidSoundPackId();
                if (button == 0) {
                    PacketDistributor.sendToServer(new UpdateMaidVoicePayload(maidUuid, !curEnabled, curPack));
                } else {
                    String nextPack = PlayerMaidVoiceClient.cycleNextSoundPackId(curPack);
                    PacketDistributor.sendToServer(new UpdateMaidVoicePayload(maidUuid, curEnabled, nextPack));
                    PlayerMaidVoiceClient.previewSoundPack(nextPack);
                }
            }
            return true;
        }

        if (button == 0) {

            // 1. Top tabs
            if (relY >= TAB_Y && relY < TAB_Y + TAB_HEIGHT) {
                if (showBackpackTab() && relX >= TAB_BACKPACK_X && relX < TAB_BACKPACK_X + TAB_WIDTH) {
                    requestSwitchTab(SwitchMaidTabPayload.TAB_BACKPACK);
                    return true;
                }
                if (relX >= TAB_BAUBLES_X && relX < TAB_BAUBLES_X + TAB_WIDTH) {
                    requestSwitchTab(SwitchMaidTabPayload.TAB_BAUBLES);
                    return true;
                }
            }

            // 2. Task switch button at bottom of left panel
            if (canChangeTask()
                    && relX >= TASK_BTN_X && relX < TASK_BTN_X + TASK_BTN_W
                    && relY >= TASK_BTN_Y && relY < TASK_BTN_Y + TASK_BTN_H) {
                playClickSound();
                taskListOpen = !taskListOpen;
                return true;
            }

            // 3. Pop-out task list panel interactions
            if (taskListOpen && canChangeTask()) {
                int px = getTaskPanelX();
                int py = getTaskPanelY();
                if (mouseX >= px && mouseX < px + TASK_PANEL_W && mouseY >= py && mouseY < py + TASK_PANEL_H) {
                    // Next page (Down arrow)
                    if (mouseX >= px + 4 && mouseX < px + 20 && mouseY >= py + 3 && mouseY < py + 16) {
                        if (taskPage < getTotalTaskPages() - 1) {
                            taskPage++;
                            playClickSound();
                        }
                        return true;
                    }
                    // Prev page (Up arrow)
                    if (mouseX >= px + 21 && mouseX < px + 37 && mouseY >= py + 3 && mouseY < py + 16) {
                        if (taskPage > 0) {
                            taskPage--;
                            playClickSound();
                        }
                        return true;
                    }
                    // Close button
                    if (mouseX >= px + 75 && mouseX < px + 88 && mouseY >= py + 3 && mouseY < py + 16) {
                        taskListOpen = false;
                        playClickSound();
                        return true;
                    }
                    // Task rows
                    if (mouseX >= px + 4 && mouseX < px + 87 && mouseY >= py + 18) {
                        int row = (int) ((mouseY - (py + 18)) / TASK_ROW_H);
                        int index = taskPage * TASKS_PER_PAGE + row;
                        List<PlayerMaidTask> visibleTasks = getVisibleTasks();
                        if (row >= 0 && row < TASKS_PER_PAGE && index < visibleTasks.size()) {
                            int maidId = this.menu.getMaidEntityId();
                            if (maidId >= 0) {
                                playClickSound();
                                PacketDistributor.sendToServer(new SetMaidTaskPayload(maidId, visibleTasks.get(index)));
                            }
                            return true;
                        }
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (taskListOpen && canChangeTask()) {
            int px = getTaskPanelX();
            int py = getTaskPanelY();
            if (mouseX >= px && mouseX < px + TASK_PANEL_W && mouseY >= py && mouseY < py + TASK_PANEL_H) {
                if (scrollY < 0 && taskPage < getTotalTaskPages() - 1) {
                    taskPage++;
                    return true;
                }
                if (scrollY > 0 && taskPage > 0) {
                    taskPage--;
                    return true;
                }
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int guiLeft, int guiTop, int mouseButton) {
        if (taskListOpen && canChangeTask()) {
            int px = getTaskPanelX();
            int py = getTaskPanelY();
            if (mouseX >= px && mouseX < px + TASK_PANEL_W && mouseY >= py && mouseY < py + TASK_PANEL_H) {
                return false;
            }
        }
        return super.hasClickedOutside(mouseX, mouseY, guiLeft, guiTop, mouseButton);
    }

    private void requestSwitchTab(int targetTab) {
        if (targetTab == getActiveTabIndex()) {
            return;
        }
        int maidId = this.menu.getMaidEntityId();
        if (maidId < 0) {
            return;
        }
        playClickSound();
        PacketDistributor.sendToServer(new SwitchMaidTabPayload(maidId, targetTab));
    }

    private static void playClickSound() {
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F)
        );
    }

    private void renderExtraTooltips(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        int relX = mouseX - this.leftPos;
        int relY = mouseY - this.topPos;

        // Top tab tooltips
        if (relY >= TAB_Y && relY < TAB_Y + TAB_HEIGHT) {
            if (showBackpackTab() && relX >= TAB_BACKPACK_X && relX < TAB_BACKPACK_X + TAB_WIDTH) {
                guiGraphics.renderTooltip(this.font, Component.translatable("gui.companion_contract.tab.backpack"), mouseX, mouseY);
                return;
            }
            if (relX >= TAB_BAUBLES_X && relX < TAB_BAUBLES_X + TAB_WIDTH) {
                guiGraphics.renderTooltip(this.font, Component.translatable("gui.companion_contract.tab.baubles"), mouseX, mouseY);
                return;
            }
        }

        // Top voice toggle / sound pack button tooltip
        if (canChangeTask()
                && relX >= VOICE_BTN_X && relX < VOICE_BTN_X + VOICE_BTN_W
                && relY >= VOICE_BTN_Y && relY < VOICE_BTN_Y + VOICE_BTN_H) {
            String packId = this.menu.getMaidSoundPackId();
            boolean ttsReady = this.menu.isServerTtsReady();
            List<Component> tips = List.of(
                    Component.translatable(
                            "gui.companion_contract.voice.tooltip_pack",
                            PlayerMaidVoiceClient.getSoundPackDisplayName(packId)
                    ).withStyle(ChatFormatting.GOLD),
                    Component.translatable(ttsReady
                            ? "gui.companion_contract.voice.tooltip_tts_ready"
                            : "gui.companion_contract.voice.tooltip_tts_fallback")
                            .withStyle(ttsReady ? ChatFormatting.GREEN : ChatFormatting.GRAY),
                    Component.translatable("gui.companion_contract.voice.tooltip_hint")
                            .withStyle(ChatFormatting.AQUA)
            );
            guiGraphics.renderComponentTooltip(this.font, tips, mouseX, mouseY);
            return;
        }

        // Task switch button tooltip
        if (relX >= TASK_BTN_X && relX < TASK_BTN_X + TASK_BTN_W
                && relY >= TASK_BTN_Y && relY < TASK_BTN_Y + TASK_BTN_H) {
            Component currentName = Component.translatable(getCurrentTask().getTranslationKey());
            Component tip = canChangeTask()
                    ? Component.translatable("gui.companion_contract.task.button_hint")
                    : Component.translatable("gui.companion_contract.task.readonly_hint");
            guiGraphics.renderComponentTooltip(this.font, List.of(
                    Component.translatable("gui.companion_contract.task.current", currentName),
                    tip
            ), mouseX, mouseY);
            return;
        }

        // Favorability tooltip when hovering 3D preview / name area
        if (relX >= 6 && relX <= 72 && relY >= 12 && relY <= 119) {
            int fav = this.menu.getMaidFavorability();
            int level = FavorabilityManager.getLevel(fav);
            int remaining = FavorabilityManager.getRemainingToNextLevel(fav);
            int unlocked = FavorabilityManager.getUnlockedBaubleSlots(fav);
            List<Component> lines = new ArrayList<>();
            lines.add(Component.translatable(
                    "gui.companion_contract.tooltip.favorability",
                    level,
                    fav,
                    FavorabilityManager.MAX_FAVORABILITY
            ).withStyle(ChatFormatting.LIGHT_PURPLE));
            lines.add(remaining > 0
                    ? Component.translatable("gui.companion_contract.tooltip.favorability_next", remaining).withStyle(ChatFormatting.GRAY)
                    : Component.translatable("gui.companion_contract.tooltip.favorability_max").withStyle(ChatFormatting.GOLD));
            lines.add(Component.translatable(
                    "gui.companion_contract.tooltip.bauble_slots",
                    unlocked,
                    PlayerMaidBaubleMenu.BAUBLE_END
            ).withStyle(ChatFormatting.AQUA));
            guiGraphics.renderComponentTooltip(this.font, lines, mouseX, mouseY);
            return;
        }

        // Master box tooltip (especially helpful if self-contract label is clipped)
        if (relX >= 6 && relX <= 72 && relY >= 201 && relY <= 217) {
            Component fullMaster = this.menu.isSelfContract()
                    ? Component.translatable("gui.companion_contract.master_self_contract")
                    : Component.literal(this.menu.getMasterDisplayName());
            guiGraphics.renderTooltip(this.font, fullMaster, mouseX, mouseY);
            return;
        }

        // Left info bar tooltips
        if (relX >= 6 && relX <= 72) {
            if (relY >= HP_ROW_Y && relY <= HP_ROW_Y + 18) {
                guiGraphics.renderTooltip(
                        this.font,
                        Component.translatable(
                                "gui.companion_contract.tooltip.health",
                                HP_FORMAT.format(this.menu.getMaidHealth()),
                                HP_FORMAT.format(this.menu.getMaidMaxHealth())
                        ),
                        mouseX, mouseY
                );
            } else if (relY >= FOOD_ROW_Y && relY <= FOOD_ROW_Y + 18) {
                guiGraphics.renderTooltip(
                        this.font,
                        Component.translatable("gui.companion_contract.tooltip.food", this.menu.getMaidFoodLevel()),
                        mouseX, mouseY
                );
            } else if (relY >= ARMOR_ROW_Y && relY <= ARMOR_ROW_Y + 18) {
                guiGraphics.renderTooltip(
                        this.font,
                        Component.translatable("gui.companion_contract.tooltip.armor", this.menu.getMaidArmorValue()),
                        mouseX, mouseY
                );
            }
        }
    }

    protected String clipText(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int ellipsisWidth = this.font.width(ellipsis);
        return this.font.plainSubstrByWidth(text, Math.max(0, maxWidth - ellipsisWidth)) + ellipsis;
    }
}
