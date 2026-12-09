package com.playermaid.client.hud;

import com.mojang.blaze3d.vertex.PoseStack;
import com.playermaid.capability.MaidRangeMode;
import com.playermaid.capability.MaidRelationData;
import com.playermaid.client.gui.PlayerMaidHudEditScreen;
import com.playermaid.network.ClientPacketHandlers;
import com.playermaid.relation.MaidRelationManager;
import com.playermaid.task.PlayerMaidTask;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import org.jetbrains.annotations.Nullable;

import java.text.DecimalFormat;

/**
 * Compact bottom status HUD overlay displayed exclusively for contracted player maids:
 * - Bottom row: current task, master distance & relative 8-way direction (or self-contract), and active range mode.
 * - Top row (2px above): deaths in the last 2 minutes and Dream Cat Crystal live revival chance/timers.
 * <p>
 * Supports client-side enable toggle, 3-step scale presets, fixed default survival-safe baseline
 * ({@code screenH - 83} with zero survival/creative jump), and custom drag-and-drop positioning.
 */
public final class PlayerMaidHudOverlay implements IGuiOverlay {

    private static final DecimalFormat DIST_FORMAT = new DecimalFormat("0.0");

    private static final int BG_COLOR = 0x88241C2A;
    private static final int BORDER_COLOR = 0xAA8B5E83;
    public static final int PADDING_X = 6;
    public static final int BAR_HEIGHT = 13;
    public static final int ROW_GAP = 2;
    public static final int DEFAULT_PRIMARY_TOP_OFFSET = 83;
    public static final int SCREEN_EDGE_MARGIN = 4;

    private static final String[] DIR_ARROWS = {
            "↑", "↗", "→", "↘", "↓", "↙", "←", "↖"
    };

    private static final String[] DIR_KEYS = {
            "hud.companion_contract.dir.front",
            "hud.companion_contract.dir.front_right",
            "hud.companion_contract.dir.right",
            "hud.companion_contract.dir.back_right",
            "hud.companion_contract.dir.back",
            "hud.companion_contract.dir.back_left",
            "hud.companion_contract.dir.left",
            "hud.companion_contract.dir.front_left"
    };

    @Override
    public void render(ForgeGui gui, GuiGraphics guiGraphics, float partialTick, int screenW, int screenH) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null
                || mc.options.hideGui
                || !PlayerMaidHudConfig.isEnabled()
                || mc.screen instanceof PlayerMaidHudEditScreen) {
            return;
        }
        Player player = mc.player;
        MaidRelationData relation = MaidRelationManager.getRelation(player);
        if (!relation.hasMaster()) {
            return;
        }

        Component[] lines = buildLiveLines(player, relation);
        renderHudAt(
                guiGraphics,
                mc.font,
                screenW,
                screenH,
                lines[0],
                lines[1],
                PlayerMaidHudConfig.isCustomPosition(),
                PlayerMaidHudConfig.getAnchorXRatio(),
                PlayerMaidHudConfig.getAnchorYRatio(),
                PlayerMaidHudConfig.getScaleFactor()
        );
    }

    /**
     * Builds the two HUD lines ({@code [0] = primaryLine}, {@code [1] = secondaryLine}) for preview/edit screens.
     * Uses live data for contracted player maids, or realistic sample lines for uncontracted players.
     */
    public static Component[] buildPreviewLines(@Nullable Player player) {
        if (player != null) {
            MaidRelationData relation = MaidRelationManager.getRelation(player);
            if (relation.hasMaster()) {
                return buildLiveLines(player, relation);
            }
        }
        Component separator = createSeparator();

        Component sampleTask = Component.translatable(PlayerMaidTask.ATTACK.getTranslationKey())
                .withStyle(ChatFormatting.GOLD);
        Component sampleContract = Component.translatable("hud.companion_contract.self_contract_value")
                .withStyle(ChatFormatting.AQUA);
        MutableComponent primary = Component.empty()
                .append(Component.translatable("hud.companion_contract.task", sampleTask).withStyle(ChatFormatting.WHITE))
                .append(separator)
                .append(Component.translatable("hud.companion_contract.self_contract", sampleContract).withStyle(ChatFormatting.WHITE))
                .append(separator)
                .append(Component.translatable("hud.companion_contract.range_none").withStyle(ChatFormatting.GRAY));

        Component zeroDeaths = Component.literal("0").withStyle(ChatFormatting.GREEN);
        Component fullChance = Component.literal("100%").withStyle(ChatFormatting.GREEN);
        MutableComponent secondary = Component.empty()
                .append(Component.translatable("hud.companion_contract.recent_deaths", zeroDeaths).withStyle(ChatFormatting.WHITE))
                .append(separator)
                .append(Component.translatable("hud.companion_contract.revive_chance", fullChance).withStyle(ChatFormatting.WHITE));

        return new Component[]{primary, secondary};
    }

    private static Component[] buildLiveLines(Player player, MaidRelationData relation) {
        Component separator = createSeparator();

        MutableComponent primaryLine = Component.empty()
                .append(buildTaskSegment(relation))
                .append(separator)
                .append(buildMasterSegment(player, relation))
                .append(separator)
                .append(buildRangeSegment(player, relation));

        ClientPacketHandlers.MasterStatusSnapshot status = ClientPacketHandlers.getMasterStatus();
        MutableComponent secondaryLine = Component.empty()
                .append(buildRecentDeathsSegment(status))
                .append(separator)
                .append(buildReviveSegment(status));

        return new Component[]{primaryLine, secondaryLine};
    }

    private static Component createSeparator() {
        return Component.literal(" | ").withStyle(ChatFormatting.DARK_PURPLE);
    }

    /**
     * Renders both HUD capsules using {@link PoseStack} scaling and returns the exact clamped
     * screen-space bounding box {@code {boxX, boxY, scaledW, scaledH}} for pixel-exact drag editing.
     */
    public static int[] renderHudAt(
            GuiGraphics guiGraphics,
            Font font,
            int screenW,
            int screenH,
            Component primaryLine,
            Component secondaryLine,
            boolean useCustomPos,
            double xRatio,
            double yRatio,
            float scale
    ) {
        int w1 = font.width(primaryLine) + PADDING_X * 2;
        int w2 = font.width(secondaryLine) + PADDING_X * 2;
        int rawW = Math.max(w1, w2);
        int rawH = BAR_HEIGHT * 2 + ROW_GAP;

        int scaledW = Math.max(1, Math.round(rawW * scale));
        int scaledH = Math.max(1, Math.round(rawH * scale));

        int boxX;
        int boxY;
        if (useCustomPos) {
            boxX = (int) Math.round(xRatio * screenW - scaledW / 2.0D);
            boxY = (int) Math.round(yRatio * screenH - scaledH / 2.0D);
        } else {
            // Fixed survival-safe baseline: at 1.0F scale, primary bar top is strictly screenH - 83.
            // Medium/Small scales align cleanly to the same bottom baseline with zero mode-switch jump.
            int defaultBottomY = screenH - DEFAULT_PRIMARY_TOP_OFFSET + BAR_HEIGHT;
            boxX = (screenW - scaledW) / 2;
            boxY = defaultBottomY - scaledH;
        }

        int maxX = Math.max(SCREEN_EDGE_MARGIN, screenW - scaledW - SCREEN_EDGE_MARGIN);
        int maxY = Math.max(SCREEN_EDGE_MARGIN, screenH - scaledH - SCREEN_EDGE_MARGIN);
        boxX = Mth.clamp(boxX, SCREEN_EDGE_MARGIN, maxX);
        boxY = Mth.clamp(boxY, SCREEN_EDGE_MARGIN, maxY);

        PoseStack pose = guiGraphics.pose();
        pose.pushPose();
        pose.translate(boxX, boxY, 0.0F);
        pose.scale(scale, scale, 1.0F);

        int secondaryLocalX = (rawW - w2) / 2;
        int primaryLocalX = (rawW - w1) / 2;
        drawCapsuleLocal(guiGraphics, font, secondaryLine, secondaryLocalX, 0, w2);
        drawCapsuleLocal(guiGraphics, font, primaryLine, primaryLocalX, BAR_HEIGHT + ROW_GAP, w1);

        pose.popPose();

        return new int[]{boxX, boxY, scaledW, scaledH};
    }

    private static void drawCapsuleLocal(GuiGraphics guiGraphics, Font font, Component line, int x, int y, int panelW) {
        guiGraphics.fill(x + 1, y + 1, x + panelW - 1, y + BAR_HEIGHT - 1, BG_COLOR);
        guiGraphics.fill(x, y, x + panelW, y + 1, BORDER_COLOR);
        guiGraphics.fill(x, y + BAR_HEIGHT - 1, x + panelW, y + BAR_HEIGHT, BORDER_COLOR);
        guiGraphics.fill(x, y + 1, x + 1, y + BAR_HEIGHT - 1, BORDER_COLOR);
        guiGraphics.fill(x + panelW - 1, y + 1, x + panelW, y + BAR_HEIGHT - 1, BORDER_COLOR);

        guiGraphics.drawString(font, line, x + PADDING_X, y + 3, 0xFFFFFF, true);
    }

    private static Component buildRecentDeathsSegment(ClientPacketHandlers.MasterStatusSnapshot status) {
        int deaths = status != null ? Math.max(0, status.recentDeathCount()) : 0;
        ChatFormatting color;
        if (deaths == 0) {
            color = ChatFormatting.GREEN;
        } else if (deaths <= 3) {
            color = ChatFormatting.YELLOW;
        } else {
            color = ChatFormatting.RED;
        }
        Component countStyled = Component.literal(String.valueOf(deaths)).withStyle(color);
        return Component.translatable("hud.companion_contract.recent_deaths", countStyled)
                .withStyle(ChatFormatting.WHITE);
    }

    private static Component buildReviveSegment(ClientPacketHandlers.MasterStatusSnapshot status) {
        if (status == null || !status.hasDreamCatCrystal()) {
            return Component.translatable("hud.companion_contract.revive_unequipped")
                    .withStyle(ChatFormatting.GRAY);
        }
        int chance = Mth.clamp(status.reviveChancePercent(), 0, 100);
        ChatFormatting chanceColor;
        if (chance >= 70) {
            chanceColor = ChatFormatting.GREEN;
        } else if (chance >= 40) {
            chanceColor = ChatFormatting.YELLOW;
        } else {
            chanceColor = ChatFormatting.RED;
        }

        Component pctStyled = Component.literal(chance + "%").withStyle(chanceColor);
        MutableComponent result = Component.translatable("hud.companion_contract.revive_chance", pctStyled)
                .withStyle(ChatFormatting.WHITE);

        if (status.reviveInvulnSeconds() > 0) {
            result.append(Component.literal(" "))
                    .append(Component.translatable("hud.companion_contract.revive_invuln", status.reviveInvulnSeconds())
                            .withStyle(ChatFormatting.GOLD));
        }
        if (status.reviveRecoverSeconds() > 0) {
            result.append(Component.literal(" "))
                    .append(Component.translatable("hud.companion_contract.revive_recover", status.reviveRecoverSeconds())
                            .withStyle(ChatFormatting.GRAY));
        }
        return result;
    }

    private static Component buildTaskSegment(MaidRelationData relation) {
        Component taskName = Component.translatable(relation.task().getTranslationKey())
                .withStyle(ChatFormatting.GOLD);
        return Component.translatable("hud.companion_contract.task", taskName)
                .withStyle(ChatFormatting.WHITE);
    }

    private static Component buildMasterSegment(Player maid, MaidRelationData relation) {
        if (relation.isSelfContract(maid)) {
            Component label = Component.translatable("hud.companion_contract.self_contract_value")
                    .withStyle(ChatFormatting.AQUA);
            return Component.translatable("hud.companion_contract.self_contract", label)
                    .withStyle(ChatFormatting.WHITE);
        }
        ClientPacketHandlers.MasterStatusSnapshot status = ClientPacketHandlers.getMasterStatus();
        if (status == null || !status.online()) {
            return Component.translatable("hud.companion_contract.master_offline")
                    .withStyle(ChatFormatting.GRAY);
        }
        if (!status.sameDimension()) {
            return Component.translatable("hud.companion_contract.master_other_dim")
                    .withStyle(ChatFormatting.LIGHT_PURPLE);
        }

        double dx = status.masterX() - maid.getX();
        double dy = status.masterY() - maid.getY();
        double dz = status.masterZ() - maid.getZ();
        double dist3D = Math.sqrt(dx * dx + dy * dy + dz * dz);
        String distText = DIST_FORMAT.format(dist3D) + "m";

        Component dirComp;
        if (dx * dx + dz * dz < 0.25D) {
            dirComp = Component.translatable("hud.companion_contract.dir.near")
                    .withStyle(ChatFormatting.GREEN);
        } else {
            double targetYaw = Math.toDegrees(Math.atan2(dz, dx)) - 90.0D;
            double relDeg = Mth.wrapDegrees(targetYaw - maid.getYRot());
            double normalized = (relDeg % 360.0D + 360.0D) % 360.0D;
            int sector = ((int) Math.floor((normalized + 22.5D) / 45.0D)) % 8;
            dirComp = Component.literal(DIR_ARROWS[sector])
                    .append(Component.translatable(DIR_KEYS[sector]))
                    .withStyle(ChatFormatting.AQUA);
        }

        Component distStyled = Component.literal(distText).withStyle(ChatFormatting.AQUA);
        return Component.translatable("hud.companion_contract.master_distance", distStyled, dirComp)
                .withStyle(ChatFormatting.WHITE);
    }

    private static Component buildRangeSegment(Player maid, MaidRelationData relation) {
        MaidRangeMode mode = relation.rangeMode();
        if (mode == MaidRangeMode.FIXED_POS) {
            BlockPos pos = relation.anchorPos();
            boolean sameDim = maid.level().dimension().location().equals(relation.anchorDimension());
            if (sameDim) {
                return Component.translatable(
                        "hud.companion_contract.range_fixed",
                        pos.getX(), pos.getY(), pos.getZ(), relation.rangeRadius()
                ).withStyle(ChatFormatting.YELLOW);
            }
            return Component.translatable(
                    "hud.companion_contract.range_fixed_other_dim",
                    pos.getX(), pos.getY(), pos.getZ(), relation.rangeRadius()
            ).withStyle(ChatFormatting.LIGHT_PURPLE);
        }
        if (mode == MaidRangeMode.FOLLOW_MASTER) {
            return Component.translatable("hud.companion_contract.range_follow", relation.rangeRadius())
                    .withStyle(ChatFormatting.GREEN);
        }
        return Component.translatable("hud.companion_contract.range_none")
                .withStyle(ChatFormatting.GRAY);
    }
}
