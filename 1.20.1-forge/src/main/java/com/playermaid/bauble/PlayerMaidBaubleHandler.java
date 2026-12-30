package com.playermaid.bauble;

import com.github.tartaricacid.touhoulittlemaid.entity.projectile.EntityDanmaku;
import com.github.tartaricacid.touhoulittlemaid.init.InitItems;
import com.github.tartaricacid.touhoulittlemaid.item.ItemWirelessIO;
import com.github.tartaricacid.touhoulittlemaid.item.bauble.BaubleManager;
import com.playermaid.capability.MaidBaubleData;
import com.playermaid.capability.MaidRelationData;
import com.playermaid.capability.PlayerMaidCapability;
import com.playermaid.diary.DiaryManager;
import com.playermaid.favorability.FavorabilityManager;
import com.playermaid.item.ModItems;
import com.playermaid.relation.MaidRelationManager;
import com.playermaid.voice.PlayerMaidVoiceManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Implements all 12 Touhou Little Maid 1.5.3 bauble effects for contracted player maids:
 * - Protective / dodge / death-saving baubles display an ActionBar trigger notice.
 * - Mute Bauble blocks public chat (commands remain unaffected).
 * - Wireless IO blocks opening its bound container (including double chest halves).
 * - Gohei danmaku friendly-fire protection prevents player maid danmaku from hurting their master or allies.
 */
public final class PlayerMaidBaubleHandler {

    private static final double MAGNET_RANGE = 6.0D;
    private static final int MAGNET_INTERVAL_TICKS = 10;
    private static final int NIMBLE_TELEPORT_ATTEMPTS = 16;
    private static final double NIMBLE_TELEPORT_RADIUS = 16.0D;

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onLivingAttack(LivingAttackEvent event) {
        DamageSource source = event.getSource();

        // Bidirectional Master-Maid friendly-fire protection (before any protective bauble consumes durability)
        if (!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && event.getEntity() instanceof Player victim) {
            Player attacker = resolveAttackingPlayer(source);
            if (attacker != null && MaidRelationManager.isMasterMaidFriendlyFireProtected(attacker, victim)) {
                event.setCanceled(true);
                return;
            }
        }

        // Friendly-fire protection: danmaku fired by a player maid cannot hurt friendly allies
        // (Master-Maid pairs strictly follow that maid's friendlyFireProtected toggle above)
        if (source.getDirectEntity() instanceof EntityDanmaku danmaku
                && danmaku.getOwner() instanceof Player shooter) {
            boolean isMasterMaidTarget = event.getEntity() instanceof Player targetPlayer
                    && MaidRelationManager.isMasterMaidPair(shooter, targetPlayer);
            if (!isMasterMaidTarget) {
                MaidRelationData shooterRel = MaidRelationManager.getRelation(shooter);
                if (shooterRel.hasMaster()
                        && MaidRelationManager.isFriendlyEntity(shooter, shooterRel.masterUuid().orElse(null), event.getEntity())) {
                    event.setCanceled(true);
                    return;
                }
            }
        }

        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }

        if (!MaidRelationManager.getRelation(player).hasMaster()) {
            return;
        }

        MaidBaubleData baubles = PlayerMaidCapability.getBaubles(player);
        if (baubles.isEmpty()) {
            return;
        }

        int activeSlots = Math.min(baubles.getSlotCount(), FavorabilityManager.getEffectiveBaubleSlotCount(player));
        for (int slot = 0; slot < activeSlots; slot++) {
            ItemStack stack = baubles.getStack(slot);
            if (stack.isEmpty() || BaubleManager.getBauble(stack) == null) {
                continue;
            }

            // 1. Fire Protect Bauble
            if (source.is(DamageTypeTags.IS_FIRE) && stack.is(InitItems.FIRE_PROTECT_BAUBLE.get())) {
                event.setCanceled(true);
                player.clearFire();
                player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 300, 0));
                notifyBaubleBlocked(player, stack);
                damageBauble(player, baubles, slot, stack);
                return;
            }

            // 2. Drown Protect Bauble
            if (source.is(DamageTypeTags.IS_DROWNING) && stack.is(InitItems.DROWN_PROTECT_BAUBLE.get())) {
                event.setCanceled(true);
                player.setAirSupply(player.getMaxAirSupply());
                notifyBaubleBlocked(player, stack);
                damageBauble(player, baubles, slot, stack);
                return;
            }

            // 3. Fall Protect Bauble
            if (source.is(DamageTypeTags.IS_FALL) && stack.is(InitItems.FALL_PROTECT_BAUBLE.get())) {
                event.setCanceled(true);
                player.fallDistance = 0.0F;
                notifyBaubleBlocked(player, stack);
                damageBauble(player, baubles, slot, stack);
                return;
            }

            // 4. Explosion Protect Bauble
            if (source.is(DamageTypeTags.IS_EXPLOSION) && stack.is(InitItems.EXPLOSION_PROTECT_BAUBLE.get())) {
                event.setCanceled(true);
                notifyBaubleBlocked(player, stack);
                damageBauble(player, baubles, slot, stack);
                return;
            }

            // 5. Projectile Protect Bauble
            if (source.is(DamageTypeTags.IS_PROJECTILE) && stack.is(InitItems.PROJECTILE_PROTECT_BAUBLE.get())) {
                event.setCanceled(true);
                notifyBaubleBlocked(player, stack);
                damageBauble(player, baubles, slot, stack);
                return;
            }

            // 6. Magic Protect Bauble
            if (source.is(DamageTypeTags.WITCH_RESISTANT_TO) && stack.is(InitItems.MAGIC_PROTECT_BAUBLE.get())) {
                event.setCanceled(true);
                notifyBaubleBlocked(player, stack);
                damageBauble(player, baubles, slot, stack);
                return;
            }

            // 7. Nimble Fabric (projectile dodge + random teleport within 16 blocks)
            if (source.is(DamageTypeTags.IS_PROJECTILE) && stack.is(InitItems.NIMBLE_FABRIC.get())) {
                event.setCanceled(true);
                tryNimbleTeleport(player);
                notifyBaubleBlocked(player, stack);
                damageBauble(player, baubles, slot, stack);
                return;
            }
        }
    }

    @SubscribeEvent
    public void onLivingDeath(LivingDeathEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.isRemoved() || player.isSpectator() || !MaidRelationManager.getRelation(player).hasMaster()) {
            return;
        }
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }

        MaidBaubleData baubles = PlayerMaidCapability.getBaubles(player);
        if (baubles.isEmpty()) {
            return;
        }

        ServerLevel serverLevel = player.serverLevel();

        int activeSlots = Math.min(baubles.getSlotCount(), FavorabilityManager.getEffectiveBaubleSlotCount(player));
        for (int slot = 0; slot < activeSlots; slot++) {
            ItemStack stack = baubles.getStack(slot);
            if (stack.isEmpty() || BaubleManager.getBauble(stack) == null) {
                continue;
            }

            // 9. Totem of Undying
            if (stack.is(Items.TOTEM_OF_UNDYING)) {
                event.setCanceled(true);
                player.setHealth(1.0F);
                player.deathTime = 0;
                player.removeAllEffects();
                player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 900, 1));
                player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100, 1));
                player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 800, 0));
                serverLevel.broadcastEntityEvent(player, (byte) 35);
                notifyBaubleBlocked(player, stack);

                stack.shrink(1);
                if (stack.isEmpty()) {
                    baubles.setStack(slot, ItemStack.EMPTY);
                }
                return;
            }

            // 10. Ultramarine Orb Elixir (Extra Life)
            if (stack.is(InitItems.ULTRAMARINE_ORB_ELIXIR.get())) {
                event.setCanceled(true);
                player.setHealth(player.getMaxHealth());
                player.deathTime = 0;
                player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 100, 0));
                player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 0));
                serverLevel.playSound(
                        null,
                        player.getX(), player.getY(), player.getZ(),
                        SoundEvents.TOTEM_USE,
                        SoundSource.PLAYERS,
                        1.0F, 1.0F
                );
                serverLevel.sendParticles(
                        ParticleTypes.TOTEM_OF_UNDYING,
                        player.getX(), player.getY() + 1.0D, player.getZ(),
                        32, 0.5D, 0.8D, 0.5D, 0.25D
                );
                notifyBaubleBlocked(player, stack);
                damageBauble(player, baubles, slot, stack);
                return;
            }
        }
    }

    @SubscribeEvent
    public void onServerChat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        MaidRelationData relation = MaidRelationManager.getRelation(player);
        if (!relation.hasMaster()) {
            return;
        }
        if (hasMuteBauble(player)) {
            DiaryManager.onMutedChat(player);
            Component mutedReplacement = Component.translatable("chat.companion_contract.muted_replacement");
            event.setMessage(mutedReplacement);
            player.displayClientMessage(
                    Component.translatable("message.companion_contract.bauble.muted_emoji_hint")
                            .withStyle(ChatFormatting.YELLOW),
                    true
            );
            if (relation.voiceEnabled()) {
                PlayerMaidVoiceManager.broadcastTextBubbleOnly(player, mutedReplacement, 80);
            }
            return;
        }
        String suffix = relation.chatSuffix();
        if (suffix != null && !suffix.isEmpty()) {
            Component current = event.getMessage();
            String plain = current != null ? current.getString() : "";
            if (!plain.isEmpty() && !plain.endsWith(suffix)) {
                event.setMessage(current.copy().append(Component.literal(suffix)));
            }
        }
        if (relation.voiceEnabled()) {
            Component finalMsg = event.getMessage();
            if (finalMsg != null) {
                PlayerMaidVoiceManager.onPlayerChat(player, relation, finalMsg.getString());
            }
        }
    }

    public static boolean hasMuteBauble(Player player) {
        if (player == null || !MaidRelationManager.getRelation(player).hasMaster()) {
            return false;
        }
        return hasBauble(player, PlayerMaidCapability.getBaubles(player), InitItems.MUTE_BAUBLE.get());
    }

    public static boolean hasTeatimeDiary(Player player) {
        if (player == null || !MaidRelationManager.getRelation(player).hasMaster()) {
            return false;
        }
        MaidBaubleData baubles = PlayerMaidCapability.getBaubles(player);
        int activeSlots = Math.min(baubles.getSlotCount(), FavorabilityManager.getEffectiveBaubleSlotCount(player));
        for (int i = 0; i < activeSlots; i++) {
            ItemStack stack = baubles.getStack(i);
            if (!stack.isEmpty() && stack.is(ModItems.TEATIME_DIARY.get())) {
                return true;
            }
        }
        return false;
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }
        if (!player.isAlive() || player.isSpectator()) {
            return;
        }
        if (!MaidRelationManager.getRelation(player).hasMaster()) {
            return;
        }

        MaidBaubleData baubles = PlayerMaidCapability.getBaubles(player);
        if (baubles.isEmpty()) {
            return;
        }

        // 8. Item Magnet Bauble (every 10 ticks)
        if (player.tickCount % MAGNET_INTERVAL_TICKS == 0 && hasBauble(player, baubles, InitItems.ITEM_MAGNET_BAUBLE.get())) {
            applyMagnetPull(player);
        }
    }

    /**
     * Checks whether the player maid is prohibited from opening {@code clickedPos}
     * by any equipped Wireless IO bauble (supports double chests).
     */
    public static boolean isContainerBlockedByWirelessIO(Player player, Level level, BlockPos clickedPos) {
        if (!MaidRelationManager.getRelation(player).hasMaster()) {
            return false;
        }
        MaidBaubleData baubles = PlayerMaidCapability.getBaubles(player);
        if (baubles.isEmpty()) {
            return false;
        }

        BlockPos connectedChestPos = null;
        BlockState clickedState = level.getBlockState(clickedPos);
        if (clickedState.getBlock() instanceof ChestBlock
                && clickedState.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            connectedChestPos = clickedPos.relative(ChestBlock.getConnectedDirection(clickedState));
        }

        int activeSlots = Math.min(baubles.getSlotCount(), FavorabilityManager.getEffectiveBaubleSlotCount(player));
        for (int i = 0; i < activeSlots; i++) {
            ItemStack stack = baubles.getStack(i);
            if (stack.isEmpty() || !stack.is(InitItems.WIRELESS_IO.get()) || BaubleManager.getBauble(stack) == null) {
                continue;
            }
            BlockPos bindingPos = ItemWirelessIO.getBindingPos(stack);
            if (bindingPos == null) {
                continue;
            }
            if (clickedPos.equals(bindingPos) || (connectedChestPos != null && connectedChestPos.equals(bindingPos))) {
                return true;
            }
        }
        return false;
    }

    private static void notifyBaubleBlocked(ServerPlayer player, ItemStack baubleStack) {
        Component itemName = baubleStack.getHoverName().copy();
        player.displayClientMessage(
                Component.translatable("message.companion_contract.bauble.blocked", itemName).withStyle(ChatFormatting.GOLD),
                true
        );
    }

    private static boolean hasBauble(Player player, MaidBaubleData baubles, Item targetItem) {
        int activeSlots = Math.min(baubles.getSlotCount(), FavorabilityManager.getEffectiveBaubleSlotCount(player));
        for (int i = 0; i < activeSlots; i++) {
            ItemStack stack = baubles.getStack(i);
            if (!stack.isEmpty() && stack.is(targetItem) && BaubleManager.getBauble(stack) != null) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static Player resolveAttackingPlayer(DamageSource source) {
        if (source.getEntity() instanceof Player p) {
            return p;
        }
        Entity direct = source.getDirectEntity();
        if (direct instanceof Player p) {
            return p;
        }
        if (direct instanceof Projectile projectile && projectile.getOwner() instanceof Player p) {
            return p;
        }
        return null;
    }

    private static void damageBauble(ServerPlayer player, MaidBaubleData baubles, int slot, ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag != null && tag.getBoolean("Unbreakable")) {
            return;
        }
        if (stack.isDamageableItem()) {
            if (stack.hurt(1, player.getRandom(), player)) {
                stack.shrink(1);
                if (stack.isEmpty()) {
                    baubles.setStack(slot, ItemStack.EMPTY);
                }
                player.level().playSound(
                        null,
                        player.getX(), player.getY(), player.getZ(),
                        SoundEvents.ITEM_BREAK,
                        SoundSource.PLAYERS,
                        0.8F,
                        0.8F + player.getRandom().nextFloat() * 0.4F
                );
            }
        } else {
            stack.shrink(1);
            if (stack.isEmpty()) {
                baubles.setStack(slot, ItemStack.EMPTY);
            }
        }
    }

    private static void tryNimbleTeleport(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        RandomSource random = player.getRandom();
        double oldX = player.getX();
        double oldY = player.getY();
        double oldZ = player.getZ();

        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight() - 2;

        for (int attempt = 0; attempt < NIMBLE_TELEPORT_ATTEMPTS; attempt++) {
            double targetX = oldX + (random.nextDouble() - 0.5D) * (NIMBLE_TELEPORT_RADIUS * 2.0D);
            double targetY = Mth.clamp(oldY + (random.nextInt(16) - 8), minY, maxY);
            double targetZ = oldZ + (random.nextDouble() - 0.5D) * (NIMBLE_TELEPORT_RADIUS * 2.0D);

            if (player.isPassenger()) {
                player.stopRiding();
            }

            if (player.randomTeleport(targetX, targetY, targetZ, false)) {
                level.playSound(null, oldX, oldY, oldZ, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0F, 1.0F);
                level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0F, 1.0F);
                level.sendParticles(ParticleTypes.PORTAL, oldX, oldY + 1.0D, oldZ, 24, 0.4D, 0.8D, 0.4D, 0.15D);
                level.sendParticles(ParticleTypes.PORTAL, player.getX(), player.getY() + 1.0D, player.getZ(), 24, 0.4D, 0.8D, 0.4D, 0.15D);
                return;
            }
        }
    }

    private static void applyMagnetPull(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        AABB box = player.getBoundingBox().inflate(MAGNET_RANGE);
        Vec3 targetPos = new Vec3(player.getX(), player.getY() + 0.5D, player.getZ());

        List<Entity> candidates = level.getEntities(player, box, entity -> {
            if (!entity.isAlive()) {
                return false;
            }
            if (entity instanceof ItemEntity || entity instanceof ExperienceOrb) {
                return true;
            }
            if (entity instanceof AbstractArrow arrow) {
                return arrow.pickup == AbstractArrow.Pickup.ALLOWED
                        && arrow.tickCount > 2
                        && (arrow.onGround() || arrow.getDeltaMovement().lengthSqr() < 0.01D);
            }
            return false;
        });

        for (Entity entity : candidates) {
            Vec3 delta = targetPos.subtract(entity.position());
            double distSqr = delta.lengthSqr();
            if (distSqr < 0.04D || distSqr > MAGNET_RANGE * MAGNET_RANGE) {
                continue;
            }
            Vec3 pull = delta.normalize().scale(0.35D);
            entity.setDeltaMovement(entity.getDeltaMovement().scale(0.4D).add(pull));
            entity.hurtMarked = true;
        }
    }
}
