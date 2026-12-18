package com.playermaid.client.gui;

import com.playermaid.PlayerMaidMod;
import com.playermaid.data.PlayerMaidDiarySavedData;
import com.playermaid.data.PlayerMaidDiarySavedData.DiaryEntry;
import com.playermaid.diary.DiaryPresetComposer;
import com.playermaid.network.DiaryActionPayload;
import com.playermaid.network.OpenMaidDiaryPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Hardcover open-book reading UI for the Teatime Diary, sharing the warm parchment aesthetic
 * of {@link MaidRosterScreen}.
 * - Left page: title, live recording status, pinned Today Draft, and paginated diary history.
 * - Right page: scrollable diary content with optional peek easter-egg note, star toggle, and Preset/AI switch.
 */
public class MaidDiaryScreen extends Screen {

    private static final ResourceLocation BOOK_TEX =
            ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "textures/gui/maid_roster_book.png");

    private static final int BOOK_WIDTH = 400;
    private static final int BOOK_HEIGHT = 246;

    // Left page geometry
    private static final int LEFT_PAGE_X = 20;
    private static final int LEFT_PAGE_W = 168;
    private static final int DRAFT_CARD_TOP = 42;
    private static final int DRAFT_CARD_H = 20;
    private static final int LIST_TOP = 66;
    private static final int ROW_HEIGHT = 22;
    private static final int CARD_HEIGHT = 20;
    private static final int PAGE_SIZE = 6;

    // Right page geometry
    private static final int RIGHT_PAGE_X = 211;
    private static final int RIGHT_PAGE_W = 168;
    private static final int BODY_TOP = 44;
    private static final int BODY_HEIGHT = 150;
    private static final int LINE_HEIGHT = 11;

    // Book ink palette (matching MaidRosterScreen)
    private static final int INK_DARK = 0x3B2A1E;
    private static final int INK_MID = 0x5E4534;
    private static final int INK_MUTED = 0x8C6D53;
    private static final int INK_CRIMSON = 0x8E2438;
    private static final int INK_GREEN = 0x266B36;
    private static final int INK_AI = 0x4B3D7A;
    private static final int INK_STAR = 0xC88A16;
    private static final int INK_PEEK = 0x6E3B6E;

    // Punctuation characters that should avoid starting a wrapped line
    private static final String FORBIDDEN_LINE_START = "，。！？、；：）》”’…,.!?;:)]";

    @Nullable
    private final Screen parentScreen;

    private UUID maidUuid;
    private String maidName;
    private boolean peekMode;
    private boolean wearingDiary;
    private boolean useAi;
    private boolean aiAvailable;
    private String todayDraftSummary;
    private List<DiaryEntry> entries = new ArrayList<>();

    private int currentPage = 0;
    private boolean draftSelected = false;
    private long selectedEntryId = -1L;
    private int scrollOffset = 0;
    private int maxScroll = 0;

    private Button prevPageBtn;
    private Button nextPageBtn;
    private Button starBtn;
    private Button aiToggleBtn;
    private Button closeBtn;

    public MaidDiaryScreen(OpenMaidDiaryPayload payload, @Nullable Screen parentScreen) {
        super(Component.translatable("gui.companion_contract.diary.title_self"));
        this.parentScreen = parentScreen;
        applyPayload(payload, false);
    }

    public boolean isForMaid(UUID uuid) {
        return this.maidUuid != null && this.maidUuid.equals(uuid);
    }

    public void refreshData(OpenMaidDiaryPayload payload) {
        applyPayload(payload, true);
        if (this.starBtn != null) {
            updateWidgetStates();
        }
    }

    private void applyPayload(OpenMaidDiaryPayload payload, boolean keepSelection) {
        this.maidUuid = payload.maidUuid();
        this.maidName = payload.maidName();
        this.peekMode = payload.peekMode();
        this.wearingDiary = payload.wearingDiary();
        this.useAi = payload.useAi();
        this.aiAvailable = payload.aiAvailable();
        this.todayDraftSummary = payload.todayDraftSummary();
        this.entries = new ArrayList<>(payload.entries());

        if (!keepSelection) {
            if (this.entries.isEmpty()) {
                this.draftSelected = true;
                this.selectedEntryId = -1L;
            } else {
                this.draftSelected = false;
                this.selectedEntryId = this.entries.get(0).id();
            }
            this.currentPage = 0;
            this.scrollOffset = 0;
        } else if (!this.draftSelected) {
            boolean found = false;
            for (int i = 0; i < this.entries.size(); i++) {
                if (this.entries.get(i).id() == this.selectedEntryId) {
                    found = true;
                    this.currentPage = i / PAGE_SIZE;
                    break;
                }
            }
            if (!found) {
                if (this.entries.isEmpty()) {
                    this.draftSelected = true;
                    this.selectedEntryId = -1L;
                } else {
                    this.selectedEntryId = this.entries.get(0).id();
                    this.currentPage = 0;
                }
                this.scrollOffset = 0;
            }
        }
    }

    @Override
    protected void init() {
        super.init();
        int left = (this.width - BOOK_WIDTH) / 2;
        int top = (this.height - BOOK_HEIGHT) / 2;

        int leftPageX = left + LEFT_PAGE_X;
        int pageBtnY = top + 201;

        this.prevPageBtn = this.addRenderableWidget(Button.builder(Component.literal("<"), btn -> {
            if (this.currentPage > 0) {
                this.currentPage--;
                updateWidgetStates();
            }
        }).bounds(leftPageX, pageBtnY, 24, 18).build());

        this.nextPageBtn = this.addRenderableWidget(Button.builder(Component.literal(">"), btn -> {
            if (this.currentPage < getMaxPage()) {
                this.currentPage++;
                updateWidgetStates();
            }
        }).bounds(leftPageX + LEFT_PAGE_W - 24, pageBtnY, 24, 18).build());

        int rx = left + RIGHT_PAGE_X;
        // 46 + 3 + 78 + 3 + 38 = 168
        this.starBtn = this.addRenderableWidget(Button.builder(
                Component.translatable("gui.companion_contract.diary.star"),
                btn -> {
                    DiaryEntry selected = getSelectedEntry();
                    if (selected != null) {
                        PacketDistributor.sendToServer(new DiaryActionPayload(
                                this.maidUuid,
                                DiaryActionPayload.ACTION_TOGGLE_STAR,
                                selected.id()
                        ));
                    }
                }
        ).bounds(rx, pageBtnY, 46, 18).build());

        this.aiToggleBtn = this.addRenderableWidget(Button.builder(
                buildAiModeLabel(),
                btn -> PacketDistributor.sendToServer(new DiaryActionPayload(
                        this.maidUuid,
                        DiaryActionPayload.ACTION_TOGGLE_AI,
                        0L
                ))
        ).bounds(rx + 49, pageBtnY, 78, 18).build());

        this.closeBtn = this.addRenderableWidget(Button.builder(
                Component.translatable(this.parentScreen != null
                        ? "gui.companion_contract.diary.back"
                        : "gui.companion_contract.diary.close"),
                btn -> onClose()
        ).bounds(rx + 130, pageBtnY, 38, 18).build());

        updateWidgetStates();
    }

    private Component buildAiModeLabel() {
        return Component.translatable(this.useAi
                ? "gui.companion_contract.diary.mode_ai"
                : "gui.companion_contract.diary.mode_preset");
    }

    private void updateWidgetStates() {
        this.prevPageBtn.active = this.currentPage > 0;
        this.nextPageBtn.active = this.currentPage < getMaxPage();

        DiaryEntry selected = getSelectedEntry();
        this.starBtn.active = !this.draftSelected && selected != null;
        if (selected != null && selected.starred()) {
            this.starBtn.setMessage(Component.translatable("gui.companion_contract.diary.starred")
                    .withStyle(ChatFormatting.GOLD));
        } else {
            this.starBtn.setMessage(Component.translatable("gui.companion_contract.diary.star"));
        }

        this.aiToggleBtn.setMessage(buildAiModeLabel());
        this.aiToggleBtn.active = true;
    }

    private int getMaxPage() {
        return Math.max(0, (this.entries.size() - 1) / PAGE_SIZE);
    }

    @Nullable
    private DiaryEntry getSelectedEntry() {
        if (this.draftSelected) {
            return null;
        }
        for (DiaryEntry entry : this.entries) {
            if (entry.id() == this.selectedEntryId) {
                return entry;
            }
        }
        return null;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int left = (this.width - BOOK_WIDTH) / 2;
            int top = (this.height - BOOK_HEIGHT) / 2;
            int listLeft = left + LEFT_PAGE_X;

            // Pinned Today Draft card
            int draftTop = top + DRAFT_CARD_TOP;
            if (mouseX >= listLeft && mouseX < listLeft + LEFT_PAGE_W
                    && mouseY >= draftTop && mouseY < draftTop + DRAFT_CARD_H) {
                if (!this.draftSelected) {
                    playClickSound();
                    this.draftSelected = true;
                    this.scrollOffset = 0;
                    updateWidgetStates();
                }
                return true;
            }

            // Paginated history entries
            int listTop = top + LIST_TOP;
            if (!this.entries.isEmpty()
                    && mouseX >= listLeft && mouseX < listLeft + LEFT_PAGE_W
                    && mouseY >= listTop && mouseY < listTop + PAGE_SIZE * ROW_HEIGHT) {
                int relY = (int) (mouseY - listTop);
                int row = relY / ROW_HEIGHT;
                int offsetInRow = relY % ROW_HEIGHT;
                int index = this.currentPage * PAGE_SIZE + row;
                if (offsetInRow < CARD_HEIGHT && index >= 0 && index < this.entries.size()) {
                    DiaryEntry clicked = this.entries.get(index);
                    if (this.draftSelected || clicked.id() != this.selectedEntryId) {
                        playClickSound();
                        this.draftSelected = false;
                        this.selectedEntryId = clicked.id();
                        this.scrollOffset = 0;
                        updateWidgetStates();
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int left = (this.width - BOOK_WIDTH) / 2;
        int top = (this.height - BOOK_HEIGHT) / 2;
        int listLeft = left + LEFT_PAGE_X;
        int rightLeft = left + RIGHT_PAGE_X;

        if (mouseX >= listLeft && mouseX < listLeft + LEFT_PAGE_W
                && mouseY >= top + LIST_TOP && mouseY < top + LIST_TOP + PAGE_SIZE * ROW_HEIGHT) {
            if (scrollY < 0 && this.currentPage < getMaxPage()) {
                this.currentPage++;
                updateWidgetStates();
                return true;
            } else if (scrollY > 0 && this.currentPage > 0) {
                this.currentPage--;
                updateWidgetStates();
                return true;
            }
        }

        if (mouseX >= rightLeft && mouseX < rightLeft + RIGHT_PAGE_W
                && mouseY >= top + BODY_TOP && mouseY < top + BODY_TOP + BODY_HEIGHT) {
            if (this.maxScroll > 0) {
                int step = (int) Math.round(-scrollY * (LINE_HEIGHT * 2));
                this.scrollOffset = Mth.clamp(this.scrollOffset + step, 0, this.maxScroll);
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

        guiGraphics.blit(BOOK_TEX, left, top, 0, 0, BOOK_WIDTH, BOOK_HEIGHT, 512, 256);

        int leftPageX = left + LEFT_PAGE_X;
        int rightPageX = left + RIGHT_PAGE_X;
        guiGraphics.fill(leftPageX, top + 25, leftPageX + LEFT_PAGE_W, top + 26, 0xFFBC9E78);
        guiGraphics.fill(leftPageX, top + 38, leftPageX + LEFT_PAGE_W, top + 39, 0xFFCBB08C);
        guiGraphics.fill(rightPageX, top + 39, rightPageX + RIGHT_PAGE_W, top + 40, 0xFFBC9E78);

        // Pinned Today Draft card background
        int draftTop = top + DRAFT_CARD_TOP;
        boolean draftHovered = mouseX >= leftPageX && mouseX < leftPageX + LEFT_PAGE_W
                && mouseY >= draftTop && mouseY < draftTop + DRAFT_CARD_H;
        drawCardBg(guiGraphics, leftPageX, draftTop, LEFT_PAGE_W, DRAFT_CARD_H, this.draftSelected, draftHovered, 0xFF3E6A8E);

        // Paginated history entry cards
        int listTop = top + LIST_TOP;
        int start = this.currentPage * PAGE_SIZE;
        int end = Math.min(this.entries.size(), start + PAGE_SIZE);
        for (int i = start; i < end; i++) {
            DiaryEntry entry = this.entries.get(i);
            int row = i - start;
            int rowY = listTop + row * ROW_HEIGHT;
            boolean selected = !this.draftSelected && entry.id() == this.selectedEntryId;
            boolean hovered = mouseX >= leftPageX && mouseX < leftPageX + LEFT_PAGE_W
                    && mouseY >= rowY && mouseY < rowY + CARD_HEIGHT;
            drawCardBg(guiGraphics, leftPageX, rowY, LEFT_PAGE_W, CARD_HEIGHT, selected, hovered, 0xFF9E2B3E);
        }
    }

    private static void drawCardBg(
            GuiGraphics guiGraphics,
            int x,
            int y,
            int w,
            int h,
            boolean selected,
            boolean hovered,
            int accentColor
    ) {
        int borderCol = selected ? accentColor : 0xFFC4A77F;
        int fillCol = selected ? 0xFFE3CAA2 : (hovered ? 0xFFEAD4B1 : 0xFFEDDDC0);
        guiGraphics.fill(x, y, x + w, y + h, borderCol);
        guiGraphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, fillCol);
        if (selected) {
            guiGraphics.fill(x + 1, y + 1, x + 4, y + h - 1, accentColor);
        }
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);

        int left = (this.width - BOOK_WIDTH) / 2;
        int top = (this.height - BOOK_HEIGHT) / 2;
        int leftPageX = left + LEFT_PAGE_X;
        int rightPageX = left + RIGHT_PAGE_X;

        renderLeftPage(guiGraphics, leftPageX, top);
        renderRightPage(guiGraphics, rightPageX, top);
        renderTooltips(guiGraphics, mouseX, mouseY);
    }

    private void renderLeftPage(GuiGraphics guiGraphics, int lx, int top) {
        Component title = this.peekMode
                ? Component.translatable("gui.companion_contract.diary.title_peek", this.maidName)
                : Component.translatable("gui.companion_contract.diary.title_self");
        String clippedTitle = clipText(title.getString(), LEFT_PAGE_W);
        guiGraphics.drawString(
                this.font,
                clippedTitle,
                lx + (LEFT_PAGE_W - this.font.width(clippedTitle)) / 2,
                top + 15,
                this.peekMode ? INK_CRIMSON : INK_DARK,
                false
        );

        Component status = Component.translatable(this.wearingDiary
                ? "gui.companion_contract.diary.status_recording"
                : "gui.companion_contract.diary.status_paused");
        String clippedStatus = clipText(status.getString(), LEFT_PAGE_W);
        guiGraphics.drawString(
                this.font,
                clippedStatus,
                lx + (LEFT_PAGE_W - this.font.width(clippedStatus)) / 2,
                top + 28,
                this.wearingDiary ? INK_GREEN : INK_MUTED,
                false
        );

        // Pinned Today Draft label
        Component draftLabel = Component.translatable("gui.companion_contract.diary.today_draft");
        guiGraphics.drawString(this.font, clipText(draftLabel.getString(), LEFT_PAGE_W - 12), lx + 7, top + DRAFT_CARD_TOP + 6, INK_DARK, false);

        // History list
        int listTop = top + LIST_TOP;
        if (this.entries.isEmpty()) {
            Component empty = Component.translatable("gui.companion_contract.diary.empty");
            List<FormattedCharSequence> wrapped = this.font.split(empty, LEFT_PAGE_W - 8);
            int ey = listTop + 34;
            for (FormattedCharSequence line : wrapped) {
                guiGraphics.drawString(
                        this.font,
                        line,
                        lx + (LEFT_PAGE_W - this.font.width(line)) / 2,
                        ey,
                        INK_MUTED,
                        false
                );
                ey += 11;
            }
        } else {
            int start = this.currentPage * PAGE_SIZE;
            int end = Math.min(this.entries.size(), start + PAGE_SIZE);
            for (int i = start; i < end; i++) {
                DiaryEntry entry = this.entries.get(i);
                int row = i - start;
                int rowY = listTop + row * ROW_HEIGHT;

                int rightCursor = lx + LEFT_PAGE_W - 5;
                if (entry.aiGenerated()) {
                    String aiTag = "[AI]";
                    int w = this.font.width(aiTag);
                    rightCursor -= w;
                    guiGraphics.drawString(this.font, aiTag, rightCursor, rowY + 6, INK_AI, false);
                    rightCursor -= 3;
                }
                if (entry.starred()) {
                    String star = "★";
                    int w = this.font.width(star);
                    rightCursor -= w;
                    guiGraphics.drawString(this.font, star, rightCursor, rowY + 6, INK_STAR, false);
                    rightCursor -= 3;
                }

                Component weatherShort = Component.translatable("gui.companion_contract.diary.weather." + entry.weatherKey());
                Component rowText = Component.translatable("gui.companion_contract.diary.day_row", entry.gameDay(), weatherShort);
                int maxLeftW = Math.max(20, rightCursor - (lx + 7));
                guiGraphics.drawString(this.font, clipText(rowText.getString(), maxLeftW), lx + 7, rowY + 6, INK_DARK, false);
            }
        }

        // Page counter
        String pageStr = (this.currentPage + 1) + " / " + (getMaxPage() + 1);
        guiGraphics.drawString(
                this.font,
                pageStr,
                lx + (LEFT_PAGE_W - this.font.width(pageStr)) / 2,
                top + 206,
                INK_MID,
                false
        );
    }

    private void renderRightPage(GuiGraphics guiGraphics, int rx, int top) {
        HolderLookup.Provider registries = Minecraft.getInstance().level != null
                ? Minecraft.getInstance().level.registryAccess()
                : null;

        List<RenderedLine> lines = new ArrayList<>();
        int textWidth = RIGHT_PAGE_W - 8;

        if (this.draftSelected || getSelectedEntry() == null) {
            Component title = Component.translatable("gui.companion_contract.diary.today_draft");
            guiGraphics.drawString(
                    this.font,
                    clipText(title.getString(), RIGHT_PAGE_W),
                    rx + (RIGHT_PAGE_W - Math.min(RIGHT_PAGE_W, this.font.width(title))) / 2,
                    top + 15,
                    INK_DARK,
                    false
            );
            Component sub = Component.translatable("gui.companion_contract.diary.draft_subtitle");
            String subStr = clipText(sub.getString(), RIGHT_PAGE_W);
            guiGraphics.drawString(
                    this.font,
                    subStr,
                    rx + (RIGHT_PAGE_W - this.font.width(subStr)) / 2,
                    top + 28,
                    INK_MUTED,
                    false
            );

            Component draftComp = DiaryPresetComposer.deserializeComponent(this.todayDraftSummary, registries);
            appendWrapped(lines, draftComp, textWidth, INK_DARK);
        } else {
            DiaryEntry entry = getSelectedEntry();
            Component weatherComp = Component.translatable("gui.companion_contract.diary.weather." + entry.weatherKey());
            Component biomeComp = entry.biomeName().isEmpty()
                    ? Component.translatable("diary.companion_contract.biome.unknown")
                    : PlayerMaidDiarySavedData.decodeComponent(entry.biomeName());
            Component headLine = Component.translatable(
                    "gui.companion_contract.diary.entry_header",
                    entry.gameDay(),
                    weatherComp,
                    biomeComp
            );
            String clippedHead = clipText(headLine.getString(), RIGHT_PAGE_W);
            guiGraphics.drawString(
                    this.font,
                    clippedHead,
                    rx + (RIGHT_PAGE_W - this.font.width(clippedHead)) / 2,
                    top + 15,
                    INK_DARK,
                    false
            );

            Component metaComp = entry.selfContract()
                    ? Component.translatable("gui.companion_contract.diary.entry_meta_self", entry.favLevel())
                    : Component.translatable("gui.companion_contract.diary.entry_meta", entry.favLevel());
            if (entry.aiGenerated()) {
                metaComp = metaComp.copy().append(" · ").append(Component.translatable("gui.companion_contract.diary.ai_badge"));
            }
            String clippedMeta = clipText(metaComp.getString(), RIGHT_PAGE_W);
            guiGraphics.drawString(
                    this.font,
                    clippedMeta,
                    rx + (RIGHT_PAGE_W - this.font.width(clippedMeta)) / 2,
                    top + 28,
                    entry.aiGenerated() ? INK_AI : INK_MID,
                    false
            );

            Component bodyComp = DiaryPresetComposer.deserializeComponent(entry.content(), registries);
            appendWrapped(lines, bodyComp, textWidth, INK_DARK);

            if (!entry.peekLine().isEmpty()) {
                lines.add(new RenderedLine(FormattedCharSequence.EMPTY, INK_PEEK));
                Component peekComp = DiaryPresetComposer.deserializeComponent(entry.peekLine(), registries)
                        .copy().withStyle(ChatFormatting.ITALIC);
                appendWrapped(lines, peekComp, textWidth, INK_PEEK);
            }
        }

        int contentHeight = lines.size() * LINE_HEIGHT;
        this.maxScroll = Math.max(0, contentHeight - BODY_HEIGHT);
        this.scrollOffset = Mth.clamp(this.scrollOffset, 0, this.maxScroll);

        int clipLeft = rx;
        int clipTop = top + BODY_TOP;
        int clipRight = rx + RIGHT_PAGE_W;
        int clipBottom = clipTop + BODY_HEIGHT;

        guiGraphics.enableScissor(clipLeft, clipTop, clipRight, clipBottom);
        int drawY = clipTop - this.scrollOffset;
        for (RenderedLine line : lines) {
            if (drawY + LINE_HEIGHT >= clipTop && drawY <= clipBottom) {
                guiGraphics.drawString(this.font, line.seq(), rx + 2, drawY, line.color(), false);
            }
            drawY += LINE_HEIGHT;
        }
        guiGraphics.disableScissor();

        // Subtle parchment scrollbar when content overflows
        if (this.maxScroll > 0) {
            int barX = rx + RIGHT_PAGE_W - 4;
            guiGraphics.fill(barX, clipTop, barX + 3, clipBottom, 0x448C6D53);
            int thumbH = Math.max(18, (int) ((double) BODY_HEIGHT * BODY_HEIGHT / Math.max(1, contentHeight)));
            int thumbY = clipTop + (int) ((double) this.scrollOffset / this.maxScroll * (BODY_HEIGHT - thumbH));
            guiGraphics.fill(barX, thumbY, barX + 3, thumbY + thumbH, 0xCC8E2438);
        }
    }

    private void renderTooltips(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        if (this.aiToggleBtn.isHovered()) {
            List<Component> tips = new ArrayList<>();
            tips.add(Component.translatable(this.useAi
                    ? "gui.companion_contract.diary.ai_tip_on"
                    : "gui.companion_contract.diary.ai_tip_off"));
            if (!this.aiAvailable) {
                tips.add(Component.translatable("gui.companion_contract.diary.ai_tip_unconfigured")
                        .withStyle(ChatFormatting.YELLOW));
            }
            guiGraphics.renderComponentTooltip(this.font, tips, mouseX, mouseY);
        } else if (this.starBtn.isHovered() && this.starBtn.active) {
            guiGraphics.renderTooltip(
                    this.font,
                    Component.translatable("gui.companion_contract.diary.star_tooltip"),
                    mouseX,
                    mouseY
            );
        }
    }

    private void appendWrapped(List<RenderedLine> out, Component comp, int maxWidth, int color) {
        String text = comp.getString();
        Style style = comp.getStyle();
        String[] paragraphs = text.split("\n", -1);
        for (String para : paragraphs) {
            if (para.isEmpty()) {
                out.add(new RenderedLine(FormattedCharSequence.EMPTY, color));
            } else {
                wrapParagraphCjk(out, para, style, maxWidth, color);
            }
        }
    }

    private void wrapParagraphCjk(List<RenderedLine> out, String para, Style style, int maxWidth, int color) {
        List<String> tokens = tokenizeForWrap(para);
        StringBuilder current = new StringBuilder();

        for (String token : tokens) {
            if (isWhitespaceToken(token)) {
                if (current.isEmpty()) {
                    continue;
                }
                if (measureStyledWidth(current + token, style) <= maxWidth) {
                    current.append(token);
                } else {
                    flushWrappedLine(out, current, style, color);
                }
                continue;
            }

            String candidate = current + token;
            if (measureStyledWidth(candidate, style) <= maxWidth) {
                current.append(token);
                continue;
            }

            // Mild CJK line-start punctuation avoidance
            if (!current.isEmpty() && isForbiddenLineStart(token)) {
                if (measureStyledWidth(candidate, style) <= maxWidth + 4) {
                    current.append(token);
                    continue;
                }
                trimTrailingSpaces(current);
                int cpCount = current.codePointCount(0, current.length());
                if (cpCount >= 2) {
                    int lastStart = current.offsetByCodePoints(current.length(), -1);
                    String lastChar = current.substring(lastStart);
                    if (!isWhitespaceToken(lastChar) && !isForbiddenLineStart(lastChar)) {
                        current.delete(lastStart, current.length());
                        flushWrappedLine(out, current, style, color);
                        current.append(lastChar).append(token);
                        continue;
                    }
                }
                flushWrappedLine(out, current, style, color);
                current.append(token);
                continue;
            }

            if (!current.isEmpty()) {
                flushWrappedLine(out, current, style, color);
            }

            if (measureStyledWidth(token, style) <= maxWidth) {
                current.append(token);
            } else {
                // Single ASCII/number token exceeds maxWidth: hard-split by code point
                int i = 0;
                while (i < token.length()) {
                    int cp = token.codePointAt(i);
                    int len = Character.charCount(cp);
                    String ch = token.substring(i, i + len);
                    if (!current.isEmpty() && measureStyledWidth(current + ch, style) > maxWidth) {
                        flushWrappedLine(out, current, style, color);
                    }
                    current.append(ch);
                    i += len;
                }
            }
        }

        if (!current.isEmpty()) {
            flushWrappedLine(out, current, style, color);
        }
    }

    private void flushWrappedLine(List<RenderedLine> out, StringBuilder current, Style style, int color) {
        trimTrailingSpaces(current);
        String lineStr = current.toString();
        current.setLength(0);
        if (lineStr.isEmpty()) {
            out.add(new RenderedLine(FormattedCharSequence.EMPTY, color));
        } else {
            out.add(new RenderedLine(Component.literal(lineStr).withStyle(style).getVisualOrderText(), color));
        }
    }

    private int measureStyledWidth(String text, Style style) {
        return this.font.width(Component.literal(text).withStyle(style));
    }

    private static List<String> tokenizeForWrap(String text) {
        List<String> tokens = new ArrayList<>();
        int i = 0;
        int len = text.length();
        while (i < len) {
            int cp = text.codePointAt(i);
            int charLen = Character.charCount(cp);
            if (cp == ' ' || cp == '\t') {
                tokens.add(text.substring(i, i + charLen));
                i += charLen;
            } else if (isAsciiWordCodePoint(cp)) {
                int start = i;
                i += charLen;
                while (i < len) {
                    int nextCp = text.codePointAt(i);
                    if (!isAsciiWordCodePoint(nextCp)) {
                        break;
                    }
                    i += Character.charCount(nextCp);
                }
                tokens.add(text.substring(start, i));
            } else {
                tokens.add(text.substring(i, i + charLen));
                i += charLen;
            }
        }
        return tokens;
    }

    private static boolean isAsciiWordCodePoint(int cp) {
        return (cp >= 'A' && cp <= 'Z')
                || (cp >= 'a' && cp <= 'z')
                || (cp >= '0' && cp <= '9')
                || cp == '.'
                || cp == '_'
                || cp == '\'';
    }

    private static boolean isWhitespaceToken(String token) {
        return token.equals(" ") || token.equals("\t");
    }

    private static boolean isForbiddenLineStart(String token) {
        return token.length() == 1 && FORBIDDEN_LINE_START.indexOf(token.charAt(0)) >= 0;
    }

    private static void trimTrailingSpaces(StringBuilder sb) {
        while (!sb.isEmpty()) {
            char last = sb.charAt(sb.length() - 1);
            if (last == ' ' || last == '\t') {
                sb.deleteCharAt(sb.length() - 1);
            } else {
                break;
            }
        }
    }

    private record RenderedLine(FormattedCharSequence seq, int color) {
    }

    private String clipText(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int ellipsisWidth = this.font.width(ellipsis);
        return this.font.plainSubstrByWidth(text, Math.max(0, maxWidth - ellipsisWidth)) + ellipsis;
    }

    private static void playClickSound() {
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F)
        );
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
