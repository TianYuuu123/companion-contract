package com.playermaid.client.gui;

import com.playermaid.PlayerMaidMod;
import com.playermaid.attachment.MaidRangeMode;
import com.playermaid.attachment.MaidRelationData;
import com.playermaid.client.hud.PlayerMaidHudConfig;
import com.playermaid.client.sound.PlayerMaidVoiceClient;
import com.playermaid.favorability.FavorabilityManager;
import com.playermaid.network.MaidRosterEntry;
import com.playermaid.network.MasterReleaseMaidPayload;
import com.playermaid.network.OpenMaidRosterPayload;
import com.playermaid.network.OpenRemoteMaidInventoryPayload;
import com.playermaid.network.RequestOpenDiaryPayload;
import com.playermaid.network.RequestOpenWishPayload;
import com.playermaid.network.UpdateMaidFriendlyFirePayload;
import com.playermaid.network.UpdateMaidRangePayload;
import com.playermaid.network.UpdateMaidVoicePayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Touhou Little Maid style hardcover open-book Maid Roster & Activity Range Screen.
 * - Left page: all maids (player maids + regular TLM EntityMaids) with live HP/food/distance & inline release button.
 * - Right page: activity range configuration (enabled for player maids; grayed out with notice for regular TLM maids).
 */
public class MaidRosterScreen extends Screen {

    private static final ResourceLocation BOOK_TEX =
            ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "textures/gui/maid_roster_book.png");
    private static final ResourceLocation SIDE_TEX =
            ResourceLocation.fromNamespaceAndPath("touhou_little_maid", "textures/gui/maid_gui_side.png");

    private static final int BOOK_WIDTH = 400;
    private static final int BOOK_HEIGHT = 246;

    // Left page geometry (relative to book left/top)
    private static final int LEFT_PAGE_X = 20;
    private static final int LEFT_PAGE_W = 168;
    private static final int LIST_TOP = 43;
    private static final int ROW_HEIGHT = 38;
    private static final int CARD_HEIGHT = 36;
    private static final int PAGE_SIZE = 4;

    // Inline release & remote backpack buttons inside each row
    private static final int RELEASE_BTN_W = 31;
    private static final int RELEASE_BTN_H = 13;
    private static final int RELEASE_BTN_RIGHT_MARGIN = 3;
    private static final int RELEASE_BTN_Y_OFFSET = 3;
    private static final int REMOTE_BTN_W = 28;
    private static final int REMOTE_BTN_GAP = 2;

    // Right page geometry (relative to book left/top)
    private static final int RIGHT_PAGE_X = 211;
    private static final int RIGHT_PAGE_W = 168;

    // Book ink palette
    private static final int INK_DARK = 0x3B2A1E;
    private static final int INK_MID = 0x5E4534;
    private static final int INK_MUTED = 0x8C6D53;
    private static final int INK_DISABLED = 0xA48C74;
    private static final int INK_CRIMSON = 0x8E2438;
    private static final int INK_PLUM = 0x4B3D7A;
    private static final int INK_SUBORDINATE = 0x8A5216;
    private static final int INK_SELF_CONTRACT = 0x1A6B84;

    private static final DecimalFormat HP_FORMAT = new DecimalFormat("0.#");
    private static final DecimalFormat DIST_FORMAT = new DecimalFormat("0.0");

    private int tlmMaidCount;
    private List<MaidRosterEntry> allMaids = new ArrayList<>();
    private boolean hasSelectedPos;
    private BlockPos selectedPos;
    private ResourceLocation selectedDimension;
    private boolean serverTtsReady;

    private int currentPage = 0;
    @Nullable
    private UUID selectedMaidUuid;
    @Nullable
    private UUID confirmReleaseUuid;

    // Right-page editor state
    private boolean hudSettingsMode = false;
    private MaidRangeMode editMode = MaidRangeMode.NONE;
    private ResourceLocation editDimension = MaidRelationData.DEFAULT_ANCHOR_DIMENSION;
    @Nullable
    private Component feedbackMessage;
    private int feedbackColor = 0xFF1F6E33;

    // Widgets
    private Button prevPageBtn;
    private Button nextPageBtn;

    private Button modeNoneBtn;
    private Button modeFollowBtn;
    private Button modeFixedBtn;

    private Button radiusMinus10Btn;
    private Button radiusMinus1Btn;
    private Button radiusPlus1Btn;
    private Button radiusPlus10Btn;
    private EditBox radiusBox;

    private EditBox posXBox;
    private EditBox posYBox;
    private EditBox posZBox;
    private EditBox chatSuffixBox;
    private Button voiceToggleBtn;
    private Button friendlyFireBtn;
    private Button useCurrentPosBtn;
    private Button useSelectedPosBtn;
    private Button applyBtn;
    private Button viewDiaryBtn;
    private Button viewWishBtn;
    private Button hudSettingsBtn;

    // Right-page HUD settings widgets
    private Button hudToggleBtn;
    private Button hudScaleBtn;
    private Button hudMoveBtn;
    private Button hudResetPosBtn;
    private Button hudBackBtn;

    public MaidRosterScreen(OpenMaidRosterPayload payload) {
        super(Component.translatable("gui.companion_contract.roster.book_title"));
        applyPayload(payload, false);
    }

    public void refreshData(OpenMaidRosterPayload payload) {
        applyPayload(payload, true);
        if (this.radiusBox != null) {
            loadSelectedMaidIntoEditor();
            updateWidgetStates();
        }
    }

    private void applyPayload(OpenMaidRosterPayload payload, boolean isRefresh) {
        this.tlmMaidCount = Math.max(0, payload.tlmMaidCount());
        this.allMaids = new ArrayList<>(payload.playerMaids());
        this.hasSelectedPos = payload.hasSelectedPos();
        this.selectedPos = payload.selectedPos();
        this.selectedDimension = payload.selectedDimension();
        this.serverTtsReady = payload.serverTtsReady();
        this.confirmReleaseUuid = null;

        if (this.allMaids.isEmpty()) {
            this.selectedMaidUuid = null;
            this.currentPage = 0;
        } else {
            boolean foundSelected = false;
            if (this.selectedMaidUuid != null) {
                for (int i = 0; i < this.allMaids.size(); i++) {
                    if (this.allMaids.get(i).maidUuid().equals(this.selectedMaidUuid)) {
                        foundSelected = true;
                        this.currentPage = i / PAGE_SIZE;
                        break;
                    }
                }
            }
            if (!foundSelected) {
                this.selectedMaidUuid = this.allMaids.get(0).maidUuid();
                this.currentPage = 0;
            }
        }

        if (isRefresh) {
            this.feedbackMessage = Component.translatable("gui.companion_contract.roster.saved");
            this.feedbackColor = 0xFF1F6E33;
        }
    }

    @Override
    protected void init() {
        super.init();
        int left = (this.width - BOOK_WIDTH) / 2;
        int top = (this.height - BOOK_HEIGHT) / 2;

        // Left page bottom pagination
        int leftPageX = left + LEFT_PAGE_X;
        int pageBtnY = top + 201;
        this.prevPageBtn = this.addRenderableWidget(Button.builder(Component.literal("<"), btn -> {
            if (this.currentPage > 0) {
                this.currentPage--;
                this.confirmReleaseUuid = null;
                updateWidgetStates();
            }
        }).bounds(leftPageX, pageBtnY, 24, 18).build());

        this.nextPageBtn = this.addRenderableWidget(Button.builder(Component.literal(">"), btn -> {
            if (this.currentPage < getMaxPage()) {
                this.currentPage++;
                this.confirmReleaseUuid = null;
                updateWidgetStates();
            }
        }).bounds(leftPageX + LEFT_PAGE_W - 24, pageBtnY, 24, 18).build());

        // Right page controls (preserved identically, without releaseBtn)
        int rx = left + RIGHT_PAGE_X;

        // 3 mode toggle buttons (53 + 4 + 54 + 4 + 53 = 168)
        int modeY = top + 44;
        this.modeNoneBtn = this.addRenderableWidget(Button.builder(
                Component.translatable(MaidRangeMode.NONE.getTranslationKey()),
                btn -> setEditMode(MaidRangeMode.NONE)
        ).bounds(rx, modeY, 53, 18).build());

        this.modeFollowBtn = this.addRenderableWidget(Button.builder(
                Component.translatable(MaidRangeMode.FOLLOW_MASTER.getTranslationKey()),
                btn -> setEditMode(MaidRangeMode.FOLLOW_MASTER)
        ).bounds(rx + 57, modeY, 54, 18).build());

        this.modeFixedBtn = this.addRenderableWidget(Button.builder(
                Component.translatable(MaidRangeMode.FIXED_POS.getTranslationKey()),
                btn -> setEditMode(MaidRangeMode.FIXED_POS)
        ).bounds(rx + 115, modeY, 53, 18).build());

        // Radius controls (27 + 3 + 22 + 3 + 58 + 3 + 22 + 3 + 27 = 168)
        int radiusY = top + 80;
        this.radiusMinus10Btn = this.addRenderableWidget(Button.builder(Component.literal("-10"),
                btn -> adjustRadius(-10)).bounds(rx, radiusY, 27, 18).build());
        this.radiusMinus1Btn = this.addRenderableWidget(Button.builder(Component.literal("-1"),
                btn -> adjustRadius(-1)).bounds(rx + 30, radiusY, 22, 18).build());

        this.radiusBox = this.addRenderableWidget(new EditBox(
                this.font, rx + 55, radiusY + 1, 58, 16,
                Component.translatable(
                        "gui.companion_contract.roster.radius_label",
                        MaidRelationData.MIN_RANGE_RADIUS,
                        MaidRelationData.MAX_RANGE_RADIUS
                )
        ));
        this.radiusBox.setMaxLength(4);
        this.radiusBox.setFilter(s -> s.isEmpty() || s.matches("\\d+"));

        this.radiusPlus1Btn = this.addRenderableWidget(Button.builder(Component.literal("+1"),
                btn -> adjustRadius(1)).bounds(rx + 116, radiusY, 22, 18).build());
        this.radiusPlus10Btn = this.addRenderableWidget(Button.builder(Component.literal("+10"),
                btn -> adjustRadius(10)).bounds(rx + 141, radiusY, 27, 18).build());

        // X / Y / Z EditBoxes (10+43 + 4 + 10+43 + 4 + 10+44 = 168)
        int coordY = top + 116;
        this.posXBox = createSignedIntBox(rx + 10, coordY, 43, "X");
        this.posYBox = createSignedIntBox(rx + 67, coordY, 43, "Y");
        this.posZBox = createSignedIntBox(rx + 124, coordY, 44, "Z");

        // Quick-fill coordinate buttons (81 + 6 + 81 = 168)
        int quickY = top + 138;
        this.useCurrentPosBtn = this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.roster.use_current_pos"),
                btn -> fillCurrentPosition()
        ).bounds(rx, quickY, 81, 18).build());

        this.useSelectedPosBtn = this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.roster.use_selected_pos"),
                btn -> fillSelectedPosition()
        ).bounds(rx + 87, quickY, 81, 18).build());

        // Chat suffix EditBox + Voice toggle/pack button + Friendly-fire protection toggle (22 + 42 + 2 + 50 + 2 + 50 = 168)
        this.chatSuffixBox = this.addRenderableWidget(new EditBox(
                this.font,
                rx + 22,
                top + 172,
                42,
                16,
                Component.translatable("gui.companion_contract.roster.chat_suffix_label")
        ));
        this.chatSuffixBox.setMaxLength(MaidRelationData.MAX_CHAT_SUFFIX_LENGTH);
        this.chatSuffixBox.setFilter(s -> !s.contains("\r") && !s.contains("\n"));

        this.voiceToggleBtn = this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.voice.btn_on_short"),
                btn -> toggleSelectedMaidVoice()
        ).bounds(rx + 66, top + 171, 50, 18).build());

        this.friendlyFireBtn = this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.friendly_fire.btn_off"),
                btn -> toggleSelectedMaidFriendlyFire()
        ).bounds(rx + 118, top + 171, 50, 18).build());

        // Bottom 4 compact buttons (40 + 2 + 40 + 2 + 44 + 2 + 38 = 168)
        this.applyBtn = this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.roster.apply_short"),
                btn -> submitRangeUpdate()
        ).bounds(rx, top + 201, 40, 18).build());

        this.viewDiaryBtn = this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.roster.view_diary_short"),
                btn -> {
                    MaidRosterEntry entry = getSelectedEntry();
                    if (entry != null && entry.isPlayerMaid()) {
                        this.confirmReleaseUuid = null;
                        PacketDistributor.sendToServer(
                                new RequestOpenDiaryPayload(entry.maidUuid(), !entry.isSelfContract())
                        );
                    }
                }
        ).bounds(rx + 42, top + 201, 40, 18).build());

        this.viewWishBtn = this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.roster.view_wish_short"),
                btn -> {
                    this.confirmReleaseUuid = null;
                    MaidRosterEntry entry = getSelectedEntry();
                    if (entry != null && entry.isPlayerMaid()) {
                        PacketDistributor.sendToServer(
                                new RequestOpenWishPayload(entry.maidUuid(), !entry.isSelfContract())
                        );
                    } else {
                        PacketDistributor.sendToServer(new RequestOpenWishPayload(null, true));
                    }
                }
        ).bounds(rx + 84, top + 201, 44, 18).build());

        this.hudSettingsBtn = this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.roster.hud_settings_short"),
                btn -> {
                    this.confirmReleaseUuid = null;
                    this.hudSettingsMode = true;
                    this.feedbackMessage = null;
                    updateWidgetStates();
                }
        ).bounds(rx + 130, top + 201, 38, 18).build());

        // HUD settings sub-panel widgets (shown only when hudSettingsMode == true)
        this.hudToggleBtn = this.addRenderableWidget(Button.builder(
                buildHudToggleLabel(),
                btn -> {
                    PlayerMaidHudConfig.setEnabled(!PlayerMaidHudConfig.isEnabled());
                    this.feedbackMessage = null;
                    updateWidgetStates();
                }
        ).bounds(rx, top + 46, RIGHT_PAGE_W, 18).build());

        this.hudScaleBtn = this.addRenderableWidget(Button.builder(
                buildHudScaleLabel(),
                btn -> {
                    PlayerMaidHudConfig.cycleScalePreset();
                    this.feedbackMessage = null;
                    updateWidgetStates();
                }
        ).bounds(rx, top + 69, RIGHT_PAGE_W, 18).build());

        this.hudMoveBtn = this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.hud.move_position"),
                btn -> {
                    this.confirmReleaseUuid = null;
                    this.feedbackMessage = null;
                    Minecraft.getInstance().setScreen(new PlayerMaidHudEditScreen(this));
                }
        ).bounds(rx, top + 92, RIGHT_PAGE_W, 18).build());

        this.hudResetPosBtn = this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.hud.reset_position"),
                btn -> {
                    PlayerMaidHudConfig.resetPosition();
                    this.feedbackMessage = Component.translatable("gui.companion_contract.hud.reset_done");
                    this.feedbackColor = 0xFF1F6E33;
                    updateWidgetStates();
                }
        ).bounds(rx, top + 115, RIGHT_PAGE_W, 18).build());

        this.hudBackBtn = this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.hud.back_to_range"),
                btn -> {
                    this.hudSettingsMode = false;
                    this.feedbackMessage = null;
                    updateWidgetStates();
                }
        ).bounds(rx + 24, top + 201, 120, 18).build());

        loadSelectedMaidIntoEditor();
        updateWidgetStates();
    }

    private static Component buildHudToggleLabel() {
        boolean on = PlayerMaidHudConfig.isEnabled();
        Component state = Component.translatable(on
                ? "gui.companion_contract.hud.state.on"
                : "gui.companion_contract.hud.state.off")
                .withStyle(on ? ChatFormatting.GREEN : ChatFormatting.RED);
        return Component.translatable("gui.companion_contract.hud.toggle", state);
    }

    private static Component buildHudScaleLabel() {
        Component scaleName = Component.translatable(PlayerMaidHudConfig.getScalePreset().getTranslationKey());
        return Component.translatable("gui.companion_contract.hud.scale_btn", scaleName);
    }

    private EditBox createSignedIntBox(int x, int y, int width, String label) {
        EditBox box = this.addRenderableWidget(new EditBox(this.font, x, y, width, 16, Component.literal(label)));
        box.setMaxLength(10);
        box.setFilter(s -> s.isEmpty() || s.equals("-") || s.matches("-?\\d+"));
        return box;
    }

    @Nullable
    private MaidRosterEntry getSelectedEntry() {
        if (this.selectedMaidUuid == null) {
            return null;
        }
        for (MaidRosterEntry entry : this.allMaids) {
            if (entry.maidUuid().equals(this.selectedMaidUuid)) {
                return entry;
            }
        }
        return null;
    }

    private boolean isEditablePlayerMaidSelected() {
        MaidRosterEntry entry = getSelectedEntry();
        return entry != null && entry.isPlayerMaid();
    }

    private boolean isSelfContractSelected() {
        MaidRosterEntry entry = getSelectedEntry();
        return entry != null && entry.isSelfContract();
    }

    private void loadSelectedMaidIntoEditor() {
        MaidRosterEntry entry = getSelectedEntry();
        if (entry == null || !entry.isPlayerMaid()) {
            this.editMode = MaidRangeMode.NONE;
            this.editDimension = MaidRelationData.DEFAULT_ANCHOR_DIMENSION;
            this.radiusBox.setValue(String.valueOf(MaidRelationData.DEFAULT_RANGE_RADIUS));
            this.posXBox.setValue("0");
            this.posYBox.setValue("64");
            this.posZBox.setValue("0");
            this.chatSuffixBox.setValue("");
            return;
        }
        this.editMode = entry.rangeMode();
        this.editDimension = entry.anchorDimension();
        this.radiusBox.setValue(String.valueOf(entry.rangeRadius()));
        this.posXBox.setValue(String.valueOf(entry.anchorPos().getX()));
        this.posYBox.setValue(String.valueOf(entry.anchorPos().getY()));
        this.posZBox.setValue(String.valueOf(entry.anchorPos().getZ()));
        this.chatSuffixBox.setValue(entry.chatSuffix() == null ? "" : entry.chatSuffix());
    }

    private void setEditMode(MaidRangeMode mode) {
        this.confirmReleaseUuid = null;
        this.editMode = mode;
        this.feedbackMessage = null;
        updateWidgetStates();
    }

    private void adjustRadius(int delta) {
        this.confirmReleaseUuid = null;
        int current = parseIntOrDefault(this.radiusBox.getValue(), MaidRelationData.DEFAULT_RANGE_RADIUS);
        int updated = MaidRelationData.clampRadius(current + delta);
        this.radiusBox.setValue(String.valueOf(updated));
        this.feedbackMessage = null;
    }

    private void fillCurrentPosition() {
        this.confirmReleaseUuid = null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            BlockPos pos = mc.player.blockPosition();
            this.posXBox.setValue(String.valueOf(pos.getX()));
            this.posYBox.setValue(String.valueOf(pos.getY()));
            this.posZBox.setValue(String.valueOf(pos.getZ()));
            this.editDimension = mc.player.level().dimension().location();
            this.feedbackMessage = null;
        }
    }

    private void fillSelectedPosition() {
        this.confirmReleaseUuid = null;
        if (this.hasSelectedPos && this.selectedPos != null && this.selectedDimension != null) {
            this.posXBox.setValue(String.valueOf(this.selectedPos.getX()));
            this.posYBox.setValue(String.valueOf(this.selectedPos.getY()));
            this.posZBox.setValue(String.valueOf(this.selectedPos.getZ()));
            this.editDimension = this.selectedDimension;
            this.feedbackMessage = null;
        }
    }

    private void submitRangeUpdate() {
        this.confirmReleaseUuid = null;
        MaidRosterEntry entry = getSelectedEntry();
        if (entry == null || !entry.isPlayerMaid()) {
            return;
        }

        int radius = MaidRelationData.DEFAULT_RANGE_RADIUS;
        if (this.editMode != MaidRangeMode.NONE) {
            Integer parsedRadius = tryParseInt(this.radiusBox.getValue());
            if (parsedRadius == null
                    || parsedRadius < MaidRelationData.MIN_RANGE_RADIUS
                    || parsedRadius > MaidRelationData.MAX_RANGE_RADIUS) {
                this.feedbackMessage = Component.translatable(
                        "gui.companion_contract.roster.error.invalid_radius",
                        MaidRelationData.MIN_RANGE_RADIUS,
                        MaidRelationData.MAX_RANGE_RADIUS
                );
                this.feedbackColor = 0xFFB71C1C;
                return;
            }
            radius = parsedRadius;
        } else {
            Integer parsedRadius = tryParseInt(this.radiusBox.getValue());
            if (parsedRadius != null) {
                radius = MaidRelationData.clampRadius(parsedRadius);
            }
        }

        BlockPos anchorPos = entry.anchorPos();
        ResourceLocation anchorDim = this.editDimension != null
                ? this.editDimension
                : MaidRelationData.DEFAULT_ANCHOR_DIMENSION;

        if (this.editMode == MaidRangeMode.FIXED_POS) {
            Integer x = tryParseInt(this.posXBox.getValue());
            Integer y = tryParseInt(this.posYBox.getValue());
            Integer z = tryParseInt(this.posZBox.getValue());
            if (x == null || y == null || z == null) {
                this.feedbackMessage = Component.translatable("gui.companion_contract.roster.error.invalid_coords");
                this.feedbackColor = 0xFFB71C1C;
                return;
            }
            anchorPos = new BlockPos(x, y, z);
        }

        this.feedbackMessage = null;
        String chatSuffix = MaidRelationData.sanitizeChatSuffix(this.chatSuffixBox.getValue());
        PacketDistributor.sendToServer(new UpdateMaidRangePayload(
                entry.maidUuid(),
                this.editMode,
                radius,
                anchorPos,
                anchorDim,
                chatSuffix
        ));
    }

    private void updateWidgetStates() {
        boolean rangeView = !this.hudSettingsMode;
        boolean hudView = this.hudSettingsMode;

        boolean canEditRange = rangeView && isEditablePlayerMaidSelected();
        boolean radiusEnabled = canEditRange && this.editMode != MaidRangeMode.NONE;
        boolean coordsEnabled = canEditRange && this.editMode == MaidRangeMode.FIXED_POS;

        this.prevPageBtn.active = this.currentPage > 0;
        this.nextPageBtn.active = this.currentPage < getMaxPage();

        // Range configuration widgets (strictly hidden in HUD settings mode)
        this.modeNoneBtn.visible = rangeView;
        this.modeFollowBtn.visible = rangeView;
        this.modeFixedBtn.visible = rangeView;
        this.modeNoneBtn.active = canEditRange;
        this.modeFollowBtn.active = canEditRange && !isSelfContractSelected();
        this.modeFixedBtn.active = canEditRange;

        this.radiusMinus10Btn.visible = rangeView;
        this.radiusMinus1Btn.visible = rangeView;
        this.radiusPlus1Btn.visible = rangeView;
        this.radiusPlus10Btn.visible = rangeView;
        this.radiusBox.visible = rangeView;
        this.radiusMinus10Btn.active = radiusEnabled;
        this.radiusMinus1Btn.active = radiusEnabled;
        this.radiusPlus1Btn.active = radiusEnabled;
        this.radiusPlus10Btn.active = radiusEnabled;
        this.radiusBox.setEditable(radiusEnabled);
        this.radiusBox.active = radiusEnabled;

        this.posXBox.visible = rangeView;
        this.posYBox.visible = rangeView;
        this.posZBox.visible = rangeView;
        this.posXBox.setEditable(coordsEnabled);
        this.posXBox.active = coordsEnabled;
        this.posYBox.setEditable(coordsEnabled);
        this.posYBox.active = coordsEnabled;
        this.posZBox.setEditable(coordsEnabled);
        this.posZBox.active = coordsEnabled;

        this.chatSuffixBox.visible = rangeView;
        this.chatSuffixBox.setEditable(canEditRange);
        this.chatSuffixBox.active = canEditRange;

        this.voiceToggleBtn.visible = rangeView;
        this.voiceToggleBtn.active = canEditRange;
        MaidRosterEntry selectedEntry = getSelectedEntry();
        boolean voiceOn = selectedEntry == null || !selectedEntry.isPlayerMaid() || selectedEntry.voiceEnabled();
        this.voiceToggleBtn.setMessage(Component.translatable(
                voiceOn ? "gui.companion_contract.voice.btn_on_short" : "gui.companion_contract.voice.btn_off_short"
        ));

        boolean canToggleFriendlyFire = canEditRange && !isSelfContractSelected();
        this.friendlyFireBtn.visible = rangeView;
        this.friendlyFireBtn.active = canToggleFriendlyFire;
        boolean ffProtected = selectedEntry == null || !selectedEntry.isPlayerMaid() || selectedEntry.friendlyFireProtected();
        if (canToggleFriendlyFire) {
            this.friendlyFireBtn.setMessage(Component.translatable(
                    ffProtected
                            ? "gui.companion_contract.friendly_fire.btn_off"
                            : "gui.companion_contract.friendly_fire.btn_on"
            ).withStyle(ffProtected ? ChatFormatting.GREEN : ChatFormatting.RED));
        } else {
            this.friendlyFireBtn.setMessage(Component.translatable(
                    "gui.companion_contract.friendly_fire.btn_off"
            ));
        }

        if (!rangeView) {
            this.radiusBox.setFocused(false);
            this.posXBox.setFocused(false);
            this.posYBox.setFocused(false);
            this.posZBox.setFocused(false);
            this.chatSuffixBox.setFocused(false);
        }

        this.useCurrentPosBtn.visible = rangeView;
        this.useSelectedPosBtn.visible = rangeView;
        this.useCurrentPosBtn.active = coordsEnabled;
        this.useSelectedPosBtn.active = coordsEnabled && this.hasSelectedPos;

        this.applyBtn.visible = rangeView;
        this.applyBtn.active = canEditRange;

        this.viewDiaryBtn.visible = rangeView;
        this.viewDiaryBtn.active = canEditRange;

        this.viewWishBtn.visible = rangeView;
        boolean hasAnyPlayerMaid = hasAnyPlayerMaidInRoster();
        this.viewWishBtn.active = rangeView && (canEditRange || hasAnyPlayerMaid);
        boolean hasPendingWishes = hasPendingWishesForSelectionOrAny();
        this.viewWishBtn.setMessage(hasPendingWishes
                ? Component.literal("★").withStyle(ChatFormatting.GOLD)
                        .append(Component.translatable("gui.companion_contract.roster.view_wish_short")
                                .withStyle(ChatFormatting.RESET))
                : Component.translatable("gui.companion_contract.roster.view_wish_short"));

        this.hudSettingsBtn.visible = rangeView;
        this.hudSettingsBtn.active = rangeView;

        // HUD settings widgets (strictly hidden in range configuration mode)
        this.hudToggleBtn.visible = hudView;
        this.hudToggleBtn.active = hudView;
        this.hudToggleBtn.setMessage(buildHudToggleLabel());

        this.hudScaleBtn.visible = hudView;
        this.hudScaleBtn.active = hudView;
        this.hudScaleBtn.setMessage(buildHudScaleLabel());

        this.hudMoveBtn.visible = hudView;
        this.hudMoveBtn.active = hudView;

        this.hudResetPosBtn.visible = hudView;
        this.hudResetPosBtn.active = hudView;

        this.hudBackBtn.visible = hudView;
        this.hudBackBtn.active = hudView;
    }

    private int getMaxPage() {
        return Math.max(0, (this.allMaids.size() - 1) / PAGE_SIZE);
    }

    private int getReleaseBtnX(int leftPageX) {
        return leftPageX + LEFT_PAGE_W - RELEASE_BTN_W - RELEASE_BTN_RIGHT_MARGIN;
    }

    private int getRemoteBtnX(int leftPageX) {
        return getReleaseBtnX(leftPageX) - REMOTE_BTN_W - REMOTE_BTN_GAP;
    }

    private static boolean hasRemoteBackpackButton(MaidRosterEntry entry) {
        return entry.isPlayerMaid() && entry.online() && entry.canRemoteBackpack();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // Right-click on Voice button cycles Touhou Little Maid sound packs & plays a preview
        if (button == 1
                && this.voiceToggleBtn != null
                && this.voiceToggleBtn.visible
                && this.voiceToggleBtn.active
                && this.voiceToggleBtn.isMouseOver(mouseX, mouseY)) {
            cycleSelectedMaidSoundPack();
            return true;
        }
        if (button == 0) {
            int left = (this.width - BOOK_WIDTH) / 2;
            int top = (this.height - BOOK_HEIGHT) / 2;
            int listLeft = left + LEFT_PAGE_X;
            int listTop = top + LIST_TOP;

            if (!this.allMaids.isEmpty()
                    && mouseX >= listLeft && mouseX < listLeft + LEFT_PAGE_W
                    && mouseY >= listTop && mouseY < listTop + PAGE_SIZE * ROW_HEIGHT) {
                int relY = (int) (mouseY - listTop);
                int row = relY / ROW_HEIGHT;
                int offsetInRow = relY % ROW_HEIGHT;
                int index = this.currentPage * PAGE_SIZE + row;

                if (offsetInRow < CARD_HEIGHT && index >= 0 && index < this.allMaids.size()) {
                    MaidRosterEntry clicked = this.allMaids.get(index);
                    int rowY = listTop + row * ROW_HEIGHT;
                    int relBtnX = getReleaseBtnX(listLeft);
                    int relBtnY = rowY + RELEASE_BTN_Y_OFFSET;

                    // Check inline Release button first (disabled for indirect subordinate maids)
                    if (mouseX >= relBtnX && mouseX < relBtnX + RELEASE_BTN_W
                            && mouseY >= relBtnY && mouseY < relBtnY + RELEASE_BTN_H) {
                        if (!clicked.canRelease()) {
                            return true;
                        }
                        playClickSound();
                        if (clicked.maidUuid().equals(this.confirmReleaseUuid)) {
                            this.confirmReleaseUuid = null;
                            PacketDistributor.sendToServer(
                                    new MasterReleaseMaidPayload(clicked.maidUuid(), clicked.isPlayerMaid())
                            );
                        } else {
                            this.confirmReleaseUuid = clicked.maidUuid();
                        }
                        return true;
                    }

                    // Check inline Ender Pocket remote backpack button
                    if (hasRemoteBackpackButton(clicked)) {
                        int remBtnX = getRemoteBtnX(listLeft);
                        if (mouseX >= remBtnX && mouseX < remBtnX + REMOTE_BTN_W
                                && mouseY >= relBtnY && mouseY < relBtnY + RELEASE_BTN_H) {
                            this.confirmReleaseUuid = null;
                            playClickSound();
                            PacketDistributor.sendToServer(new OpenRemoteMaidInventoryPayload(clicked.maidUuid()));
                            return true;
                        }
                    }

                    // Otherwise select this maid row & cancel any pending release confirm
                    this.confirmReleaseUuid = null;
                    if (!clicked.maidUuid().equals(this.selectedMaidUuid)) {
                        playClickSound();
                        this.selectedMaidUuid = clicked.maidUuid();
                        this.feedbackMessage = null;
                        loadSelectedMaidIntoEditor();
                        updateWidgetStates();
                    }
                    return true;
                }
            }

            // Clicking anywhere else cancels any active inline release confirm
            this.confirmReleaseUuid = null;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int left = (this.width - BOOK_WIDTH) / 2;
        int top = (this.height - BOOK_HEIGHT) / 2;
        int listLeft = left + LEFT_PAGE_X;
        int listTop = top + LIST_TOP;

        if (mouseX >= listLeft && mouseX < listLeft + LEFT_PAGE_W
                && mouseY >= listTop && mouseY < listTop + PAGE_SIZE * ROW_HEIGHT) {
            if (scrollY < 0 && this.currentPage < getMaxPage()) {
                this.currentPage++;
                this.confirmReleaseUuid = null;
                updateWidgetStates();
                return true;
            } else if (scrollY > 0 && this.currentPage > 0) {
                this.currentPage--;
                this.confirmReleaseUuid = null;
                updateWidgetStates();
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(guiGraphics, mouseX, mouseY, partialTick);

        int left = (this.width - BOOK_WIDTH) / 2;
        int top = (this.height - BOOK_HEIGHT) / 2;

        // 1. Open hardcover book background
        guiGraphics.blit(BOOK_TEX, left, top, 0, 0, BOOK_WIDTH, BOOK_HEIGHT, 512, 256);

        // 2. Decorative sepia header rules on both pages
        int leftPageX = left + LEFT_PAGE_X;
        int rightPageX = left + RIGHT_PAGE_X;
        guiGraphics.fill(leftPageX, top + 26, leftPageX + LEFT_PAGE_W, top + 27, 0xFFBC9E78);
        guiGraphics.fill(leftPageX, top + 39, leftPageX + LEFT_PAGE_W, top + 40, 0xFFCBB08C);
        guiGraphics.fill(rightPageX, top + 26, rightPageX + RIGHT_PAGE_W, top + 27, 0xFFBC9E78);

        // 3. Left page maid cards + status dots + inline release buttons
        renderLeftPageCardsBg(guiGraphics, leftPageX, top + LIST_TOP, mouseX, mouseY);
    }

    private void renderLeftPageCardsBg(GuiGraphics guiGraphics, int listLeft, int listTop, int mouseX, int mouseY) {
        int start = this.currentPage * PAGE_SIZE;
        int end = Math.min(this.allMaids.size(), start + PAGE_SIZE);

        for (int i = start; i < end; i++) {
            MaidRosterEntry entry = this.allMaids.get(i);
            int row = i - start;
            int rowY = listTop + row * ROW_HEIGHT;

            boolean selected = entry.maidUuid().equals(this.selectedMaidUuid);
            boolean hovered = mouseX >= listLeft && mouseX < listLeft + LEFT_PAGE_W
                    && mouseY >= rowY && mouseY < rowY + CARD_HEIGHT;

            int borderCol = selected ? 0xFF8E2438 : 0xFFC4A77F;
            int fillCol = selected ? 0xFFE3CAA2 : (hovered ? 0xFFEAD4B1 : 0xFFEDDDC0);

            guiGraphics.fill(listLeft, rowY, listLeft + LEFT_PAGE_W, rowY + CARD_HEIGHT, borderCol);
            guiGraphics.fill(listLeft + 1, rowY + 1, listLeft + LEFT_PAGE_W - 1, rowY + CARD_HEIGHT - 1, fillCol);

            if (selected) {
                guiGraphics.fill(listLeft + 1, rowY + 1, listLeft + 4, rowY + CARD_HEIGHT - 1, 0xFF9E2B3E);
            }

            // Soft divider inside card between Line 1 and Line 2
            guiGraphics.fill(listLeft + 5, rowY + 17, listLeft + LEFT_PAGE_W - 4, rowY + 18, 0xFFD5BC97);

            // Online / loaded indicator dot
            int dotColor = entry.online() ? 0xFF3A9D42 : 0xFF8E7F70;
            guiGraphics.fill(listLeft + 6, rowY + 6, listLeft + 10, rowY + 10, dotColor);

            // Inline Release button background (grayed out & non-interactive for indirect subordinate maids)
            int btnX = getReleaseBtnX(listLeft);
            int btnY = rowY + RELEASE_BTN_Y_OFFSET;
            boolean confirming = entry.canRelease() && entry.maidUuid().equals(this.confirmReleaseUuid);
            boolean btnHover = entry.canRelease()
                    && mouseX >= btnX && mouseX < btnX + RELEASE_BTN_W
                    && mouseY >= btnY && mouseY < btnY + RELEASE_BTN_H;

            int btnBorder;
            int btnFill;
            if (!entry.canRelease()) {
                btnBorder = 0xFFB09E88;
                btnFill = 0xFFD9CBB8;
            } else if (confirming) {
                btnBorder = 0xFF6B121B;
                btnFill = btnHover ? 0xFFD13242 : 0xFFB82936;
            } else {
                btnBorder = 0xFF8C6D4E;
                btnFill = btnHover ? 0xFFE3C89F : 0xFFD6B990;
            }
            guiGraphics.fill(btnX, btnY, btnX + RELEASE_BTN_W, btnY + RELEASE_BTN_H, btnBorder);
            guiGraphics.fill(btnX + 1, btnY + 1, btnX + RELEASE_BTN_W - 1, btnY + RELEASE_BTN_H - 1, btnFill);

            // Optional inline Ender Pocket remote backpack button
            if (hasRemoteBackpackButton(entry)) {
                int remX = getRemoteBtnX(listLeft);
                boolean remHover = mouseX >= remX && mouseX < remX + REMOTE_BTN_W
                        && mouseY >= btnY && mouseY < btnY + RELEASE_BTN_H;
                int remBorder = 0xFF472C70;
                int remFill = remHover ? 0xFF7751B0 : 0xFF5D3A8E;
                guiGraphics.fill(remX, btnY, remX + REMOTE_BTN_W, btnY + RELEASE_BTN_H, remBorder);
                guiGraphics.fill(remX + 1, btnY + 1, remX + REMOTE_BTN_W - 1, btnY + RELEASE_BTN_H - 1, remFill);
            }

            // Row 2 native TLM icons (9x9 heart, plus 9x9 food orb for player maids)
            guiGraphics.blit(SIDE_TEX, listLeft + 5, rowY + 21, 0, 0, 9, 9);
            if (entry.isPlayerMaid()) {
                String hpStr = formatHp(entry);
                int foodIconX = listLeft + 16 + this.font.width(hpStr) + 5;
                if (foodIconX + 34 < listLeft + LEFT_PAGE_W - 26) {
                    guiGraphics.blit(SIDE_TEX, foodIconX, rowY + 21, 18, 0, 9, 9);
                }
            }
        }
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);

        int left = (this.width - BOOK_WIDTH) / 2;
        int top = (this.height - BOOK_HEIGHT) / 2;
        int leftPageX = left + LEFT_PAGE_X;
        int rightPageX = left + RIGHT_PAGE_X;

        renderLeftPageText(guiGraphics, leftPageX, top);
        renderRightPageText(guiGraphics, rightPageX, top);
        renderBookTooltips(guiGraphics, leftPageX, rightPageX, top, mouseX, mouseY);
    }

    private void renderLeftPageText(GuiGraphics guiGraphics, int leftPageX, int top) {
        // Left page title
        Component leftTitle = Component.translatable("gui.companion_contract.roster.book_title");
        guiGraphics.drawString(
                this.font,
                leftTitle,
                leftPageX + (LEFT_PAGE_W - this.font.width(leftTitle)) / 2,
                top + 16,
                INK_DARK,
                false
        );

        // Compact stats summary: Total | TLM | Player
        int playerMaidCount = 0;
        for (MaidRosterEntry entry : this.allMaids) {
            if (entry.isPlayerMaid()) {
                playerMaidCount++;
            }
        }
        int totalCount = this.tlmMaidCount + playerMaidCount;
        Component stats = Component.translatable(
                "gui.companion_contract.roster.stats_compact",
                totalCount, this.tlmMaidCount, playerMaidCount
        );
        String clippedStats = clipText(stats.getString(), LEFT_PAGE_W);
        guiGraphics.drawString(
                this.font,
                clippedStats,
                leftPageX + (LEFT_PAGE_W - this.font.width(clippedStats)) / 2,
                top + 29,
                INK_MID,
                false
        );

        // Maid rows
        int listTop = top + LIST_TOP;
        if (this.allMaids.isEmpty()) {
            Component empty = Component.translatable("gui.companion_contract.roster.empty_all");
            guiGraphics.drawString(
                    this.font,
                    empty,
                    leftPageX + (LEFT_PAGE_W - this.font.width(empty)) / 2,
                    listTop + 66,
                    INK_MUTED,
                    false
            );
        } else {
            int start = this.currentPage * PAGE_SIZE;
            int end = Math.min(this.allMaids.size(), start + PAGE_SIZE);
            for (int i = start; i < end; i++) {
                MaidRosterEntry entry = this.allMaids.get(i);
                int row = i - start;
                int rowY = listTop + row * ROW_HEIGHT;

                // Line 1: [Type] + Name + optional [Bag] + inline [Release]
                boolean isSubordinate = entry.isPlayerMaid() && !entry.directMasterName().isEmpty();
                Component tag;
                int tagColor;
                if (!entry.isPlayerMaid()) {
                    tag = Component.translatable("gui.companion_contract.roster.tag.tlm");
                    tagColor = INK_PLUM;
                } else if (entry.isSelfContract()) {
                    tag = Component.translatable("gui.companion_contract.roster.tag.self_contract");
                    tagColor = INK_SELF_CONTRACT;
                } else if (isSubordinate) {
                    tag = Component.translatable("gui.companion_contract.roster.tag.subordinate");
                    tagColor = INK_SUBORDINATE;
                } else {
                    tag = Component.translatable("gui.companion_contract.roster.tag.player");
                    tagColor = INK_CRIMSON;
                }
                int tagX = leftPageX + 13;
                guiGraphics.drawString(this.font, tag, tagX, rowY + 5, tagColor, false);

                int nameX = tagX + this.font.width(tag) + 2;
                int btnX = getReleaseBtnX(leftPageX);
                boolean showRemote = hasRemoteBackpackButton(entry);
                int buttonsLeftEdge = showRemote ? getRemoteBtnX(leftPageX) : btnX;
                boolean hasWishStar = entry.isPlayerMaid() && entry.pendingWishCount() > 0;
                int starReserve = hasWishStar ? (this.font.width("★") + 2) : 0;
                int maxNameW = Math.max(10, buttonsLeftEdge - nameX - 3 - starReserve);
                String clippedName = clipText(entry.maidName(), maxNameW);
                guiGraphics.drawString(this.font, clippedName, nameX, rowY + 5, INK_DARK, false);
                if (hasWishStar) {
                    guiGraphics.drawString(
                            this.font,
                            "★",
                            nameX + this.font.width(clippedName) + 1,
                            rowY + 5,
                            0xD48B00,
                            false
                    );
                }

                if (showRemote) {
                    int remX = getRemoteBtnX(leftPageX);
                    Component remLabel = Component.translatable("gui.companion_contract.roster.remote_backpack");
                    int remTextX = remX + (REMOTE_BTN_W - this.font.width(remLabel)) / 2;
                    guiGraphics.drawString(this.font, remLabel, remTextX, rowY + RELEASE_BTN_Y_OFFSET + 3, 0xFFF3E8FF, false);
                }

                // Inline Release button label
                boolean confirming = entry.canRelease() && entry.maidUuid().equals(this.confirmReleaseUuid);
                Component btnLabel = Component.translatable(confirming
                        ? "gui.companion_contract.roster.inline_confirm"
                        : "gui.companion_contract.roster.inline_release");
                int btnTextColor = !entry.canRelease() ? INK_DISABLED : (confirming ? 0xFFFFFF : 0x7A1F2B);
                int btnTextX = btnX + (RELEASE_BTN_W - this.font.width(btnLabel)) / 2;
                guiGraphics.drawString(this.font, btnLabel, btnTextX, rowY + RELEASE_BTN_Y_OFFSET + 3, btnTextColor, false);

                // Line 2: HP + Food (if player maid) + compact ♥Lv.X (if space allows) + Distance
                String hpStr = formatHp(entry);
                guiGraphics.drawString(this.font, hpStr, leftPageX + 16, rowY + 22, INK_MID, false);

                int nextX = leftPageX + 16 + this.font.width(hpStr) + 5;
                String distStr = formatDistance(entry).getString();
                int distW = this.font.width(distStr);
                int distX = leftPageX + LEFT_PAGE_W - distW - 4;

                if (entry.isPlayerMaid()) {
                    if (nextX + 34 < leftPageX + LEFT_PAGE_W - 26) {
                        String foodStr = entry.foodLevel() >= 0 ? (entry.foodLevel() + "/20") : "--";
                        guiGraphics.drawString(this.font, foodStr, nextX + 11, rowY + 22, INK_MID, false);
                        nextX += 11 + this.font.width(foodStr) + 5;
                    }
                }

                String favBadge = "♥Lv." + FavorabilityManager.getLevel(entry.favorability());
                int favBadgeW = this.font.width(favBadge);
                if (nextX + favBadgeW + 4 <= distX) {
                    guiGraphics.drawString(this.font, favBadge, nextX, rowY + 22, 0xA83260, false);
                }

                guiGraphics.drawString(this.font, distStr, distX, rowY + 22, INK_MUTED, false);
            }
        }

        // Page counter
        String pageStr = (this.currentPage + 1) + " / " + (getMaxPage() + 1);
        guiGraphics.drawString(
                this.font,
                pageStr,
                leftPageX + (LEFT_PAGE_W - this.font.width(pageStr)) / 2,
                top + 206,
                INK_MID,
                false
        );
    }

    private void renderRightPageText(GuiGraphics guiGraphics, int rx, int top) {
        if (this.hudSettingsMode) {
            renderRightPageHudSettingsText(guiGraphics, rx, top);
            return;
        }

        // Right page title
        Component rightTitle = Component.translatable("gui.companion_contract.roster.range_title");
        guiGraphics.drawString(
                this.font,
                rightTitle,
                rx + (RIGHT_PAGE_W - this.font.width(rightTitle)) / 2,
                top + 16,
                INK_DARK,
                false
        );

        MaidRosterEntry selected = getSelectedEntry();
        boolean canEditRange = isEditablePlayerMaidSelected();

        if (selected == null) {
            Component hint = Component.translatable("gui.companion_contract.roster.select_hint");
            guiGraphics.drawString(this.font, clipText(hint.getString(), RIGHT_PAGE_W), rx, top + 30, INK_MUTED, false);
        } else if (!selected.isPlayerMaid()) {
            Component notice = Component.translatable("gui.companion_contract.roster.player_maid_only");
            guiGraphics.drawString(this.font, clipText(notice.getString(), RIGHT_PAGE_W), rx, top + 30, 0x9A4A1C, false);
        } else {
            Component targetHeader = Component.translatable("gui.companion_contract.roster.editing", selected.maidName());
            guiGraphics.drawString(this.font, clipText(targetHeader.getString(), RIGHT_PAGE_W), rx, top + 30, INK_DARK, false);

            // Highlight active mode button
            Button activeModeBtn = switch (this.editMode) {
                case NONE -> this.modeNoneBtn;
                case FOLLOW_MASTER -> this.modeFollowBtn;
                case FIXED_POS -> this.modeFixedBtn;
            };
            drawSelectionOutline(guiGraphics, activeModeBtn, 0xFFC0394E);
        }

        // Radius label
        int radiusColor = (canEditRange && this.editMode != MaidRangeMode.NONE) ? INK_MID : INK_DISABLED;
        guiGraphics.drawString(
                this.font,
                Component.translatable(
                        "gui.companion_contract.roster.radius_label",
                        MaidRelationData.MIN_RANGE_RADIUS,
                        MaidRelationData.MAX_RANGE_RADIUS
                ),
                rx,
                top + 68,
                radiusColor,
                false
        );

        // Coordinates label & X/Y/Z prefixes
        int coordColor = (canEditRange && this.editMode == MaidRangeMode.FIXED_POS) ? INK_MID : INK_DISABLED;
        guiGraphics.drawString(
                this.font,
                Component.translatable("gui.companion_contract.roster.coords_label"),
                rx,
                top + 104,
                coordColor,
                false
        );
        guiGraphics.drawString(this.font, "X", rx + 1, top + 120, coordColor, false);
        guiGraphics.drawString(this.font, "Y", rx + 58, top + 120, coordColor, false);
        guiGraphics.drawString(this.font, "Z", rx + 115, top + 120, coordColor, false);

        // Dimension readout (shifted up 4px to make room for chat suffix editor)
        String dimStr = this.editDimension != null ? this.editDimension.toString() : "-";
        Component dimLabel = Component.translatable("gui.companion_contract.roster.dimension_label", dimStr);
        guiGraphics.drawString(this.font, clipText(dimLabel.getString(), RIGHT_PAGE_W), rx, top + 158, coordColor, false);

        // Chat suffix label
        int suffixColor = canEditRange ? INK_MID : INK_DISABLED;
        Component suffixLabel = Component.translatable("gui.companion_contract.roster.chat_suffix_label");
        guiGraphics.drawString(this.font, clipText(suffixLabel.getString(), 22), rx, top + 176, suffixColor, false);

        // Inline feedback (validation error or saved notice, safely above top + 201 bottom buttons)
        if (this.feedbackMessage != null) {
            guiGraphics.drawString(
                    this.font,
                    clipText(this.feedbackMessage.getString(), RIGHT_PAGE_W),
                    rx,
                    top + 190,
                    this.feedbackColor,
                    false
            );
        }
    }

    private void renderRightPageHudSettingsText(GuiGraphics guiGraphics, int rx, int top) {
        // Title
        Component title = Component.translatable("gui.companion_contract.hud.title");
        guiGraphics.drawString(
                this.font,
                title,
                rx + (RIGHT_PAGE_W - this.font.width(title)) / 2,
                top + 16,
                INK_DARK,
                false
        );

        // Short description
        Component desc = Component.translatable("gui.companion_contract.hud.desc");
        guiGraphics.drawString(
                this.font,
                clipText(desc.getString(), RIGHT_PAGE_W),
                rx,
                top + 31,
                INK_MUTED,
                false
        );

        // Current position readout
        Component posStatus;
        if (PlayerMaidHudConfig.isCustomPosition()) {
            int pctX = (int) Math.round(PlayerMaidHudConfig.getAnchorXRatio() * 100.0D);
            int pctY = (int) Math.round(PlayerMaidHudConfig.getAnchorYRatio() * 100.0D);
            posStatus = Component.translatable("gui.companion_contract.hud.pos_custom", pctX, pctY);
        } else {
            posStatus = Component.translatable("gui.companion_contract.hud.pos_default");
        }
        guiGraphics.drawString(
                this.font,
                clipText(posStatus.getString(), RIGHT_PAGE_W),
                rx,
                top + 142,
                INK_MID,
                false
        );

        // Inline feedback (e.g. reset done)
        if (this.feedbackMessage != null) {
            guiGraphics.drawString(
                    this.font,
                    clipText(this.feedbackMessage.getString(), RIGHT_PAGE_W),
                    rx,
                    top + 178,
                    this.feedbackColor,
                    false
            );
        }
    }

    private void renderBookTooltips(GuiGraphics guiGraphics, int leftPageX, int rightPageX, int top, int mouseX, int mouseY) {
        // 1. Left list row hover tooltips
        int listTop = top + LIST_TOP;
        if (!this.allMaids.isEmpty()
                && mouseX >= leftPageX && mouseX < leftPageX + LEFT_PAGE_W
                && mouseY >= listTop && mouseY < listTop + PAGE_SIZE * ROW_HEIGHT) {
            int relY = mouseY - listTop;
            int row = relY / ROW_HEIGHT;
            int offsetInRow = relY % ROW_HEIGHT;
            int index = this.currentPage * PAGE_SIZE + row;
            if (offsetInRow < CARD_HEIGHT && index >= 0 && index < this.allMaids.size()) {
                MaidRosterEntry entry = this.allMaids.get(index);
                int rowY = listTop + row * ROW_HEIGHT;
                int btnX = getReleaseBtnX(leftPageX);
                int btnY = rowY + RELEASE_BTN_Y_OFFSET;

                if (mouseX >= btnX && mouseX < btnX + RELEASE_BTN_W
                        && mouseY >= btnY && mouseY < btnY + RELEASE_BTN_H) {
                    Component tip;
                    if (!entry.canRelease()) {
                        tip = Component.translatable(
                                "gui.companion_contract.roster.cannot_release_tooltip",
                                entry.directMasterName()
                        );
                    } else {
                        boolean confirming = entry.maidUuid().equals(this.confirmReleaseUuid);
                        String confirmKey = entry.isSelfContract()
                                ? "gui.companion_contract.roster.release_self_warning"
                                : (entry.isPlayerMaid()
                                ? "gui.companion_contract.roster.release_warning"
                                : "gui.companion_contract.roster.release_tlm_warning");
                        tip = Component.translatable(confirming
                                ? confirmKey
                                : "gui.companion_contract.roster.inline_release_tooltip");
                    }
                    guiGraphics.renderTooltip(this.font, tip, mouseX, mouseY);
                    return;
                }

                if (hasRemoteBackpackButton(entry)) {
                    int remX = getRemoteBtnX(leftPageX);
                    if (mouseX >= remX && mouseX < remX + REMOTE_BTN_W
                            && mouseY >= btnY && mouseY < btnY + RELEASE_BTN_H) {
                        guiGraphics.renderTooltip(
                                this.font,
                                Component.translatable("gui.companion_contract.roster.remote_backpack_tooltip"),
                                mouseX, mouseY
                        );
                        return;
                    }
                }

                List<Component> lines = new ArrayList<>();
                Component typeName = Component.translatable(entry.isSelfContract()
                        ? "gui.companion_contract.roster.type.self_contract"
                        : (entry.isPlayerMaid()
                        ? (entry.directMasterName().isEmpty()
                        ? "gui.companion_contract.roster.type.player"
                        : "gui.companion_contract.roster.type.subordinate")
                        : "gui.companion_contract.roster.type.tlm"));
                lines.add(Component.literal(entry.maidName() + " ").append(typeName));
                if (!entry.directMasterName().isEmpty()) {
                    lines.add(Component.translatable(
                            "gui.companion_contract.roster.tooltip.direct_master",
                            entry.directMasterName()
                    ));
                }

                Component status = Component.translatable(entry.online()
                        ? (entry.isPlayerMaid() ? "gui.companion_contract.roster.online" : "gui.companion_contract.roster.loaded")
                        : (entry.isPlayerMaid() ? "gui.companion_contract.roster.offline" : "gui.companion_contract.roster.unloaded"));
                lines.add(Component.translatable("gui.companion_contract.roster.tooltip.status", status));
                lines.add(Component.translatable("gui.companion_contract.roster.tooltip.health", formatHp(entry)));
                if (entry.isPlayerMaid()) {
                    String food = entry.foodLevel() >= 0 ? (entry.foodLevel() + " / 20") : "--";
                    lines.add(Component.translatable("gui.companion_contract.roster.tooltip.food", food));
                }
                lines.add(Component.translatable("gui.companion_contract.roster.tooltip.distance", formatDistance(entry)));
                int favPoints = entry.favorability();
                lines.add(Component.translatable(
                        "gui.companion_contract.roster.tooltip.favorability",
                        FavorabilityManager.getLevel(favPoints),
                        favPoints,
                        FavorabilityManager.MAX_FAVORABILITY
                ));
                if (entry.isPlayerMaid()) {
                    Component modeText = entry.rangeMode() == MaidRangeMode.NONE
                            ? Component.translatable(entry.rangeMode().getTranslationKey())
                            : Component.translatable("gui.companion_contract.roster.mode_with_radius",
                            Component.translatable(entry.rangeMode().getTranslationKey()),
                            entry.rangeRadius());
                    lines.add(Component.translatable("gui.companion_contract.roster.tooltip.range", modeText));
                    if (entry.pendingWishCount() > 0) {
                        lines.add(Component.translatable(
                                "gui.companion_contract.roster.tooltip.pending_wishes",
                                entry.pendingWishCount()
                        ).withStyle(ChatFormatting.GOLD));
                    }
                }
                guiGraphics.renderComponentTooltip(this.font, lines, mouseX, mouseY);
                return;
            }
        }

        // 2. Right page dimension / chat suffix tooltip or disabled "use selected pos" tooltip (only in range mode)
        if (!this.hudSettingsMode) {
            if (mouseX >= rightPageX && mouseX <= rightPageX + RIGHT_PAGE_W && mouseY >= top + 156 && mouseY <= top + 168) {
                String dimStr = this.editDimension != null ? this.editDimension.toString() : "-";
                guiGraphics.renderTooltip(
                        this.font,
                        Component.translatable("gui.companion_contract.roster.dimension_label", dimStr),
                        mouseX, mouseY
                );
            } else if (this.voiceToggleBtn != null && this.voiceToggleBtn.visible && this.voiceToggleBtn.isHovered()) {
                MaidRosterEntry sel = getSelectedEntry();
                String packId = (sel != null && sel.isPlayerMaid()) ? sel.soundPackId() : "";
                boolean ttsReady = this.serverTtsReady;
                List<Component> tips = new ArrayList<>();
                tips.add(Component.translatable(
                        "gui.companion_contract.voice.tooltip_pack",
                        PlayerMaidVoiceClient.getSoundPackDisplayName(packId)
                ).withStyle(ChatFormatting.GOLD));
                tips.add(Component.translatable(ttsReady
                        ? "gui.companion_contract.voice.tooltip_tts_ready"
                        : "gui.companion_contract.voice.tooltip_tts_fallback")
                        .withStyle(ttsReady ? ChatFormatting.GREEN : ChatFormatting.GRAY));
                tips.add(Component.translatable("gui.companion_contract.voice.tooltip_hint")
                        .withStyle(ChatFormatting.AQUA));
                guiGraphics.renderComponentTooltip(this.font, tips, mouseX, mouseY);
            } else if (this.friendlyFireBtn != null && this.friendlyFireBtn.visible && this.friendlyFireBtn.isHovered()) {
                MaidRosterEntry sel = getSelectedEntry();
                List<Component> tips = new ArrayList<>();
                if (sel == null || !sel.isPlayerMaid() || sel.isSelfContract()) {
                    tips.add(Component.translatable("gui.companion_contract.friendly_fire.tooltip_disabled")
                            .withStyle(ChatFormatting.GRAY));
                } else {
                    boolean ffProtected = sel.friendlyFireProtected();
                    tips.add(Component.translatable(ffProtected
                            ? "gui.companion_contract.friendly_fire.tooltip_protected"
                            : "gui.companion_contract.friendly_fire.tooltip_allowed")
                            .withStyle(ffProtected ? ChatFormatting.GREEN : ChatFormatting.RED));
                    tips.add(Component.translatable("gui.companion_contract.friendly_fire.tooltip_desc")
                            .withStyle(ChatFormatting.GRAY));
                    tips.add(Component.translatable("gui.companion_contract.friendly_fire.tooltip_hint")
                            .withStyle(ChatFormatting.AQUA));
                }
                guiGraphics.renderComponentTooltip(this.font, tips, mouseX, mouseY);
            } else if (mouseX >= rightPageX && mouseX <= rightPageX + 21 && mouseY >= top + 172 && mouseY <= top + 188) {
                guiGraphics.renderTooltip(
                        this.font,
                        Component.translatable("gui.companion_contract.roster.chat_suffix_tooltip"),
                        mouseX, mouseY
                );
            } else if (this.useSelectedPosBtn.isHovered() && isEditablePlayerMaidSelected() && !this.hasSelectedPos) {
                guiGraphics.renderTooltip(
                        this.font,
                        Component.translatable("gui.companion_contract.roster.no_selected_pos_tooltip"),
                        mouseX, mouseY
                );
            }
        }
    }

    private static String formatHp(MaidRosterEntry entry) {
        if (entry.health() < 0.0F || entry.maxHealth() <= 0.0F) {
            return "--";
        }
        return HP_FORMAT.format(entry.health()) + "/" + HP_FORMAT.format(entry.maxHealth());
    }

    private static Component formatDistance(MaidRosterEntry entry) {
        if (entry.isSelfContract()) {
            return Component.translatable("gui.companion_contract.roster.self_distance");
        }
        if (entry.distance() >= 0.0D) {
            return Component.literal(DIST_FORMAT.format(entry.distance()) + "m");
        }
        if (entry.distance() <= MaidRosterEntry.DISTANCE_OTHER_DIMENSION + 0.5D) {
            return Component.translatable("gui.companion_contract.roster.other_dimension");
        }
        return Component.translatable(entry.isPlayerMaid()
                ? "gui.companion_contract.roster.offline"
                : "gui.companion_contract.roster.unloaded");
    }

    private static void drawSelectionOutline(GuiGraphics guiGraphics, Button button, int color) {
        int x1 = button.getX() - 1;
        int y1 = button.getY() - 1;
        int x2 = button.getX() + button.getWidth() + 1;
        int y2 = button.getY() + button.getHeight() + 1;
        guiGraphics.fill(x1, y1, x2, y1 + 2, color);
        guiGraphics.fill(x1, y2 - 2, x2, y2, color);
        guiGraphics.fill(x1, y1, x1 + 2, y2, color);
        guiGraphics.fill(x2 - 2, y1, x2, y2, color);
    }

    private static void playClickSound() {
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F)
        );
    }

    @Nullable
    private static Integer tryParseInt(String text) {
        if (text == null || text.isBlank() || text.equals("-")) {
            return null;
        }
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int parseIntOrDefault(String text, int fallback) {
        Integer val = tryParseInt(text);
        return val != null ? val : fallback;
    }

    private String clipText(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int ellipsisWidth = this.font.width(ellipsis);
        return this.font.plainSubstrByWidth(text, Math.max(0, maxWidth - ellipsisWidth)) + ellipsis;
    }

    private void toggleSelectedMaidFriendlyFire() {
        MaidRosterEntry entry = getSelectedEntry();
        if (entry == null || !entry.isPlayerMaid() || entry.isSelfContract()) {
            return;
        }
        boolean nextProtected = !entry.friendlyFireProtected();
        replaceRosterEntry(entry.withFriendlyFireProtected(nextProtected));
        PacketDistributor.sendToServer(new UpdateMaidFriendlyFirePayload(entry.maidUuid(), nextProtected));
        updateWidgetStates();
    }

    private void toggleSelectedMaidVoice() {
        MaidRosterEntry entry = getSelectedEntry();
        if (entry == null || !entry.isPlayerMaid()) {
            return;
        }
        boolean nextEnabled = !entry.voiceEnabled();
        String packId = entry.soundPackId();
        replaceRosterEntry(entry.withVoiceSettings(nextEnabled, packId));
        PacketDistributor.sendToServer(new UpdateMaidVoicePayload(entry.maidUuid(), nextEnabled, packId));
        updateWidgetStates();
    }

    private void cycleSelectedMaidSoundPack() {
        MaidRosterEntry entry = getSelectedEntry();
        if (entry == null || !entry.isPlayerMaid()) {
            return;
        }
        playClickSound();
        String nextPack = PlayerMaidVoiceClient.cycleNextSoundPackId(entry.soundPackId());
        replaceRosterEntry(entry.withVoiceSettings(entry.voiceEnabled(), nextPack));
        PacketDistributor.sendToServer(new UpdateMaidVoicePayload(entry.maidUuid(), entry.voiceEnabled(), nextPack));
        PlayerMaidVoiceClient.previewSoundPack(nextPack);
        updateWidgetStates();
    }

    private void replaceRosterEntry(MaidRosterEntry updated) {
        for (int i = 0; i < this.allMaids.size(); i++) {
            if (this.allMaids.get(i).maidUuid().equals(updated.maidUuid())) {
                this.allMaids.set(i, updated);
                return;
            }
        }
    }

    private boolean hasAnyPlayerMaidInRoster() {
        for (MaidRosterEntry entry : this.allMaids) {
            if (entry.isPlayerMaid()) {
                return true;
            }
        }
        return false;
    }

    private boolean hasPendingWishesForSelectionOrAny() {
        MaidRosterEntry sel = getSelectedEntry();
        if (sel != null && sel.isPlayerMaid()) {
            return sel.pendingWishCount() > 0;
        }
        for (MaidRosterEntry entry : this.allMaids) {
            if (entry.isPlayerMaid() && entry.pendingWishCount() > 0) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
