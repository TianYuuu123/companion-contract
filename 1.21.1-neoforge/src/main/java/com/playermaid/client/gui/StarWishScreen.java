package com.playermaid.client.gui;

import com.playermaid.data.PlayerMaidWishSavedData;
import com.playermaid.data.PlayerMaidWishSavedData.ActiveWish;
import com.playermaid.data.PlayerMaidWishSavedData.WishMemory;
import com.playermaid.network.OpenWishScreenPayload;
import com.playermaid.network.RequestOpenWishPayload;
import com.playermaid.network.WishActionPayload;
import com.playermaid.wish.WishManager;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Eastern shrine wooden-ema & warm-parchment UI for the Star Wish Ema system.
 * Supports:
 * - Maid & Water Mirror Self-Contract views (create wish + searchable gift picker, active list, memories)
 * - Master view ("Maid Wish Book": browse/filter all owned player maids' wishes, fulfill with live inventory check, reply)
 */
public class StarWishScreen extends Screen {

    private static final int PANEL_W = 368;
    private static final int PANEL_H = 248;

    private static final int PICKER_W = 252;
    private static final int PICKER_H = 192;
    private static final int PICKER_COLS = 9;
    private static final int PICKER_ROWS = 5;
    private static final int PICKER_PAGE_SIZE = PICKER_COLS * PICKER_ROWS;
    private static final int PICKER_CELL = 24;

    private static final int MASTER_PAGE_SIZE = 3;
    private static final int MEMORY_PAGE_SIZE = 4;

    // Warm shrine ema & parchment palette
    private static final int WOOD_OUTER = 0xFF4F2E1A;
    private static final int WOOD_MID = 0xFF7D4B2B;
    private static final int WOOD_RIM = 0xFFA87246;
    private static final int CORD_RED = 0xFFA82438;
    private static final int PAPER_BG = 0xFFF2E6CE;
    private static final int PAPER_RULE = 0xFFC8AC84;
    private static final int CARD_BG = 0xFFE8D5B3;
    private static final int CARD_HOVER = 0xFFE2C89D;
    private static final int CARD_BORDER = 0xFFB59469;

    private static final int INK_DARK = 0x3A271A;
    private static final int INK_MID = 0x5E4432;
    private static final int INK_MUTED = 0x866A52;
    private static final int INK_GOLD = 0xA86A00;
    private static final int INK_URGENT = 0xC43218;
    private static final int INK_GREEN = 0x1E7434;
    private static final int INK_AQUA = 0x186A82;

    @Nullable
    private final Screen parentScreen;

    // Server snapshot state
    private int viewMode;
    private boolean canSwitchToMaster;
    private boolean canSwitchToMaid;
    private String headerTargetName = "";
    @Nullable
    private UUID filterMaidUuid;
    private long serverGameTime;
    private long clientSyncMillis;
    private int expireMinutes;
    private boolean expirePenaltyEnabled;
    private List<ActiveWish> activeWishes = new ArrayList<>();
    private List<WishMemory> memories = new ArrayList<>();
    private String feedbackMessage = "";

    // Client UI state
    private int activeTab = 0; // 0 = active, 1 = memories
    private int masterPage = 0;
    private int memoryPage = 0;
    private String selectedGiftItemId = "";
    private int selectedGiftCount = 1;

    // Gift picker modal state
    private boolean giftPickerOpen = false;
    private int pickerPage = 0;
    private final List<PickerEntry> pickerFiltered = new ArrayList<>();

    // Widgets
    private Button backBtn;
    private Button switchViewBtn;
    private Button closeBtn;
    private Button tabActiveBtn;
    private Button tabMemoryBtn;
    private Button clearFilterBtn;

    private EditBox contentBox;
    private Button submitWishBtn;
    private Button pickGiftBtn;
    private Button giftMinusBtn;
    private Button giftPlusBtn;
    private Button giftClearBtn;

    private EditBox replyBox;
    private Button prevPageBtn;
    private Button nextPageBtn;

    private EditBox pickerSearchBox;
    private Button pickerPrevBtn;
    private Button pickerNextBtn;
    private Button pickerCloseBtn;

    private record PickerEntry(Item item, ResourceLocation id, String searchKey, boolean inInventory) {
    }

    public StarWishScreen(OpenWishScreenPayload payload, @Nullable Screen parentScreen) {
        super(Component.translatable("gui.companion_contract.wish.title_default"));
        this.parentScreen = parentScreen;
        applyPayload(payload, false);
    }

    public void refreshData(OpenWishScreenPayload payload) {
        boolean modeChanged = this.viewMode != payload.viewMode();
        applyPayload(payload, true);
        if (modeChanged) {
            this.activeTab = 0;
            this.masterPage = 0;
            this.memoryPage = 0;
            this.giftPickerOpen = false;
        }
        if (this.contentBox != null && payload.feedbackMessage() != null
                && payload.feedbackMessage().equals(Component.translatable("message.companion_contract.wish.feedback.created").getString())) {
            this.contentBox.setValue("");
            this.selectedGiftItemId = "";
            this.selectedGiftCount = 1;
        }
        if (this.backBtn != null) {
            updateWidgetStates();
        }
    }

    private void applyPayload(OpenWishScreenPayload payload, boolean isRefresh) {
        this.viewMode = payload.viewMode();
        this.canSwitchToMaster = payload.canSwitchToMaster();
        this.canSwitchToMaid = payload.canSwitchToMaid();
        this.headerTargetName = payload.headerTargetName() == null ? "" : payload.headerTargetName();
        this.filterMaidUuid = payload.filterMaidUuid();
        this.serverGameTime = payload.serverGameTime();
        this.clientSyncMillis = System.currentTimeMillis();
        this.expireMinutes = payload.expireMinutes();
        this.expirePenaltyEnabled = payload.expirePenaltyEnabled();
        this.activeWishes = new ArrayList<>(payload.activeWishes());
        this.memories = new ArrayList<>(payload.memories());
        if (payload.feedbackMessage() != null && !payload.feedbackMessage().isEmpty()) {
            this.feedbackMessage = payload.feedbackMessage();
        } else if (!isRefresh) {
            this.feedbackMessage = "";
        }

        int maxMasterPage = Math.max(0, (this.activeWishes.size() - 1) / MASTER_PAGE_SIZE);
        if (this.masterPage > maxMasterPage) {
            this.masterPage = maxMasterPage;
        }
        int maxMemPage = Math.max(0, (this.memories.size() - 1) / MEMORY_PAGE_SIZE);
        if (this.memoryPage > maxMemPage) {
            this.memoryPage = maxMemPage;
        }
    }

    private long getEstimatedServerGameTime() {
        long elapsedMs = Math.max(0L, System.currentTimeMillis() - this.clientSyncMillis);
        return this.serverGameTime + (elapsedMs / 50L);
    }

    @Override
    protected void init() {
        super.init();
        int left = (this.width - PANEL_W) / 2;
        int top = (this.height - PANEL_H) / 2;

        String prevContent = this.contentBox != null ? this.contentBox.getValue() : "";
        String prevReply = this.replyBox != null ? this.replyBox.getValue() : "";
        String prevSearch = this.pickerSearchBox != null ? this.pickerSearchBox.getValue() : "";

        // Header controls
        this.backBtn = this.addRenderableWidget(Button.builder(Component.literal("←"), btn -> {
            if (this.parentScreen != null) {
                Minecraft.getInstance().setScreen(this.parentScreen);
            } else {
                this.onClose();
            }
        }).bounds(left + 8, top + 8, 20, 16).build());

        this.switchViewBtn = this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.wish.switch_to_master"),
                btn -> {
                    boolean toMaster = this.viewMode != WishManager.MODE_MASTER;
                    PacketDistributor.sendToServer(new RequestOpenWishPayload(null, toMaster));
                }
        ).bounds(left + PANEL_W - 86, top + 8, 56, 16).build());

        this.closeBtn = this.addRenderableWidget(Button.builder(Component.literal("×"), btn -> this.onClose())
                .bounds(left + PANEL_W - 26, top + 8, 18, 16).build());

        // Maid/Self tabs
        this.tabActiveBtn = this.addRenderableWidget(Button.builder(
                Component.empty(),
                btn -> {
                    this.activeTab = 0;
                    updateWidgetStates();
                }
        ).bounds(left + 10, top + 30, 108, 17).build());

        this.tabMemoryBtn = this.addRenderableWidget(Button.builder(
                Component.empty(),
                btn -> {
                    this.activeTab = 1;
                    updateWidgetStates();
                }
        ).bounds(left + 122, top + 30, 114, 17).build());

        // Master filter reset button
        this.clearFilterBtn = this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.wish.show_all"),
                btn -> PacketDistributor.sendToServer(new RequestOpenWishPayload(null, true))
        ).bounds(left + PANEL_W - 68, top + 30, 58, 16).build());

        // Maid/Self create-wish box
        this.contentBox = this.addRenderableWidget(new EditBox(
                this.font,
                left + 14,
                top + 56,
                274,
                16,
                Component.translatable("gui.companion_contract.wish.input_placeholder_maid")
        ));
        this.contentBox.setMaxLength(PlayerMaidWishSavedData.MAX_CONTENT_LENGTH);
        this.contentBox.setFilter(s -> !s.contains("\r") && !s.contains("\n"));
        this.contentBox.setValue(prevContent);

        this.submitWishBtn = this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.wish.btn_hang"),
                btn -> submitNewWish()
        ).bounds(left + 292, top + 55, 62, 18).build());

        this.pickGiftBtn = this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.wish.btn_pick_gift"),
                btn -> openGiftPicker()
        ).bounds(left + 84, top + 79, 46, 16).build());

        this.giftMinusBtn = this.addRenderableWidget(Button.builder(
                Component.literal("-1"),
                btn -> {
                    if (this.selectedGiftCount > 1) {
                        this.selectedGiftCount--;
                        updateWidgetStates();
                    }
                }
        ).bounds(left + 134, top + 79, 20, 16).build());

        this.giftPlusBtn = this.addRenderableWidget(Button.builder(
                Component.literal("+1"),
                btn -> {
                    if (this.selectedGiftCount < PlayerMaidWishSavedData.MAX_GIFT_COUNT) {
                        this.selectedGiftCount++;
                        updateWidgetStates();
                    }
                }
        ).bounds(left + 184, top + 79, 20, 16).build());

        this.giftClearBtn = this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.wish.btn_clear_gift"),
                btn -> {
                    this.selectedGiftItemId = "";
                    this.selectedGiftCount = 1;
                    updateWidgetStates();
                }
        ).bounds(left + 208, top + 79, 32, 16).build());

        // Master reply box + shared pagination buttons
        this.prevPageBtn = this.addRenderableWidget(Button.builder(Component.literal("<"), btn -> {
            if (this.viewMode == WishManager.MODE_MASTER && this.masterPage > 0) {
                this.masterPage--;
                updateWidgetStates();
            } else if (this.activeTab == 1 && this.memoryPage > 0) {
                this.memoryPage--;
                updateWidgetStates();
            }
        }).bounds(left + 10, top + 201, 20, 18).build());

        this.nextPageBtn = this.addRenderableWidget(Button.builder(Component.literal(">"), btn -> {
            if (this.viewMode == WishManager.MODE_MASTER && this.masterPage < getMaxMasterPage()) {
                this.masterPage++;
                updateWidgetStates();
            } else if (this.activeTab == 1 && this.memoryPage < getMaxMemoryPage()) {
                this.memoryPage++;
                updateWidgetStates();
            }
        }).bounds(left + 58, top + 201, 20, 18).build());

        this.replyBox = this.addRenderableWidget(new EditBox(
                this.font,
                left + 84,
                top + 202,
                272,
                16,
                Component.translatable("gui.companion_contract.wish.reply_placeholder")
        ));
        this.replyBox.setMaxLength(PlayerMaidWishSavedData.MAX_REPLY_LENGTH);
        this.replyBox.setFilter(s -> !s.contains("\r") && !s.contains("\n"));
        this.replyBox.setValue(prevReply);

        // Gift picker modal widgets
        int px = (this.width - PICKER_W) / 2;
        int py = (this.height - PICKER_H) / 2;
        this.pickerSearchBox = this.addRenderableWidget(new EditBox(
                this.font,
                px + 10,
                py + 22,
                PICKER_W - 20,
                16,
                Component.translatable("gui.companion_contract.wish.picker_search")
        ));
        this.pickerSearchBox.setMaxLength(48);
        this.pickerSearchBox.setValue(prevSearch);
        this.pickerSearchBox.setResponder(s -> {
            this.pickerPage = 0;
            rebuildPickerList();
            updateWidgetStates();
        });

        this.pickerPrevBtn = this.addRenderableWidget(Button.builder(Component.literal("<"), btn -> {
            if (this.pickerPage > 0) {
                this.pickerPage--;
                updateWidgetStates();
            }
        }).bounds(px + 10, py + PICKER_H - 24, 24, 16).build());

        this.pickerNextBtn = this.addRenderableWidget(Button.builder(Component.literal(">"), btn -> {
            if (this.pickerPage < getMaxPickerPage()) {
                this.pickerPage++;
                updateWidgetStates();
            }
        }).bounds(px + 86, py + PICKER_H - 24, 24, 16).build());

        this.pickerCloseBtn = this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.wish.picker_close"),
                btn -> {
                    this.giftPickerOpen = false;
                    updateWidgetStates();
                }
        ).bounds(px + PICKER_W - 54, py + PICKER_H - 24, 44, 16).build());

        updateWidgetStates();
    }

    private void openGiftPicker() {
        this.giftPickerOpen = true;
        this.pickerPage = 0;
        this.pickerSearchBox.setValue("");
        rebuildPickerList();
        updateWidgetStates();
        this.setFocused(this.pickerSearchBox);
    }

    private void rebuildPickerList() {
        this.pickerFiltered.clear();
        String query = this.pickerSearchBox == null ? "" : this.pickerSearchBox.getValue().trim().toLowerCase(Locale.ROOT);

        Set<Item> inventoryItems = new LinkedHashSet<>();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            Inventory inv = mc.player.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack s = inv.getItem(i);
                if (!s.isEmpty() && s.getItem() != Items.AIR) {
                    inventoryItems.add(s.getItem());
                }
            }
        }

        List<PickerEntry> fromInv = new ArrayList<>();
        for (Item item : inventoryItems) {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
            String display = item.getDescription().getString();
            String searchKey = (display + " " + id.toString() + " " + id.getPath()).toLowerCase(Locale.ROOT);
            if (!query.isEmpty() && !searchKey.contains(query)) {
                continue;
            }
            fromInv.add(new PickerEntry(item, id, searchKey, true));
        }

        List<PickerEntry> others = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.AIR || inventoryItems.contains(item)) {
                continue;
            }
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
            String display = item.getDescription().getString();
            String searchKey = (display + " " + id.toString() + " " + id.getPath()).toLowerCase(Locale.ROOT);
            if (!query.isEmpty() && !searchKey.contains(query)) {
                continue;
            }
            others.add(new PickerEntry(item, id, searchKey, false));
        }

        others.sort(Comparator
                .comparing((PickerEntry e) -> e.id().getNamespace())
                .thenComparing(e -> e.id().getPath()));

        this.pickerFiltered.addAll(fromInv);
        this.pickerFiltered.addAll(others);

        int maxPage = getMaxPickerPage();
        if (this.pickerPage > maxPage) {
            this.pickerPage = maxPage;
        }
    }

    private void submitNewWish() {
        String content = PlayerMaidWishSavedData.sanitizeText(
                this.contentBox.getValue(),
                PlayerMaidWishSavedData.MAX_CONTENT_LENGTH
        );
        if (content.isEmpty()) {
            this.feedbackMessage = Component.translatable("message.companion_contract.wish.error.empty_content").getString();
            return;
        }
        if (this.activeWishes.size() >= PlayerMaidWishSavedData.MAX_ACTIVE_WISHES_PER_MAID) {
            this.feedbackMessage = Component.translatable("message.companion_contract.wish.error.max_active").getString();
            return;
        }
        PacketDistributor.sendToServer(new WishActionPayload(
                WishActionPayload.ACTION_CREATE,
                WishActionPayload.ZERO_UUID,
                content,
                this.selectedGiftItemId,
                this.selectedGiftItemId.isEmpty() ? 0 : this.selectedGiftCount,
                "",
                null
        ));
    }

    private void updateWidgetStates() {
        boolean picker = this.giftPickerOpen;
        boolean mainVisible = !picker;
        boolean isMaster = this.viewMode == WishManager.MODE_MASTER;
        boolean isMaidOrSelf = !isMaster;
        boolean showCreate = mainVisible && isMaidOrSelf && this.activeTab == 0;
        boolean showMemories = mainVisible && isMaidOrSelf && this.activeTab == 1;

        this.backBtn.visible = mainVisible && this.parentScreen != null;
        this.closeBtn.visible = mainVisible;

        boolean canSwitch = isMaster ? this.canSwitchToMaid : this.canSwitchToMaster;
        this.switchViewBtn.visible = mainVisible && canSwitch;
        this.switchViewBtn.setMessage(Component.translatable(
                isMaster
                        ? "gui.companion_contract.wish.switch_to_maid"
                        : "gui.companion_contract.wish.switch_to_master"
        ));

        this.tabActiveBtn.visible = mainVisible && isMaidOrSelf;
        this.tabActiveBtn.active = this.activeTab != 0;
        this.tabActiveBtn.setMessage(Component.translatable(
                "gui.companion_contract.wish.tab_active",
                this.activeWishes.size(),
                PlayerMaidWishSavedData.MAX_ACTIVE_WISHES_PER_MAID
        ));

        this.tabMemoryBtn.visible = mainVisible && isMaidOrSelf;
        this.tabMemoryBtn.active = this.activeTab != 1;
        this.tabMemoryBtn.setMessage(Component.translatable(
                "gui.companion_contract.wish.tab_memories",
                this.memories.size()
        ));

        this.clearFilterBtn.visible = mainVisible && isMaster && this.filterMaidUuid != null;

        // Create wish controls
        this.contentBox.visible = showCreate;
        this.contentBox.setEditable(showCreate);
        this.contentBox.active = showCreate;
        if (this.viewMode == WishManager.MODE_SELF_CONTRACT) {
            this.contentBox.setHint(Component.translatable("gui.companion_contract.wish.input_placeholder_self")
                    .withStyle(ChatFormatting.GRAY));
        } else {
            this.contentBox.setHint(Component.translatable("gui.companion_contract.wish.input_placeholder_maid")
                    .withStyle(ChatFormatting.GRAY));
        }

        this.submitWishBtn.visible = showCreate;
        this.submitWishBtn.active = showCreate && this.activeWishes.size() < PlayerMaidWishSavedData.MAX_ACTIVE_WISHES_PER_MAID;

        boolean hasGift = !this.selectedGiftItemId.isEmpty();
        this.pickGiftBtn.visible = showCreate;
        this.giftMinusBtn.visible = showCreate;
        this.giftPlusBtn.visible = showCreate;
        this.giftClearBtn.visible = showCreate;
        this.giftMinusBtn.active = showCreate && hasGift && this.selectedGiftCount > 1;
        this.giftPlusBtn.active = showCreate && hasGift && this.selectedGiftCount < PlayerMaidWishSavedData.MAX_GIFT_COUNT;
        this.giftClearBtn.active = showCreate && hasGift;

        // Master reply + pagination
        boolean showPagination = mainVisible && (isMaster || showMemories);
        this.prevPageBtn.visible = showPagination;
        this.nextPageBtn.visible = showPagination;
        if (isMaster) {
            this.prevPageBtn.active = this.masterPage > 0;
            this.nextPageBtn.active = this.masterPage < getMaxMasterPage();
        } else {
            this.prevPageBtn.active = this.memoryPage > 0;
            this.nextPageBtn.active = this.memoryPage < getMaxMemoryPage();
        }

        this.replyBox.visible = mainVisible && isMaster;
        this.replyBox.setEditable(mainVisible && isMaster);
        this.replyBox.active = mainVisible && isMaster;
        this.replyBox.setHint(Component.translatable("gui.companion_contract.wish.reply_placeholder")
                .withStyle(ChatFormatting.GRAY));

        // Gift picker widgets
        this.pickerSearchBox.visible = picker;
        this.pickerSearchBox.setEditable(picker);
        this.pickerSearchBox.active = picker;
        this.pickerSearchBox.setHint(Component.translatable("gui.companion_contract.wish.picker_search")
                .withStyle(ChatFormatting.GRAY));
        this.pickerPrevBtn.visible = picker;
        this.pickerNextBtn.visible = picker;
        this.pickerCloseBtn.visible = picker;
        this.pickerPrevBtn.active = picker && this.pickerPage > 0;
        this.pickerNextBtn.active = picker && this.pickerPage < getMaxPickerPage();

        if (picker) {
            this.contentBox.setFocused(false);
            this.replyBox.setFocused(false);
        } else {
            this.pickerSearchBox.setFocused(false);
        }
    }

    private int getMaxMasterPage() {
        return Math.max(0, (this.activeWishes.size() - 1) / MASTER_PAGE_SIZE);
    }

    private int getMaxMemoryPage() {
        return Math.max(0, (this.memories.size() - 1) / MEMORY_PAGE_SIZE);
    }

    private int getMaxPickerPage() {
        return Math.max(0, (this.pickerFiltered.size() - 1) / PICKER_PAGE_SIZE);
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(guiGraphics, mouseX, mouseY, partialTick);

        int left = (this.width - PANEL_W) / 2;
        int top = (this.height - PANEL_H) / 2;

        drawMainFrame(guiGraphics, left, top);

        if (!this.giftPickerOpen) {
            if (this.viewMode == WishManager.MODE_MASTER) {
                renderMasterContent(guiGraphics, left, top, mouseX, mouseY);
            } else if (this.activeTab == 0) {
                renderMaidActiveContent(guiGraphics, left, top, mouseX, mouseY);
            } else {
                renderMemoriesContent(guiGraphics, left, top);
            }
            if (!this.feedbackMessage.isEmpty()) {
                guiGraphics.drawString(
                        this.font,
                        clipText(this.feedbackMessage, PANEL_W - 24),
                        left + 12,
                        top + PANEL_H - 15,
                        INK_GREEN,
                        false
                );
            }
        } else {
            renderGiftPickerBackdrop(guiGraphics, mouseX, mouseY);
        }
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);

        int left = (this.width - PANEL_W) / 2;
        int top = (this.height - PANEL_H) / 2;

        if (this.giftPickerOpen) {
            renderGiftPickerForeground(guiGraphics, mouseX, mouseY);
        } else {
            renderMainTooltips(guiGraphics, left, top, mouseX, mouseY);
        }
    }

    private void drawMainFrame(GuiGraphics guiGraphics, int left, int top) {
        // Outer cedar ema frame
        guiGraphics.fill(left - 2, top - 2, left + PANEL_W + 2, top + PANEL_H + 2, WOOD_OUTER);
        guiGraphics.fill(left, top, left + PANEL_W, top + PANEL_H, WOOD_MID);
        guiGraphics.fill(left + 2, top + 2, left + PANEL_W - 2, top + PANEL_H - 2, WOOD_RIM);
        // Inner warm parchment
        guiGraphics.fill(left + 5, top + 26, left + PANEL_W - 5, top + PANEL_H - 5, PAPER_BG);
        // Red shrine ribbon divider under header
        guiGraphics.fill(left + 5, top + 25, left + PANEL_W - 5, top + 27, CORD_RED);

        // Header title
        Component titleComp = switch (this.viewMode) {
            case WishManager.MODE_SELF_CONTRACT -> Component.translatable("gui.companion_contract.wish.title_self");
            case WishManager.MODE_MASTER -> this.filterMaidUuid != null && !this.headerTargetName.isEmpty()
                    ? Component.translatable("gui.companion_contract.wish.title_master_filtered", this.headerTargetName)
                    : Component.translatable("gui.companion_contract.wish.title_master");
            default -> Component.translatable(
                    "gui.companion_contract.wish.title_maid",
                    this.headerTargetName.isEmpty() ? "-" : this.headerTargetName
            );
        };
        int titleX = this.parentScreen != null ? left + 34 : left + 12;
        int maxTitleW = PANEL_W - (this.parentScreen != null ? 124 : 102);
        guiGraphics.drawString(this.font, clipText(titleComp.getString(), maxTitleW), titleX, top + 12, 0xFFF9EED8, true);
    }

    private void renderMaidActiveContent(GuiGraphics guiGraphics, int left, int top, int mouseX, int mouseY) {
        // Right of tab bar: expire duration note
        Component durInfo = Component.translatable("gui.companion_contract.wish.expire_note", this.expireMinutes);
        int durW = this.font.width(durInfo);
        guiGraphics.drawString(this.font, durInfo, left + PANEL_W - 12 - durW, top + 34, INK_MUTED, false);

        // Create wish box background
        int boxX = left + 10;
        int boxY = top + 50;
        int boxW = PANEL_W - 20;
        int boxH = 52;
        guiGraphics.fill(boxX, boxY, boxX + boxW, boxY + boxH, CARD_BORDER);
        guiGraphics.fill(boxX + 1, boxY + 1, boxX + boxW - 1, boxY + boxH - 1, 0xFFEFE0C2);

        // Gift row label & slot preview
        Component giftLabel = Component.translatable("gui.companion_contract.wish.gift_label");
        guiGraphics.drawString(this.font, giftLabel, left + 14, top + 83, INK_MID, false);

        int slotX = left + 62;
        int slotY = top + 78;
        guiGraphics.fill(slotX, slotY, slotX + 18, slotY + 18, 0xFF8C6D4E);
        guiGraphics.fill(slotX + 1, slotY + 1, slotX + 17, slotY + 17, 0xFFD9C3A0);
        Item selectedItem = WishManager.resolveGiftItem(this.selectedGiftItemId);
        if (selectedItem != null) {
            guiGraphics.renderFakeItem(new ItemStack(selectedItem), slotX + 1, slotY + 1);
            String qtyStr = "×" + this.selectedGiftCount;
            int qtyX = left + 156 + (26 - this.font.width(qtyStr)) / 2;
            guiGraphics.drawString(this.font, qtyStr, qtyX, top + 83, INK_DARK, false);

            String itemName = clipText(selectedItem.getDescription().getString(), 108);
            guiGraphics.drawString(this.font, itemName, left + 245, top + 83, INK_MID, false);
        } else {
            guiGraphics.drawString(this.font, "--", left + 163, top + 83, INK_MUTED, false);
            Component optHint = Component.translatable("gui.companion_contract.wish.gift_optional_hint");
            guiGraphics.drawString(this.font, clipText(optHint.getString(), 110), left + 245, top + 83, INK_MUTED, false);
        }

        // Active wish cards (up to 3)
        int listTop = top + 107;
        if (this.activeWishes.isEmpty()) {
            Component empty = Component.translatable("gui.companion_contract.wish.empty_maid");
            int ex = left + (PANEL_W - this.font.width(empty)) / 2;
            guiGraphics.drawString(this.font, empty, ex, listTop + 46, INK_MUTED, false);
            return;
        }

        long now = getEstimatedServerGameTime();
        int cardW = PANEL_W - 20;
        int cardH = 38;
        int rowStep = 41;

        for (int i = 0; i < Math.min(3, this.activeWishes.size()); i++) {
            ActiveWish wish = this.activeWishes.get(i);
            int cx = left + 10;
            int cy = listTop + i * rowStep;

            boolean cardHover = mouseX >= cx && mouseX < cx + cardW && mouseY >= cy && mouseY < cy + cardH;
            guiGraphics.fill(cx, cy, cx + cardW, cy + cardH, CARD_BORDER);
            guiGraphics.fill(cx + 1, cy + 1, cx + cardW - 1, cy + cardH - 1, cardHover ? CARD_HOVER : CARD_BG);

            // Action buttons on right of card
            int cancelX = cx + cardW - 40;
            int primaryW = this.viewMode == WishManager.MODE_SELF_CONTRACT ? 48 : 48;
            int primaryX = cancelX - primaryW - 4;
            int btnY = cy + 11;

            boolean canPrimary = true;
            if (this.viewMode == WishManager.MODE_MAID && wish.lastRemindGameTime() >= 0L
                    && (now - wish.lastRemindGameTime()) < WishManager.REMIND_COOLDOWN_TICKS) {
                canPrimary = false;
            }

            drawCardButton(
                    guiGraphics,
                    primaryX, btnY, primaryW, 16,
                    Component.translatable(this.viewMode == WishManager.MODE_SELF_CONTRACT
                            ? "gui.companion_contract.wish.btn_self_complete"
                            : "gui.companion_contract.wish.btn_remind"),
                    canPrimary,
                    mouseX, mouseY,
                    this.viewMode == WishManager.MODE_SELF_CONTRACT ? 0xFF2E7D46 : 0xFF9C6620
            );
            drawCardButton(
                    guiGraphics,
                    cancelX, btnY, 36, 16,
                    Component.translatable("gui.companion_contract.wish.btn_cancel"),
                    true,
                    mouseX, mouseY,
                    0xFF8C463B
            );

            // Line 1: content + countdown
            long remTicks = Math.max(0L, wish.expireGameTime() - now);
            boolean urgent = remTicks < 36000L; // < 30 minutes
            Component timeComp = urgent
                    ? Component.translatable("gui.companion_contract.wish.time_urgent", WishManager.formatDuration(remTicks))
                    : Component.translatable("gui.companion_contract.wish.time_left", WishManager.formatDuration(remTicks));
            int timeW = this.font.width(timeComp);
            int contentAreaRight = primaryX - 6;
            int timeX = contentAreaRight - timeW;
            guiGraphics.drawString(this.font, timeComp, timeX, cy + 5, urgent ? INK_URGENT : INK_MUTED, false);

            String quoted = "“" + wish.content() + "”";
            int maxContentW = Math.max(30, timeX - (cx + 6) - 4);
            guiGraphics.drawString(this.font, clipText(quoted, maxContentW), cx + 6, cy + 5, INK_DARK, false);

            // Line 2: optional gift icon/name + optional master reply
            int line2X = cx + 6;
            int line2Right = primaryX - 6;
            Item giftItem = WishManager.resolveGiftItem(wish.giftItemId());
            if (giftItem != null && wish.giftCount() > 0) {
                guiGraphics.renderFakeItem(new ItemStack(giftItem), line2X, cy + 19);
                String giftStr = giftItem.getDescription().getString() + " ×" + wish.giftCount();
                int maxGiftW = wish.lastMasterReply().isEmpty() ? (line2Right - line2X - 20) : 110;
                String clippedGift = clipText(giftStr, Math.max(24, maxGiftW));
                guiGraphics.drawString(this.font, clippedGift, line2X + 18, cy + 23, INK_GOLD, false);
                line2X += 20 + this.font.width(clippedGift) + 6;
            } else {
                Component textOnly = Component.translatable("gui.companion_contract.wish.text_only");
                guiGraphics.drawString(this.font, textOnly, line2X, cy + 23, INK_MUTED, false);
                line2X += this.font.width(textOnly) + 8;
            }

            if (!wish.lastMasterReply().isEmpty() && line2X + 30 < line2Right) {
                Component replyLabel = Component.translatable("gui.companion_contract.wish.reply_inline", wish.lastMasterReply());
                guiGraphics.drawString(
                        this.font,
                        clipText(replyLabel.getString(), line2Right - line2X),
                        line2X,
                        cy + 23,
                        INK_AQUA,
                        false
                );
            }
        }
    }

    private void renderMemoriesContent(GuiGraphics guiGraphics, int left, int top) {
        int listTop = top + 52;
        if (this.memories.isEmpty()) {
            Component empty = Component.translatable("gui.companion_contract.wish.empty_memories");
            int ex = left + (PANEL_W - this.font.width(empty)) / 2;
            guiGraphics.drawString(this.font, empty, ex, listTop + 58, INK_MUTED, false);
        } else {
            int start = this.memoryPage * MEMORY_PAGE_SIZE;
            int end = Math.min(this.memories.size(), start + MEMORY_PAGE_SIZE);
            int cardW = PANEL_W - 20;
            int cardH = 34;
            int step = 37;

            for (int i = start; i < end; i++) {
                WishMemory mem = this.memories.get(i);
                int row = i - start;
                int cx = left + 10;
                int cy = listTop + row * step;

                guiGraphics.fill(cx, cy, cx + cardW, cy + cardH, CARD_BORDER);
                guiGraphics.fill(cx + 1, cy + 1, cx + cardW - 1, cy + cardH - 1, CARD_BG);

                Component tag = mem.selfContract()
                        ? Component.translatable("gui.companion_contract.wish.memory_self_tag")
                        : Component.translatable("gui.companion_contract.wish.memory_master_tag", mem.masterName());
                int tagW = this.font.width(tag);
                guiGraphics.drawString(this.font, tag, cx + cardW - 6 - tagW, cy + 5, mem.selfContract() ? INK_AQUA : INK_GOLD, false);

                String line1 = "★ “" + mem.content() + "”";
                guiGraphics.drawString(this.font, clipText(line1, cardW - tagW - 18), cx + 6, cy + 5, INK_DARK, false);

                int x2 = cx + 6;
                Item gift = WishManager.resolveGiftItem(mem.giftItemId());
                if (gift != null && mem.giftCount() > 0) {
                    guiGraphics.renderFakeItem(new ItemStack(gift), x2, cy + 16);
                    String gs = gift.getDescription().getString() + " ×" + mem.giftCount();
                    String cg = clipText(gs, 120);
                    guiGraphics.drawString(this.font, cg, x2 + 18, cy + 20, INK_MID, false);
                    x2 += 20 + this.font.width(cg) + 8;
                }
                if (!mem.masterReply().isEmpty()) {
                    Component r = Component.translatable("gui.companion_contract.wish.reply_inline", mem.masterReply());
                    guiGraphics.drawString(this.font, clipText(r.getString(), cx + cardW - 6 - x2), x2, cy + 20, INK_MUTED, false);
                }
            }
        }

        String pageStr = (this.memoryPage + 1) + "/" + (getMaxMemoryPage() + 1);
        guiGraphics.drawString(this.font, pageStr, left + 33 + (22 - this.font.width(pageStr)) / 2, top + 206, INK_MID, false);
    }

    private void renderMasterContent(GuiGraphics guiGraphics, int left, int top, int mouseX, int mouseY) {
        // Status strip
        Component countText = Component.translatable("gui.companion_contract.wish.master_count", this.activeWishes.size());
        guiGraphics.drawString(this.font, countText, left + 12, top + 34, INK_MID, false);

        int listTop = top + 50;
        if (this.activeWishes.isEmpty()) {
            Component empty = Component.translatable("gui.companion_contract.wish.empty_master");
            int ex = left + (PANEL_W - this.font.width(empty)) / 2;
            guiGraphics.drawString(this.font, empty, ex, listTop + 56, INK_MUTED, false);
        } else {
            Minecraft mc = Minecraft.getInstance();
            Inventory inv = mc.player != null ? mc.player.getInventory() : null;
            long now = getEstimatedServerGameTime();

            int start = this.masterPage * MASTER_PAGE_SIZE;
            int end = Math.min(this.activeWishes.size(), start + MASTER_PAGE_SIZE);
            int cardW = PANEL_W - 20;
            int cardH = 46;
            int step = 49;

            for (int i = start; i < end; i++) {
                ActiveWish wish = this.activeWishes.get(i);
                int row = i - start;
                int cx = left + 10;
                int cy = listTop + row * step;

                boolean hover = mouseX >= cx && mouseX < cx + cardW && mouseY >= cy && mouseY < cy + cardH;
                guiGraphics.fill(cx, cy, cx + cardW, cy + cardH, CARD_BORDER);
                guiGraphics.fill(cx + 1, cy + 1, cx + cardW - 1, cy + cardH - 1, hover ? CARD_HOVER : CARD_BG);

                // Action buttons on right
                int btnW = 56;
                int btnX = cx + cardW - btnW - 5;
                int fulfillY = cy + 5;
                int replyY = cy + 25;

                Item giftItem = WishManager.resolveGiftItem(wish.giftItemId());
                int have = (giftItem != null && inv != null) ? WishManager.countItemInInventory(inv, giftItem) : 0;
                boolean canFulfill = giftItem == null || have >= wish.giftCount();

                drawCardButton(
                        guiGraphics,
                        btnX, fulfillY, btnW, 16,
                        Component.translatable("gui.companion_contract.wish.btn_fulfill"),
                        canFulfill,
                        mouseX, mouseY,
                        0xFF2B7A3E
                );
                drawCardButton(
                        guiGraphics,
                        btnX, replyY, btnW, 16,
                        Component.translatable("gui.companion_contract.wish.btn_reply"),
                        true,
                        mouseX, mouseY,
                        0xFF6B5540
                );

                // Line 1: Maid name + countdown
                long remTicks = Math.max(0L, wish.expireGameTime() - now);
                boolean urgent = remTicks < 36000L;
                Component timeComp = urgent
                        ? Component.translatable("gui.companion_contract.wish.time_urgent", WishManager.formatDuration(remTicks))
                        : Component.translatable("gui.companion_contract.wish.time_left", WishManager.formatDuration(remTicks));
                int contentRight = btnX - 6;
                int timeW = this.font.width(timeComp);
                guiGraphics.drawString(this.font, timeComp, contentRight - timeW, cy + 4, urgent ? INK_URGENT : INK_MUTED, false);

                Component ownerComp = Component.translatable("gui.companion_contract.wish.owner_header", wish.maidName());
                guiGraphics.drawString(this.font, clipText(ownerComp.getString(), contentRight - timeW - (cx + 6) - 4),
                        cx + 6, cy + 4, INK_GOLD, false);

                // Line 2: Wish content
                String quoted = "“" + wish.content() + "”";
                guiGraphics.drawString(this.font, clipText(quoted, contentRight - (cx + 6)), cx + 6, cy + 16, INK_DARK, false);

                // Line 3: Gift requirement + inventory readiness OR text-only
                int gx = cx + 6;
                if (giftItem != null && wish.giftCount() > 0) {
                    guiGraphics.renderFakeItem(new ItemStack(giftItem), gx, cy + 27);
                    Component reqComp = Component.translatable(
                            "gui.companion_contract.wish.gift_req",
                            giftItem.getDescription(),
                            wish.giftCount()
                    );
                    Component readyTag = Component.translatable(
                            canFulfill
                                    ? "gui.companion_contract.wish.gift_ready"
                                    : "gui.companion_contract.wish.gift_missing"
                    );
                    int readyW = this.font.width(readyTag);
                    int maxReqW = Math.max(30, contentRight - (gx + 18) - readyW - 6);
                    String clippedReq = clipText(reqComp.getString(), maxReqW);
                    guiGraphics.drawString(this.font, clippedReq, gx + 18, cy + 31, INK_MID, false);
                    guiGraphics.drawString(this.font, readyTag, gx + 18 + this.font.width(clippedReq) + 5, cy + 31,
                            canFulfill ? INK_GREEN : INK_MUTED, false);
                } else {
                    Component textOnly = Component.translatable("gui.companion_contract.wish.text_only");
                    guiGraphics.drawString(this.font, textOnly, gx, cy + 31, INK_MUTED, false);
                }
            }
        }

        // Page counter
        String pageStr = (this.masterPage + 1) + "/" + (getMaxMasterPage() + 1);
        guiGraphics.drawString(this.font, pageStr, left + 33 + (22 - this.font.width(pageStr)) / 2, top + 206, INK_MID, false);
    }

    private void renderGiftPickerBackdrop(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        guiGraphics.fill(0, 0, this.width, this.height, 0x99000000);
        int px = (this.width - PICKER_W) / 2;
        int py = (this.height - PICKER_H) / 2;

        guiGraphics.fill(px - 2, py - 2, px + PICKER_W + 2, py + PICKER_H + 2, WOOD_OUTER);
        guiGraphics.fill(px, py, px + PICKER_W, py + PICKER_H, PAPER_BG);
        guiGraphics.fill(px, py, px + PICKER_W, py + 18, WOOD_MID);

        Component title = Component.translatable("gui.companion_contract.wish.picker_title");
        guiGraphics.drawString(this.font, title, px + 8, py + 5, 0xFFF9EED8, true);

        int gridX = px + (PICKER_W - PICKER_COLS * PICKER_CELL) / 2;
        int gridY = py + 43;
        int start = this.pickerPage * PICKER_PAGE_SIZE;
        int end = Math.min(this.pickerFiltered.size(), start + PICKER_PAGE_SIZE);

        for (int i = start; i < end; i++) {
            int idx = i - start;
            int col = idx % PICKER_COLS;
            int row = idx / PICKER_COLS;
            int sx = gridX + col * PICKER_CELL;
            int sy = gridY + row * PICKER_CELL;
            PickerEntry entry = this.pickerFiltered.get(i);

            boolean hovered = mouseX >= sx && mouseX < sx + PICKER_CELL - 2
                    && mouseY >= sy && mouseY < sy + PICKER_CELL - 2;
            int border = entry.inInventory() ? 0xFFC88A1E : CARD_BORDER;
            int fill = hovered ? 0xFFF7E7C6 : (entry.inInventory() ? 0xFFEDE0BE : CARD_BG);
            guiGraphics.fill(sx, sy, sx + PICKER_CELL - 2, sy + PICKER_CELL - 2, border);
            guiGraphics.fill(sx + 1, sy + 1, sx + PICKER_CELL - 3, sy + PICKER_CELL - 3, fill);
            guiGraphics.renderFakeItem(new ItemStack(entry.item()), sx + 3, sy + 3);
        }

        String pageStr = (this.pickerPage + 1) + "/" + (getMaxPickerPage() + 1);
        guiGraphics.drawString(this.font, pageStr, px + 36 + (48 - this.font.width(pageStr)) / 2, py + PICKER_H - 20, INK_MID, false);
    }

    private void renderGiftPickerForeground(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        int px = (this.width - PICKER_W) / 2;
        int py = (this.height - PICKER_H) / 2;
        int gridX = px + (PICKER_W - PICKER_COLS * PICKER_CELL) / 2;
        int gridY = py + 43;
        int start = this.pickerPage * PICKER_PAGE_SIZE;
        int end = Math.min(this.pickerFiltered.size(), start + PICKER_PAGE_SIZE);

        for (int i = start; i < end; i++) {
            int idx = i - start;
            int col = idx % PICKER_COLS;
            int row = idx / PICKER_COLS;
            int sx = gridX + col * PICKER_CELL;
            int sy = gridY + row * PICKER_CELL;
            if (mouseX >= sx && mouseX < sx + PICKER_CELL - 2
                    && mouseY >= sy && mouseY < sy + PICKER_CELL - 2) {
                PickerEntry entry = this.pickerFiltered.get(i);
                guiGraphics.renderTooltip(this.font, new ItemStack(entry.item()), mouseX, mouseY);
                return;
            }
        }
    }

    private void renderMainTooltips(GuiGraphics guiGraphics, int left, int top, int mouseX, int mouseY) {
        if (this.viewMode != WishManager.MODE_MASTER && this.activeTab == 0) {
            // Selected gift preview slot tooltip
            int slotX = left + 62;
            int slotY = top + 78;
            if (mouseX >= slotX && mouseX < slotX + 18 && mouseY >= slotY && mouseY < slotY + 18) {
                Item item = WishManager.resolveGiftItem(this.selectedGiftItemId);
                if (item != null) {
                    guiGraphics.renderTooltip(this.font, new ItemStack(item), mouseX, mouseY);
                } else {
                    guiGraphics.renderTooltip(
                            this.font,
                            Component.translatable("gui.companion_contract.wish.gift_slot_tooltip"),
                            mouseX, mouseY
                    );
                }
                return;
            }

            // Active cards tooltips (full text / remind cooldown / gift item)
            int listTop = top + 107;
            int cardW = PANEL_W - 20;
            int cardH = 38;
            int rowStep = 41;
            long now = getEstimatedServerGameTime();

            for (int i = 0; i < Math.min(3, this.activeWishes.size()); i++) {
                ActiveWish wish = this.activeWishes.get(i);
                int cx = left + 10;
                int cy = listTop + i * rowStep;
                if (mouseX >= cx && mouseX < cx + cardW && mouseY >= cy && mouseY < cy + cardH) {
                    int cancelX = cx + cardW - 40;
                    int primaryX = cancelX - 52;
                    int btnY = cy + 11;
                    if (this.viewMode == WishManager.MODE_MAID
                            && mouseX >= primaryX && mouseX < primaryX + 48
                            && mouseY >= btnY && mouseY < btnY + 16) {
                        if (wish.lastRemindGameTime() >= 0L
                                && (now - wish.lastRemindGameTime()) < WishManager.REMIND_COOLDOWN_TICKS) {
                            long rem = WishManager.REMIND_COOLDOWN_TICKS - (now - wish.lastRemindGameTime());
                            guiGraphics.renderTooltip(
                                    this.font,
                                    Component.translatable("message.companion_contract.wish.error.remind_cooldown",
                                            WishManager.formatDuration(rem)),
                                    mouseX, mouseY
                            );
                            return;
                        }
                    }
                    if (wish.hasGift() && mouseX >= cx + 6 && mouseX < cx + 24 && mouseY >= cy + 19 && mouseY < cy + 35) {
                        Item g = WishManager.resolveGiftItem(wish.giftItemId());
                        if (g != null) {
                            guiGraphics.renderTooltip(this.font, new ItemStack(g), mouseX, mouseY);
                            return;
                        }
                    }
                }
            }
        }
    }

    private void drawCardButton(
            GuiGraphics guiGraphics,
            int x, int y, int w, int h,
            Component label,
            boolean active,
            int mouseX, int mouseY,
            int baseFill
    ) {
        boolean hovered = active && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        int border = active ? 0xFF3A271A : 0xFF8C7B68;
        int fill = !active ? 0xFFB8A994 : (hovered ? brighten(baseFill) : baseFill);
        guiGraphics.fill(x, y, x + w, y + h, border);
        guiGraphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
        int tx = x + (w - this.font.width(label)) / 2;
        guiGraphics.drawString(this.font, label, tx, y + 4, active ? 0xFFFDF7EA : 0xFF6A5E50, false);
    }

    private static int brighten(int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = Math.min(255, ((argb >>> 16) & 0xFF) + 24);
        int g = Math.min(255, ((argb >>> 8) & 0xFF) + 24);
        int b = Math.min(255, (argb & 0xFF) + 24);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.giftPickerOpen) {
            if (button == 0) {
                int px = (this.width - PICKER_W) / 2;
                int py = (this.height - PICKER_H) / 2;
                int gridX = px + (PICKER_W - PICKER_COLS * PICKER_CELL) / 2;
                int gridY = py + 43;
                int start = this.pickerPage * PICKER_PAGE_SIZE;
                int end = Math.min(this.pickerFiltered.size(), start + PICKER_PAGE_SIZE);
                for (int i = start; i < end; i++) {
                    int idx = i - start;
                    int col = idx % PICKER_COLS;
                    int row = idx / PICKER_COLS;
                    int sx = gridX + col * PICKER_CELL;
                    int sy = gridY + row * PICKER_CELL;
                    if (mouseX >= sx && mouseX < sx + PICKER_CELL - 2
                            && mouseY >= sy && mouseY < sy + PICKER_CELL - 2) {
                        PickerEntry entry = this.pickerFiltered.get(i);
                        playClickSound();
                        this.selectedGiftItemId = entry.id().toString();
                        if (this.selectedGiftCount < 1) {
                            this.selectedGiftCount = 1;
                        }
                        this.giftPickerOpen = false;
                        updateWidgetStates();
                        return true;
                    }
                }
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }

        if (button == 0) {
            int left = (this.width - PANEL_W) / 2;
            int top = (this.height - PANEL_H) / 2;

            // Maid / Self-contract active cards clicks
            if (this.viewMode != WishManager.MODE_MASTER && this.activeTab == 0) {
                // Click gift preview slot -> open gift picker
                int slotX = left + 62;
                int slotY = top + 78;
                if (mouseX >= slotX && mouseX < slotX + 18 && mouseY >= slotY && mouseY < slotY + 18) {
                    playClickSound();
                    openGiftPicker();
                    return true;
                }

                int listTop = top + 107;
                int cardW = PANEL_W - 20;
                int rowStep = 41;
                long now = getEstimatedServerGameTime();

                for (int i = 0; i < Math.min(3, this.activeWishes.size()); i++) {
                    ActiveWish wish = this.activeWishes.get(i);
                    int cx = left + 10;
                    int cy = listTop + i * rowStep;
                    int cancelX = cx + cardW - 40;
                    int primaryX = cancelX - 52;
                    int btnY = cy + 11;

                    if (mouseX >= primaryX && mouseX < primaryX + 48 && mouseY >= btnY && mouseY < btnY + 16) {
                        if (this.viewMode == WishManager.MODE_SELF_CONTRACT) {
                            playClickSound();
                            PacketDistributor.sendToServer(new WishActionPayload(
                                    WishActionPayload.ACTION_FULFILL, wish.wishId(), "", "", 0, "", null
                            ));
                        } else if (wish.lastRemindGameTime() < 0L
                                || (now - wish.lastRemindGameTime()) >= WishManager.REMIND_COOLDOWN_TICKS) {
                            playClickSound();
                            PacketDistributor.sendToServer(new WishActionPayload(
                                    WishActionPayload.ACTION_REMIND, wish.wishId(), "", "", 0, "", null
                            ));
                        }
                        return true;
                    }
                    if (mouseX >= cancelX && mouseX < cancelX + 36 && mouseY >= btnY && mouseY < btnY + 16) {
                        playClickSound();
                        PacketDistributor.sendToServer(new WishActionPayload(
                                WishActionPayload.ACTION_CANCEL, wish.wishId(), "", "", 0, "", null
                        ));
                        return true;
                    }
                }
            }

            // Master view card clicks
            if (this.viewMode == WishManager.MODE_MASTER && !this.activeWishes.isEmpty()) {
                Minecraft mc = Minecraft.getInstance();
                Inventory inv = mc.player != null ? mc.player.getInventory() : null;
                int listTop = top + 50;
                int cardW = PANEL_W - 20;
                int step = 49;
                int start = this.masterPage * MASTER_PAGE_SIZE;
                int end = Math.min(this.activeWishes.size(), start + MASTER_PAGE_SIZE);

                for (int i = start; i < end; i++) {
                    ActiveWish wish = this.activeWishes.get(i);
                    int row = i - start;
                    int cx = left + 10;
                    int cy = listTop + row * step;
                    int btnW = 56;
                    int btnX = cx + cardW - btnW - 5;
                    int fulfillY = cy + 5;
                    int replyY = cy + 25;

                    if (mouseX >= btnX && mouseX < btnX + btnW && mouseY >= fulfillY && mouseY < fulfillY + 16) {
                        Item giftItem = WishManager.resolveGiftItem(wish.giftItemId());
                        int have = (giftItem != null && inv != null) ? WishManager.countItemInInventory(inv, giftItem) : 0;
                        if (giftItem == null || have >= wish.giftCount()) {
                            playClickSound();
                            String reply = this.replyBox.getValue().trim();
                            this.replyBox.setValue("");
                            PacketDistributor.sendToServer(new WishActionPayload(
                                    WishActionPayload.ACTION_FULFILL,
                                    wish.wishId(), "", "", 0, reply, this.filterMaidUuid
                            ));
                        }
                        return true;
                    }
                    if (mouseX >= btnX && mouseX < btnX + btnW && mouseY >= replyY && mouseY < replyY + 16) {
                        playClickSound();
                        String reply = this.replyBox.getValue().trim();
                        if (reply.isEmpty()) {
                            this.feedbackMessage = Component.translatable("message.companion_contract.wish.error.empty_reply").getString();
                        } else {
                            this.replyBox.setValue("");
                            PacketDistributor.sendToServer(new WishActionPayload(
                                    WishActionPayload.ACTION_REPLY,
                                    wish.wishId(), "", "", 0, reply, this.filterMaidUuid
                            ));
                        }
                        return true;
                    }
                }
            }
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (this.giftPickerOpen) {
            if (scrollY < 0 && this.pickerPage < getMaxPickerPage()) {
                this.pickerPage++;
                updateWidgetStates();
                return true;
            }
            if (scrollY > 0 && this.pickerPage > 0) {
                this.pickerPage--;
                updateWidgetStates();
                return true;
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 256 && this.giftPickerOpen) { // ESC closes picker first
            this.giftPickerOpen = false;
            updateWidgetStates();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private String clipText(String text, int maxWidth) {
        if (maxWidth <= 0) {
            return "";
        }
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int ew = this.font.width(ellipsis);
        return this.font.plainSubstrByWidth(text, Math.max(0, maxWidth - ew)) + ellipsis;
    }

    private static void playClickSound() {
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F)
        );
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
