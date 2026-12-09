package com.playermaid.item;

import com.github.tartaricacid.touhoulittlemaid.entity.projectile.DanmakuColor;
import com.github.tartaricacid.touhoulittlemaid.entity.projectile.DanmakuType;
import com.github.tartaricacid.touhoulittlemaid.entity.projectile.EntityDanmaku;
import com.github.tartaricacid.touhoulittlemaid.init.InitItems;
import com.github.tartaricacid.touhoulittlemaid.item.ItemServantBell;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Handles Touhou Little Maid Gohei danmaku shooting for player maids,
 * plus Trumpet and Servant Bell summoning for player maids.
 */
public final class TlmToolCompat {

    private static final int HAKUREI_COOLDOWN_TICKS = 10;
    private static final int SANAE_COOLDOWN_TICKS = 12;
    private static final int SUMMON_USE_THRESHOLD_TICKS = 20;
    private static final String SERVANT_BELL_UUID_TAG = "ServantBellUuid";

    private TlmToolCompat() {
    }

    public static boolean isSupportedGohei(ItemStack stack) {
        return stack.is(InitItems.HAKUREI_GOHEI.get()) || stack.is(InitItems.SANAE_GOHEI.get());
    }

    /**
     * Fires fan-shaped EntityDanmaku along the player maid's look vector.
     */
    public static void shootGoheiDanmaku(ServerPlayer maid, ItemStack stack) {
        boolean isHakurei = stack.is(InitItems.HAKUREI_GOHEI.get());
        DanmakuType type = isHakurei ? DanmakuType.ORBS : DanmakuType.PELLET;
        DanmakuColor color = isHakurei ? DanmakuColor.RED : DanmakuColor.GREEN;
        float damage = isHakurei ? 5.0F : 4.5F;
        float velocity = 1.2F;
        int fanCount = isHakurei ? 3 : 5;
        double totalSpreadRad = Math.toRadians(isHakurei ? 18.0D : 30.0D);
        int cooldown = isHakurei ? HAKUREI_COOLDOWN_TICKS : SANAE_COOLDOWN_TICKS;

        ServerLevel level = maid.serverLevel();
        Vec3 look = maid.getLookAngle().normalize();
        double step = fanCount > 1 ? totalSpreadRad / (fanCount - 1) : 0.0D;
        double startAngle = -totalSpreadRad / 2.0D;

        for (int i = 0; i < fanCount; i++) {
            float yawOffset = (float) (startAngle + step * i);
            Vec3 dir = look.yRot(yawOffset);

            EntityDanmaku danmaku = new EntityDanmaku(level, maid)
                    .setDamage(damage)
                    .setGravityVelocity(0.0F)
                    .setDanmakuType(type)
                    .setColor(color);
            danmaku.setPos(maid.getX(), maid.getEyeY() - 0.1D, maid.getZ());
            danmaku.shoot(dir.x, dir.y, dir.z, velocity, 0.2F);
            level.addFreshEntity(danmaku);
        }

        level.playSound(
                null,
                maid.getX(), maid.getY(), maid.getZ(),
                SoundEvents.SNOWBALL_THROW,
                SoundSource.PLAYERS,
                0.7F,
                0.85F + maid.getRandom().nextFloat() * 0.3F
        );

        maid.getCooldowns().addCooldown(stack.getItem(), cooldown);
        if (!maid.isCreative()) {
            stack.hurtAndBreak(1, maid, p -> p.broadcastBreakEvent(InteractionHand.MAIN_HAND));
        }
    }

    /**
     * Binds a player maid onto a Servant Bell using Touhou Little Maid's native record API.
     */
    public static void bindServantBell(ServerPlayer master, ServerPlayer maid, ItemStack bellStack) {
        String maidName = maid.getGameProfile().getName();
        ItemServantBell.recordMaidInfo(bellStack, maid.getUUID(), maidName);
        master.displayClientMessage(
                Component.translatable("message.companion_contract.bell.bound", maidName).withStyle(ChatFormatting.GREEN),
                true
        );
    }

    /**
     * Handles Trumpet or Servant Bell release after charging >= 20 ticks.
     */
    public static void handleSummonRelease(ServerPlayer master, ItemStack stack, int remainingDuration) {
        int usedTicks = stack.getUseDuration() - remainingDuration;
        if (usedTicks < SUMMON_USE_THRESHOLD_TICKS) {
            return;
        }

        if (stack.is(InitItems.TRUMPET.get())) {
            summonAllOnlinePlayerMaids(master, "message.companion_contract.trumpet.summoned_master",
                    "message.companion_contract.trumpet.summoned_maid");
            return;
        }

        if (stack.is(InitItems.SERVANT_BELL.get())) {
            CompoundTag tag = stack.getTag();
            UUID boundUuid = (tag != null && tag.hasUUID(SERVANT_BELL_UUID_TAG)) ? tag.getUUID(SERVANT_BELL_UUID_TAG) : null;
            if (boundUuid != null) {
                MinecraftServer server = master.getServer();
                if (server == null) {
                    return;
                }
                ServerPlayer boundMaid = server.getPlayerList().getPlayer(boundUuid);
                if (boundMaid != null && boundMaid != master && boundMaid.isAlive()
                        && MaidRelationManager.isSuperiorMaster(master, boundMaid)) {
                    teleportMaidToMaster(master, boundMaid);
                    master.displayClientMessage(
                            Component.translatable("message.companion_contract.bell.summoned_single",
                                    boundMaid.getDisplayName()).withStyle(ChatFormatting.AQUA),
                            true
                    );
                    boundMaid.displayClientMessage(
                            Component.translatable("message.companion_contract.bell.summoned_maid",
                                    master.getDisplayName()).withStyle(ChatFormatting.AQUA),
                            true
                    );
                }
            } else {
                summonAllOnlinePlayerMaids(master, "message.companion_contract.bell.summoned_all",
                        "message.companion_contract.bell.summoned_maid");
            }
        }
    }

    private static void summonAllOnlinePlayerMaids(
            ServerPlayer master,
            String masterMsgKey,
            String maidMsgKey
    ) {
        MinecraftServer server = master.getServer();
        if (server == null) {
            return;
        }

        List<ServerPlayer> maids = new ArrayList<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player != master && player.isAlive()
                    && MaidRelationManager.isSuperiorMaster(master, player)) {
                maids.add(player);
            }
        }

        if (maids.isEmpty()) {
            return;
        }

        for (ServerPlayer maid : maids) {
            teleportMaidToMaster(master, maid);
            maid.displayClientMessage(
                    Component.translatable(maidMsgKey, master.getDisplayName()).withStyle(ChatFormatting.AQUA),
                    true
            );
        }

        master.displayClientMessage(
                Component.translatable(masterMsgKey, maids.size()).withStyle(ChatFormatting.AQUA),
                true
        );
    }

    private static void teleportMaidToMaster(ServerPlayer master, ServerPlayer maid) {
        maid.stopRiding();
        maid.teleportTo(
                master.serverLevel(),
                master.getX(),
                master.getY(),
                master.getZ(),
                maid.getYRot(),
                maid.getXRot()
        );
        maid.fallDistance = 0.0F;
    }
}
