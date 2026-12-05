package com.playermaid.client.hud;

import com.playermaid.attachment.MaidRangeMode;
import com.playermaid.attachment.MaidRelationData;
import com.playermaid.network.ClientPacketHandlers;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

import java.text.DecimalFormat;

/**
 * Compact bottom status HUD overlay displayed exclusively for contracted player maids:
 * - Bottom row: current task, master distance & relative 8-way direction, and active range mode.
 * - Top row (2px above): deaths in the last 2 minutes and Dream Cat Crystal live revival chance/timers.
 */
public final class PlayerMaidHudOverlay implements LayeredDraw.Layer {

    private static final DecimalFormat DIST_FORMAT = new DecimalFormat("0.0");

    private static final int BG_COLOR = 0x88241C2A;
    private static final int BORDER_COLOR = 0xAA8B5E83;
    private static final int PADDING_X = 6;
    private static final int BAR_HEIGHT = 13;
    private static final int ROW_GAP = 2;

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
    public void render(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) {
            return;
        }
        Player player = mc.player;
        MaidRelationData relation = MaidRelationManager.getRelation(player);
        if (!relation.hasMaster()) {
            return;
        }

        Component separator = Component.literal(" | ").withStyle(ChatFormatting.DARK_PURPLE);

        // Row 1 (primary bottom bar): Task | Master | Range
        MutableComponent primaryLine = Component.empty()
                .append(buildTaskSegment(relation))
                .append(separator)
                .append(buildMasterSegment(player))
                .append(separator)
                .append(buildRangeSegment(player, relation));

        // Row 2 (directly above): Recent 2m Deaths | Revive Chance
        ClientPacketHandlers.MasterStatusSnapshot status = ClientPacketHandlers.getMasterStatus();
        MutableComponent secondaryLine = Component.empty()
                .append(buildRecentDeathsSegment(status))
                .append(separator)
                .append(buildReviveSegment(status));

        Font font = mc.font;
        int screenW = guiGraphics.guiWidth();
        int screenH = guiGraphics.guiHeight();

        // Place safely above hotbar/hearts/armor/held-item/ActionBar in survival,
        // and cleanly at screenH - 52 in creative mode (no hearts/food/XP rows).
        int primaryY = player.isCreative() ? (screenH - 52) : (screenH - 83);
        int secondaryY = primaryY - BAR_HEIGHT - ROW_GAP;

        drawCapsule(guiGraphics, font, primaryLine, screenW, primaryY);
        drawCapsule(guiGraphics, font, secondaryLine, screenW, secondaryY);
    }

    private static void drawCapsule(GuiGraphics guiGraphics, Font font, Component line, int screenW, int y) {
        int textW = font.width(line);
        int panelW = textW + PADDING_X * 2;
        int x = Math.max(4, (screenW - panelW) / 2);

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

    private static Component buildMasterSegment(Player maid) {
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
