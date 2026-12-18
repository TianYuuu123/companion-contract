package com.playermaid.task;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.projectile.DanmakuColor;
import com.github.tartaricacid.touhoulittlemaid.entity.projectile.DanmakuShoot;
import com.github.tartaricacid.touhoulittlemaid.entity.projectile.DanmakuType;
import com.github.tartaricacid.touhoulittlemaid.init.InitItems;
import com.github.tartaricacid.touhoulittlemaid.item.ItemHakureiGohei;
import com.playermaid.attachment.MaidRelationData;
import com.playermaid.compat.maidspell.MaidSpellCompat;
import com.playermaid.compat.tacz.TaCZCompat;
import com.playermaid.diary.DiaryManager;
import com.playermaid.favorability.FavorabilityManager;
import com.playermaid.mixin.FishingHookAccessor;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.Shearable;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.FireworkRocketItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DeadBushBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.TallGrassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Server-side task executor driving all 20 active tasks for contracted player maids.
 */
public final class PlayerMaidTaskExecutor {

    private static final double MELEE_RANGE = 4.5D;
    private static final double RANGED_RANGE = 16.0D;
    private static final int WORK_RADIUS_XZ = 4;
    private static final int WORK_RADIUS_Y = 2;
    private static final double ENTITY_WORK_RANGE = 5.0D;
    private static final long MILK_ENTITY_COOLDOWN_TICKS = 200L;

    private static final Set<Item> UNSAFE_FOODS = Set.of(
            Items.ROTTEN_FLESH,
            Items.SPIDER_EYE,
            Items.PUFFERFISH,
            Items.POISONOUS_POTATO,
            Items.SUSPICIOUS_STEW,
            Items.CHORUS_FRUIT
    );

    private static final Map<UUID, Long> NEXT_ACTION_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> MILK_COOLDOWN_UNTIL = new ConcurrentHashMap<>();

    private PlayerMaidTaskExecutor() {
    }

    public static void tickServer(MinecraftServer server) {
        long tick = server.getTickCount();
        for (ServerPlayer maid : server.getPlayerList().getPlayers()) {
            if (!maid.isAlive() || maid.isSpectator()) {
                continue;
            }
            MaidRelationData relation = MaidRelationManager.getRelation(maid);
            if (!relation.hasMaster()) {
                continue;
            }
            PlayerMaidTask task = relation.task();
            if (task == PlayerMaidTask.IDLE || task == PlayerMaidTask.BOARD_GAMES) {
                continue;
            }

            UUID masterUuid = relation.masterUuid().orElse(null);
            ServerPlayer master = masterUuid != null ? server.getPlayerList().getPlayer(masterUuid) : null;

            // Fishing checks bite every tick for responsive reel-in
            if (task == PlayerMaidTask.FISHING) {
                tickFishing(maid, tick);
                continue;
            }

            // TaCZ gun task ticks every server tick to support full-auto fire rates
            if (task == PlayerMaidTask.GUN_ATTACK) {
                TaCZCompat.tickGunTask(maid, master, tick);
                continue;
            }

            Long nextAllowed = NEXT_ACTION_TICK.get(maid.getUUID());
            if (nextAllowed != null && tick < nextAllowed) {
                continue;
            }

            double rangedSearchRange = RANGED_RANGE + FavorabilityManager.getAttackDistancePlus(relation.favorability());

            switch (task) {
                case ATTACK -> tickMeleeAttack(maid, masterUuid, master, tick);
                case BOW_ATTACK -> tickBowAttack(maid, masterUuid, master, rangedSearchRange, tick);
                case CROSSBOW_ATTACK -> tickCrossbowAttack(maid, masterUuid, master, rangedSearchRange, tick);
                case DANMAKU_ATTACK -> tickDanmakuAttack(maid, masterUuid, master, rangedSearchRange, tick);
                case TRIDENT_ATTACK -> tickTridentAttack(maid, masterUuid, master, rangedSearchRange, tick);
                case FARM -> {
                    tickFarm(maid);
                    NEXT_ACTION_TICK.put(maid.getUUID(), tick + 12L);
                }
                case SUGAR_CANE -> {
                    tickSugarCane(maid);
                    NEXT_ACTION_TICK.put(maid.getUUID(), tick + 12L);
                }
                case MELON -> {
                    tickMelon(maid);
                    NEXT_ACTION_TICK.put(maid.getUUID(), tick + 12L);
                }
                case COCOA -> {
                    tickCocoa(maid);
                    NEXT_ACTION_TICK.put(maid.getUUID(), tick + 12L);
                }
                case HONEY -> {
                    tickHoney(maid);
                    NEXT_ACTION_TICK.put(maid.getUUID(), tick + 15L);
                }
                case GRASS -> {
                    tickGrass(maid);
                    NEXT_ACTION_TICK.put(maid.getUUID(), tick + 10L);
                }
                case SNOW -> {
                    tickSnow(maid);
                    NEXT_ACTION_TICK.put(maid.getUUID(), tick + 10L);
                }
                case FEED -> {
                    tickFeed(maid, master);
                    NEXT_ACTION_TICK.put(maid.getUUID(), tick + 20L);
                }
                case SHEARS -> {
                    tickShears(maid);
                    NEXT_ACTION_TICK.put(maid.getUUID(), tick + 12L);
                }
                case MILK -> {
                    tickMilk(maid, tick);
                    NEXT_ACTION_TICK.put(maid.getUUID(), tick + 12L);
                }
                case TORCH -> {
                    tickTorch(maid);
                    NEXT_ACTION_TICK.put(maid.getUUID(), tick + 12L);
                }
                case BREED -> {
                    tickBreed(maid);
                    NEXT_ACTION_TICK.put(maid.getUUID(), tick + 15L);
                }
                case EXTINGUISHING -> {
                    tickExtinguishing(maid, masterUuid);
                    NEXT_ACTION_TICK.put(maid.getUUID(), tick + 10L);
                }
                default -> {
                }
            }
        }
    }

    // ==================== COMBAT TASKS (5) ====================

    private static void tickMeleeAttack(ServerPlayer maid, @Nullable UUID masterUuid, @Nullable ServerPlayer master, long tick) {
        if (maid.getAttackStrengthScale(0.5F) < 1.0F) {
            return;
        }
        LivingEntity target = findNearestHostile(maid, masterUuid, master, MELEE_RANGE);
        if (target == null) {
            NEXT_ACTION_TICK.put(maid.getUUID(), tick + 5L);
            return;
        }
        maid.attack(target);
        maid.swing(InteractionHand.MAIN_HAND, true);
        NEXT_ACTION_TICK.put(maid.getUUID(), tick + 12L);
    }

    private static void tickBowAttack(
            ServerPlayer maid,
            @Nullable UUID masterUuid,
            @Nullable ServerPlayer master,
            double searchRange,
            long tick
    ) {
        ItemStack bow = maid.getMainHandItem();
        if (!(bow.getItem() instanceof BowItem)) {
            NEXT_ACTION_TICK.put(maid.getUUID(), tick + 10L);
            return;
        }
        ServerLevel level = maid.serverLevel();
        boolean hasInfinity = getEnchantLevel(level, bow, Enchantments.INFINITY) > 0;
        ItemStack ammo = findAmmo(maid, ProjectileWeaponItem.ARROW_ONLY);
        if (ammo.isEmpty() && !hasInfinity && !maid.isCreative()) {
            NEXT_ACTION_TICK.put(maid.getUUID(), tick + 15L);
            return;
        }

        LivingEntity target = findNearestHostile(maid, masterUuid, master, searchRange);
        if (target == null) {
            NEXT_ACTION_TICK.put(maid.getUUID(), tick + 6L);
            return;
        }

        ItemStack arrowSource = ammo.isEmpty() ? new ItemStack(Items.ARROW) : ammo;
        ArrowItem arrowItem = arrowSource.getItem() instanceof ArrowItem ai ? ai : (ArrowItem) Items.ARROW;
        AbstractArrow arrow = arrowItem.createArrow(level, arrowSource.copyWithCount(1), maid, bow);
        arrow.setCritArrow(true);

        boolean consumeAmmo = !maid.isCreative() && (!hasInfinity || !arrowSource.is(Items.ARROW));
        if (!consumeAmmo) {
            arrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
        }

        Vec3 aim = computeGravityCompensatedAim(maid, target, 0.2D);
        arrow.shoot(aim.x, aim.y, aim.z, 1.6F, 1.0F);
        level.addFreshEntity(arrow);

        level.playSound(null, maid.getX(), maid.getY(), maid.getZ(),
                SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 1.0F, 1.0F / (maid.getRandom().nextFloat() * 0.4F + 1.2F));
        maid.swing(InteractionHand.MAIN_HAND, true);

        if (consumeAmmo && !ammo.isEmpty()) {
            ammo.shrink(1);
            maid.getInventory().setChanged();
        }
        if (!maid.isCreative()) {
            bow.hurtAndBreak(1, maid, EquipmentSlot.MAINHAND);
        }
        NEXT_ACTION_TICK.put(maid.getUUID(), tick + 20L);
    }

    private static void tickCrossbowAttack(
            ServerPlayer maid,
            @Nullable UUID masterUuid,
            @Nullable ServerPlayer master,
            double searchRange,
            long tick
    ) {
        ItemStack crossbow = maid.getMainHandItem();
        if (!(crossbow.getItem() instanceof CrossbowItem)) {
            NEXT_ACTION_TICK.put(maid.getUUID(), tick + 10L);
            return;
        }
        ServerLevel level = maid.serverLevel();
        ItemStack ammo = findAmmo(maid, ProjectileWeaponItem.ARROW_OR_FIREWORK);
        if (ammo.isEmpty() && !maid.isCreative()) {
            NEXT_ACTION_TICK.put(maid.getUUID(), tick + 15L);
            return;
        }

        LivingEntity target = findNearestHostile(maid, masterUuid, master, searchRange);
        if (target == null) {
            NEXT_ACTION_TICK.put(maid.getUUID(), tick + 6L);
            return;
        }

        int quickCharge = getEnchantLevel(level, crossbow, Enchantments.QUICK_CHARGE);
        int multishot = getEnchantLevel(level, crossbow, Enchantments.MULTISHOT);
        float[] yawOffsets = multishot > 0 ? new float[]{0.0F, -10.0F, 10.0F} : new float[]{0.0F};

        ItemStack projectileSource = ammo.isEmpty() ? new ItemStack(Items.ARROW) : ammo;
        boolean isFirework = projectileSource.getItem() instanceof FireworkRocketItem;
        Vec3 baseAim = computeGravityCompensatedAim(maid, target, isFirework ? 0.0D : 0.14D);

        for (int i = 0; i < yawOffsets.length; i++) {
            Vec3 dir = yawOffsets[i] == 0.0F
                    ? baseAim
                    : baseAim.yRot((float) Math.toRadians(yawOffsets[i]));

            if (isFirework) {
                FireworkRocketEntity rocket = new FireworkRocketEntity(
                        level,
                        projectileSource.copyWithCount(1),
                        maid,
                        maid.getX(),
                        maid.getEyeY() - 0.15D,
                        maid.getZ(),
                        true
                );
                rocket.shoot(dir.x, dir.y, dir.z, 1.6F, 1.0F);
                level.addFreshEntity(rocket);
            } else {
                ArrowItem arrowItem = projectileSource.getItem() instanceof ArrowItem ai ? ai : (ArrowItem) Items.ARROW;
                AbstractArrow arrow = arrowItem.createArrow(level, projectileSource.copyWithCount(1), maid, crossbow);
                arrow.setCritArrow(true);
                if (i > 0 || maid.isCreative()) {
                    arrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
                }
                arrow.shoot(dir.x, dir.y, dir.z, 2.2F, 1.0F);
                level.addFreshEntity(arrow);
            }
        }

        level.playSound(null, maid.getX(), maid.getY(), maid.getZ(),
                SoundEvents.CROSSBOW_SHOOT, SoundSource.PLAYERS, 1.0F, 1.0F);
        maid.swing(InteractionHand.MAIN_HAND, true);

        if (!maid.isCreative()) {
            if (!ammo.isEmpty()) {
                ammo.shrink(1);
                maid.getInventory().setChanged();
            }
            crossbow.hurtAndBreak(isFirework ? 3 : 1, maid, EquipmentSlot.MAINHAND);
        }

        long cooldown = Math.max(8L, 24L - quickCharge * 5L);
        NEXT_ACTION_TICK.put(maid.getUUID(), tick + cooldown);
    }

    private static void tickDanmakuAttack(
            ServerPlayer maid,
            @Nullable UUID masterUuid,
            @Nullable ServerPlayer master,
            double searchRange,
            long tick
    ) {
        ItemStack gohei = maid.getMainHandItem();
        if (!ItemHakureiGohei.isGohei(gohei)) {
            NEXT_ACTION_TICK.put(maid.getUUID(), tick + 10L);
            return;
        }

        LivingEntity target = findNearestHostile(maid, masterUuid, master, searchRange);
        if (target == null) {
            NEXT_ACTION_TICK.put(maid.getUUID(), tick + 6L);
            return;
        }

        ServerLevel level = maid.serverLevel();
        boolean isSanae = gohei.is(InitItems.SANAE_GOHEI.get());

        DanmakuShoot shoot = DanmakuShoot.create()
                .setWorld(level)
                .setThrower(maid)
                .setTarget(target)
                .setDamage(isSanae ? 4.5F : 5.5F)
                .setGravity(0.0F)
                .setVelocity(1.2F)
                .setInaccuracy(0.2F)
                .setType(isSanae ? DanmakuType.PELLET : DanmakuType.ORBS)
                .setColor(isSanae ? DanmakuColor.GREEN : DanmakuColor.RED);

        if (isSanae) {
            shoot.setFanNum(5).setYawTotal(Math.toRadians(30.0D)).fanShapedShot();
        } else {
            shoot.setFanNum(3).setYawTotal(Math.toRadians(18.0D)).fanShapedShot();
        }

        level.playSound(null, maid.getX(), maid.getY(), maid.getZ(),
                SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.7F, 0.9F);
        maid.swing(InteractionHand.MAIN_HAND, true);

        if (!maid.isCreative()) {
            gohei.hurtAndBreak(1, maid, EquipmentSlot.MAINHAND);
        }
        NEXT_ACTION_TICK.put(maid.getUUID(), tick + 16L);
    }

    private static void tickTridentAttack(
            ServerPlayer maid,
            @Nullable UUID masterUuid,
            @Nullable ServerPlayer master,
            double searchRange,
            long tick
    ) {
        ItemStack tridentStack = maid.getMainHandItem();
        if (!(tridentStack.getItem() instanceof TridentItem)) {
            NEXT_ACTION_TICK.put(maid.getUUID(), tick + 10L);
            return;
        }

        LivingEntity target = findNearestHostile(maid, masterUuid, master, searchRange);
        if (target == null) {
            NEXT_ACTION_TICK.put(maid.getUUID(), tick + 6L);
            return;
        }

        ServerLevel level = maid.serverLevel();
        ThrownTrident thrown = new ThrownTrident(level, maid, tridentStack.copy());
        thrown.pickup = AbstractArrow.Pickup.DISALLOWED;

        Vec3 aim = computeGravityCompensatedAim(maid, target, 0.16D);
        thrown.shoot(aim.x, aim.y, aim.z, 2.0F, 1.0F);
        level.addFreshEntity(thrown);

        level.playSound(null, maid.getX(), maid.getY(), maid.getZ(),
                SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 1.0F, 1.0F);
        maid.swing(InteractionHand.MAIN_HAND, true);

        if (!maid.isCreative()) {
            tridentStack.hurtAndBreak(1, maid, EquipmentSlot.MAINHAND);
        }
        NEXT_ACTION_TICK.put(maid.getUUID(), tick + 24L);
    }

    /**
     * Finds the nearest valid hostile entity within {@code range} that has a strictly unobstructed line of sight.
     */
    @Nullable
    private static LivingEntity findNearestHostile(
            ServerPlayer maid,
            @Nullable UUID masterUuid,
            @Nullable ServerPlayer master,
            double range
    ) {
        ServerLevel level = maid.serverLevel();
        AABB box = maid.getBoundingBox().inflate(range);
        double maxDistSqr = range * range;

        LivingEntity best = null;
        double bestDistSqr = Double.MAX_VALUE;

        List<LivingEntity> entities = level.getEntitiesOfClass(LivingEntity.class, box, e ->
                isHostileTarget(maid, masterUuid, master, e)
        );
        for (LivingEntity candidate : entities) {
            double distSqr = maid.distanceToSqr(candidate);
            if (distSqr > maxDistSqr || distSqr >= bestDistSqr) {
                continue;
            }
            if (!hasClearLineOfSight(level, maid, candidate)) {
                continue;
            }
            bestDistSqr = distSqr;
            best = candidate;
        }
        return best;
    }

    public static boolean isHostileTarget(
            ServerPlayer maid,
            @Nullable UUID masterUuid,
            @Nullable ServerPlayer master,
            LivingEntity entity
    ) {
        if (entity == maid || !entity.isAlive() || entity.isSpectator()) {
            return false;
        }
        if (isFriendlyEntity(maid, masterUuid, entity)) {
            return false;
        }
        if (entity instanceof Monster) {
            return true;
        }
        if (entity instanceof Mob mob) {
            LivingEntity mobTarget = mob.getTarget();
            if (mobTarget == maid || (master != null && mobTarget == master)) {
                return true;
            }
            if (mobTarget instanceof Player targetPlayer && MaidRelationManager.isSuperiorMaster(targetPlayer, maid)) {
                return true;
            }
            return false;
        }
        return false;
    }

    public static boolean isFriendlyEntity(Player maid, @Nullable UUID masterUuid, Entity entity) {
        if (entity == maid) {
            return true;
        }
        if (masterUuid != null && entity.getUUID().equals(masterUuid)) {
            return true;
        }
        UUID maidRoot = MaidRelationManager.getRootMasterUuid(maid);
        if (entity instanceof Player otherPlayer) {
            return maidRoot.equals(MaidRelationManager.getRootMasterUuid(otherPlayer));
        }
        if (entity instanceof EntityMaid tlmMaid) {
            UUID owner = tlmMaid.getOwnerUUID();
            if (owner == null) {
                return false;
            }
            return owner.equals(masterUuid)
                    || owner.equals(maid.getUUID())
                    || maidRoot.equals(MaidRelationManager.getRootMasterUuid(maid.getServer(), owner, maid.level()));
        }
        if (entity instanceof OwnableEntity ownable) {
            UUID owner = ownable.getOwnerUUID();
            if (owner == null) {
                return false;
            }
            return owner.equals(masterUuid)
                    || owner.equals(maid.getUUID())
                    || maidRoot.equals(MaidRelationManager.getRootMasterUuid(maid.getServer(), owner, maid.level()));
        }
        return false;
    }

    /**
     * Strict block-occlusion raycast: returns true ONLY if ClipContext hits nothing (MISS).
     */
    private static boolean hasClearLineOfSight(ServerLevel level, ServerPlayer maid, LivingEntity target) {
        HitResult result = level.clip(new ClipContext(
                maid.getEyePosition(),
                target.getEyePosition(),
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                maid
        ));
        return result.getType() == HitResult.Type.MISS;
    }

    private static Vec3 computeGravityCompensatedAim(ServerPlayer maid, LivingEntity target, double gravityFactor) {
        double dx = target.getX() - maid.getX();
        double dy = target.getY(0.3333333333333333D) - (maid.getEyeY() - 0.1D);
        double dz = target.getZ() - maid.getZ();
        double horiz = Math.sqrt(dx * dx + dz * dz);
        return new Vec3(dx, dy + horiz * gravityFactor, dz);
    }

    // ==================== FARMING & GATHERING TASKS (7) ====================

    private static void tickFarm(ServerPlayer maid) {
        ItemStack held = maid.getMainHandItem();
        boolean holdingHoe = held.getItem() instanceof HoeItem;
        boolean holdingSeed = isFarmSeed(held);
        if (!holdingHoe && !holdingSeed) {
            return;
        }

        ServerLevel level = maid.serverLevel();
        BlockPos center = maid.blockPosition();

        // 1. Harvest mature crops / nether wart
        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-WORK_RADIUS_XZ, -WORK_RADIUS_Y, -WORK_RADIUS_XZ),
                center.offset(WORK_RADIUS_XZ, WORK_RADIUS_Y, WORK_RADIUS_XZ))) {
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state)) {
                level.destroyBlock(pos, true, maid);
                maid.swing(InteractionHand.MAIN_HAND, true);
                if (holdingHoe && !maid.isCreative()) {
                    held.hurtAndBreak(1, maid, EquipmentSlot.MAINHAND);
                }
                DiaryManager.onWorkAction(maid, DiaryManager.WorkCategory.FARM);
                return;
            }
            if (state.getBlock() instanceof NetherWartBlock && state.getValue(NetherWartBlock.AGE) >= 3) {
                level.destroyBlock(pos, true, maid);
                maid.swing(InteractionHand.MAIN_HAND, true);
                if (holdingHoe && !maid.isCreative()) {
                    held.hurtAndBreak(1, maid, EquipmentSlot.MAINHAND);
                }
                DiaryManager.onWorkAction(maid, DiaryManager.WorkCategory.FARM);
                return;
            }
        }

        // 2. Replant on empty farmland / soul sand
        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-WORK_RADIUS_XZ, -WORK_RADIUS_Y, -WORK_RADIUS_XZ),
                center.offset(WORK_RADIUS_XZ, WORK_RADIUS_Y, WORK_RADIUS_XZ))) {
            if (!level.getBlockState(pos).isAir()) {
                continue;
            }
            BlockState below = level.getBlockState(pos.below());
            if (below.is(Blocks.FARMLAND)) {
                ItemStack seed = findSeedInHandOrInv(maid, false);
                Block cropBlock = getCropBlockForSeed(seed);
                if (cropBlock != null) {
                    level.setBlock(pos, cropBlock.defaultBlockState(), 3);
                    level.playSound(null, pos, SoundEvents.CROP_PLANTED, SoundSource.BLOCKS, 0.8F, 1.0F);
                    if (!maid.isCreative()) {
                        seed.shrink(1);
                        maid.getInventory().setChanged();
                    }
                    maid.swing(InteractionHand.MAIN_HAND, true);
                    DiaryManager.onWorkAction(maid, DiaryManager.WorkCategory.FARM);
                    return;
                }
            } else if (below.is(Blocks.SOUL_SAND)) {
                ItemStack wart = findSeedInHandOrInv(maid, true);
                if (!wart.isEmpty()) {
                    level.setBlock(pos, Blocks.NETHER_WART.defaultBlockState(), 3);
                    level.playSound(null, pos, SoundEvents.NETHER_WART_PLANTED, SoundSource.BLOCKS, 0.8F, 1.0F);
                    if (!maid.isCreative()) {
                        wart.shrink(1);
                        maid.getInventory().setChanged();
                    }
                    maid.swing(InteractionHand.MAIN_HAND, true);
                    DiaryManager.onWorkAction(maid, DiaryManager.WorkCategory.FARM);
                    return;
                }
            }
        }

        // 3. Till dirt / grass if holding a hoe
        if (holdingHoe) {
            for (BlockPos pos : BlockPos.betweenClosed(
                    center.offset(-WORK_RADIUS_XZ, -WORK_RADIUS_Y, -WORK_RADIUS_XZ),
                    center.offset(WORK_RADIUS_XZ, WORK_RADIUS_Y, WORK_RADIUS_XZ))) {
                BlockState state = level.getBlockState(pos);
                if ((state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT_PATH))
                        && level.getBlockState(pos.above()).isAir()) {
                    level.setBlock(pos, Blocks.FARMLAND.defaultBlockState(), 3);
                    level.playSound(null, pos, SoundEvents.HOE_TILL, SoundSource.BLOCKS, 0.8F, 1.0F);
                    if (!maid.isCreative()) {
                        held.hurtAndBreak(1, maid, EquipmentSlot.MAINHAND);
                    }
                    maid.swing(InteractionHand.MAIN_HAND, true);
                    DiaryManager.onWorkAction(maid, DiaryManager.WorkCategory.FARM);
                    return;
                }
            }
        }
    }

    private static void tickSugarCane(ServerPlayer maid) {
        ItemStack held = maid.getMainHandItem();
        boolean holdingCane = held.is(Items.SUGAR_CANE);
        boolean holdingTool = held.getItem() instanceof AxeItem || held.getItem() instanceof ShearsItem;
        if (!holdingCane && !holdingTool) {
            return;
        }

        ServerLevel level = maid.serverLevel();
        BlockPos center = maid.blockPosition();

        // 1. Harvest 2nd block and above (keep root block)
        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-WORK_RADIUS_XZ, -WORK_RADIUS_Y, -WORK_RADIUS_XZ),
                center.offset(WORK_RADIUS_XZ, WORK_RADIUS_Y + 2, WORK_RADIUS_XZ))) {
            if (level.getBlockState(pos).getBlock() instanceof SugarCaneBlock
                    && level.getBlockState(pos.below()).getBlock() instanceof SugarCaneBlock) {
                level.destroyBlock(pos, true, maid);
                if (holdingTool && !maid.isCreative()) {
                    held.hurtAndBreak(1, maid, EquipmentSlot.MAINHAND);
                }
                maid.swing(InteractionHand.MAIN_HAND, true);
                DiaryManager.onWorkAction(maid, DiaryManager.WorkCategory.FARM);
                return;
            }
        }

        // 2. Plant sugar cane if holding it
        if (holdingCane) {
            BlockState caneState = Blocks.SUGAR_CANE.defaultBlockState();
            for (BlockPos pos : BlockPos.betweenClosed(
                    center.offset(-WORK_RADIUS_XZ, -WORK_RADIUS_Y, -WORK_RADIUS_XZ),
                    center.offset(WORK_RADIUS_XZ, WORK_RADIUS_Y, WORK_RADIUS_XZ))) {
                if (level.getBlockState(pos).isAir()
                        && !(level.getBlockState(pos.below()).getBlock() instanceof SugarCaneBlock)
                        && caneState.canSurvive(level, pos)) {
                    level.setBlock(pos, caneState, 3);
                    level.playSound(null, pos, SoundEvents.GRASS_PLACE, SoundSource.BLOCKS, 0.8F, 1.0F);
                    if (!maid.isCreative()) {
                        held.shrink(1);
                    }
                    maid.swing(InteractionHand.MAIN_HAND, true);
                    DiaryManager.onWorkAction(maid, DiaryManager.WorkCategory.FARM);
                    return;
                }
            }
        }
    }

    private static void tickMelon(ServerPlayer maid) {
        ItemStack held = maid.getMainHandItem();
        if (!(held.getItem() instanceof AxeItem)) {
            return;
        }
        ServerLevel level = maid.serverLevel();
        BlockPos center = maid.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-WORK_RADIUS_XZ, -WORK_RADIUS_Y, -WORK_RADIUS_XZ),
                center.offset(WORK_RADIUS_XZ, WORK_RADIUS_Y, WORK_RADIUS_XZ))) {
            BlockState state = level.getBlockState(pos);
            if (state.is(Blocks.MELON) || state.is(Blocks.PUMPKIN)) {
                level.destroyBlock(pos, true, maid);
                if (!maid.isCreative()) {
                    held.hurtAndBreak(1, maid, EquipmentSlot.MAINHAND);
                }
                maid.swing(InteractionHand.MAIN_HAND, true);
                DiaryManager.onWorkAction(maid, DiaryManager.WorkCategory.FARM);
                return;
            }
        }
    }

    private static void tickCocoa(ServerPlayer maid) {
        ItemStack held = maid.getMainHandItem();
        boolean holdingBeans = held.is(Items.COCOA_BEANS);
        boolean holdingAxe = held.getItem() instanceof AxeItem;
        if (!holdingBeans && !holdingAxe) {
            return;
        }

        ServerLevel level = maid.serverLevel();
        BlockPos center = maid.blockPosition();

        // 1. Harvest mature cocoa pods (AGE == 2)
        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-WORK_RADIUS_XZ, -WORK_RADIUS_Y, -WORK_RADIUS_XZ),
                center.offset(WORK_RADIUS_XZ, WORK_RADIUS_Y + 2, WORK_RADIUS_XZ))) {
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof CocoaBlock && state.getValue(CocoaBlock.AGE) >= 2) {
                level.destroyBlock(pos, true, maid);
                if (holdingAxe && !maid.isCreative()) {
                    held.hurtAndBreak(1, maid, EquipmentSlot.MAINHAND);
                }
                maid.swing(InteractionHand.MAIN_HAND, true);
                DiaryManager.onWorkAction(maid, DiaryManager.WorkCategory.FARM);
                return;
            }
        }

        // 2. Replant cocoa beans on jungle logs
        ItemStack beans = holdingBeans ? held : findItemInInventory(maid, Items.COCOA_BEANS);
        if (beans.isEmpty()) {
            return;
        }
        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-WORK_RADIUS_XZ, -WORK_RADIUS_Y, -WORK_RADIUS_XZ),
                center.offset(WORK_RADIUS_XZ, WORK_RADIUS_Y + 1, WORK_RADIUS_XZ))) {
            if (!level.getBlockState(pos).isAir()) {
                continue;
            }
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                if (level.getBlockState(pos.relative(dir)).is(BlockTags.JUNGLE_LOGS)) {
                    BlockState cocoa = Blocks.COCOA.defaultBlockState().setValue(CocoaBlock.FACING, dir);
                    if (cocoa.canSurvive(level, pos)) {
                        level.setBlock(pos, cocoa, 3);
                        level.playSound(null, pos, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.8F, 1.0F);
                        if (!maid.isCreative()) {
                            beans.shrink(1);
                            maid.getInventory().setChanged();
                        }
                        maid.swing(InteractionHand.MAIN_HAND, true);
                        DiaryManager.onWorkAction(maid, DiaryManager.WorkCategory.FARM);
                        return;
                    }
                }
            }
        }
    }

    private static void tickHoney(ServerPlayer maid) {
        ItemStack held = maid.getMainHandItem();
        boolean isBottle = held.is(Items.GLASS_BOTTLE);
        boolean isShears = held.getItem() instanceof ShearsItem;
        if (!isBottle && !isShears) {
            return;
        }

        ServerLevel level = maid.serverLevel();
        BlockPos center = maid.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-WORK_RADIUS_XZ, -WORK_RADIUS_Y, -WORK_RADIUS_XZ),
                center.offset(WORK_RADIUS_XZ, WORK_RADIUS_Y + 1, WORK_RADIUS_XZ))) {
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof BeehiveBlock && state.getValue(BeehiveBlock.HONEY_LEVEL) >= 5) {
                // Reset honey level directly without angering bees
                level.setBlock(pos, state.setValue(BeehiveBlock.HONEY_LEVEL, 0), 3);
                if (isBottle) {
                    if (!maid.isCreative()) {
                        held.shrink(1);
                    }
                    giveOrDrop(maid, new ItemStack(Items.HONEY_BOTTLE));
                    level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1.0F, 1.0F);
                } else {
                    if (!maid.isCreative()) {
                        held.hurtAndBreak(1, maid, EquipmentSlot.MAINHAND);
                    }
                    giveOrDrop(maid, new ItemStack(Items.HONEYCOMB, 3));
                    level.playSound(null, pos, SoundEvents.BEEHIVE_SHEAR, SoundSource.BLOCKS, 1.0F, 1.0F);
                }
                maid.swing(InteractionHand.MAIN_HAND, true);
                DiaryManager.onWorkAction(maid, DiaryManager.WorkCategory.RANCH);
                return;
            }
        }
    }

    private static void tickGrass(ServerPlayer maid) {
        ItemStack held = maid.getMainHandItem();
        if (!(held.getItem() instanceof ShearsItem) && !(held.getItem() instanceof HoeItem)) {
            return;
        }
        ServerLevel level = maid.serverLevel();
        BlockPos center = maid.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-WORK_RADIUS_XZ, -WORK_RADIUS_Y, -WORK_RADIUS_XZ),
                center.offset(WORK_RADIUS_XZ, WORK_RADIUS_Y, WORK_RADIUS_XZ))) {
            Block block = level.getBlockState(pos).getBlock();
            if (block instanceof CropBlock) {
                continue;
            }
            if (block instanceof TallGrassBlock || block instanceof DoublePlantBlock
                    || block instanceof FlowerBlock || block instanceof DeadBushBlock) {
                level.destroyBlock(pos, true, maid);
                if (!maid.isCreative()) {
                    held.hurtAndBreak(1, maid, EquipmentSlot.MAINHAND);
                }
                maid.swing(InteractionHand.MAIN_HAND, true);
                DiaryManager.onWorkAction(maid, DiaryManager.WorkCategory.UTILITY);
                return;
            }
        }
    }

    private static void tickSnow(ServerPlayer maid) {
        ItemStack held = maid.getMainHandItem();
        if (!(held.getItem() instanceof ShovelItem)) {
            return;
        }
        ServerLevel level = maid.serverLevel();
        BlockPos center = maid.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-WORK_RADIUS_XZ, -WORK_RADIUS_Y, -WORK_RADIUS_XZ),
                center.offset(WORK_RADIUS_XZ, WORK_RADIUS_Y, WORK_RADIUS_XZ))) {
            if (level.getBlockState(pos).is(Blocks.SNOW)) {
                level.destroyBlock(pos, true, maid);
                if (!maid.isCreative()) {
                    held.hurtAndBreak(1, maid, EquipmentSlot.MAINHAND);
                }
                maid.swing(InteractionHand.MAIN_HAND, true);
                DiaryManager.onWorkAction(maid, DiaryManager.WorkCategory.UTILITY);
                return;
            }
        }
    }

    // ==================== SUPPORT & INTERACTION TASKS (7 + BOARD_GAMES) ====================

    /**
     * Feeds the master from anywhere across any distance and dimension, without holding food.
     * Uses {@link ItemStack#finishUsingItem} so food buffs (e.g. Enchanted Golden Apple, Golden Apple,
     * modded foods) and custom consume behaviors trigger properly for both master-maid and self-contract modes.
     * When the master's hunger is full but health is at or below 50% (non-creative), also feeds
     * always-edible beneficial buff foods unless the master already has their highest-tier beneficial effects.
     */
    private static void tickFeed(ServerPlayer maid, @Nullable ServerPlayer master) {
        if (master == null || !master.isAlive()) {
            return;
        }
        boolean needsFood = master.getFoodData().needsFood();
        boolean emergencyLowHp = !needsFood
                && !master.hasInfiniteMaterials()
                && master.getHealth() <= master.getMaxHealth() * 0.5F;
        if (!needsFood && !emergencyLowHp) {
            return;
        }

        Inventory inv = maid.getInventory();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty() || UNSAFE_FOODS.contains(stack.getItem())) {
                continue;
            }
            FoodProperties props = stack.getFoodProperties(master);
            if (props == null || !isSafeFoodProperties(props)) {
                continue;
            }
            if (needsFood) {
                if (props.nutrition() <= 0) {
                    continue;
                }
            } else if (!shouldFeedEmergencyBuffFood(master, props)) {
                continue;
            }

            Component foodName = stack.getHoverName().copy();
            ItemStack singleFood = stack.copyWithCount(1);
            ItemStack originalFoodRef = singleFood.copy();
            Optional<ItemStack> expectedRemainder = props.usingConvertsTo();

            stack.shrink(1);
            inv.setChanged();
            maid.inventoryMenu.broadcastChanges();

            ItemStack result = singleFood.finishUsingItem(master.serverLevel(), master);
            if (!result.isEmpty() && !ItemStack.isSameItemSameComponents(result, originalFoodRef)) {
                giveOrDrop(maid, result);
            } else if (result.isEmpty() && expectedRemainder.isPresent() && !master.hasInfiniteMaterials()) {
                giveOrDrop(maid, expectedRemainder.get().copy());
            }

            if (maid == master) {
                master.displayClientMessage(
                        Component.translatable("message.companion_contract.task.fed_self", foodName)
                                .withStyle(ChatFormatting.AQUA),
                        true
                );
            } else {
                master.displayClientMessage(
                        Component.translatable("message.companion_contract.task.fed", maid.getDisplayName(), foodName)
                                .withStyle(ChatFormatting.GREEN),
                        true
                );
            }
            FavorabilityManager.apply(maid, FavorabilityManager.Source.WORK_MEAL);
            DiaryManager.onFeedMasterWork(maid, foodName);
            MaidSpellCompat.onMaidFeedMaster(maid, master);
            return;
        }
    }

    private static boolean shouldFeedEmergencyBuffFood(ServerPlayer master, FoodProperties props) {
        if (!props.canAlwaysEat() || props.effects().isEmpty()) {
            return false;
        }
        int maxBeneficialAmp = -1;
        for (FoodProperties.PossibleEffect eff : props.effects()) {
            MobEffectInstance inst = eff.effect();
            if (inst.getEffect().value().getCategory() == MobEffectCategory.BENEFICIAL) {
                maxBeneficialAmp = Math.max(maxBeneficialAmp, inst.getAmplifier());
            }
        }
        if (maxBeneficialAmp < 0) {
            return false;
        }
        for (FoodProperties.PossibleEffect eff : props.effects()) {
            MobEffectInstance inst = eff.effect();
            if (inst.getEffect().value().getCategory() == MobEffectCategory.BENEFICIAL
                    && inst.getAmplifier() == maxBeneficialAmp) {
                MobEffectInstance active = master.getEffect(inst.getEffect());
                if (active == null || active.getAmplifier() < maxBeneficialAmp) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isSafeFoodProperties(FoodProperties props) {
        for (FoodProperties.PossibleEffect eff : props.effects()) {
            if (eff.effect().getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
                return false;
            }
        }
        return true;
    }

    private static void tickShears(ServerPlayer maid) {
        ItemStack held = maid.getMainHandItem();
        if (!(held.getItem() instanceof ShearsItem)) {
            return;
        }
        ServerLevel level = maid.serverLevel();
        AABB box = maid.getBoundingBox().inflate(ENTITY_WORK_RANGE);
        List<LivingEntity> entities = level.getEntitiesOfClass(LivingEntity.class, box, e ->
                e.isAlive() && e instanceof Shearable s && s.readyForShearing()
        );
        if (entities.isEmpty()) {
            return;
        }
        Shearable target = (Shearable) entities.get(0);
        target.shear(SoundSource.PLAYERS);
        if (!maid.isCreative()) {
            held.hurtAndBreak(1, maid, EquipmentSlot.MAINHAND);
        }
        maid.swing(InteractionHand.MAIN_HAND, true);
        DiaryManager.onWorkAction(maid, DiaryManager.WorkCategory.RANCH);
    }

    private static void tickMilk(ServerPlayer maid, long tick) {
        ItemStack held = maid.getMainHandItem();
        if (!held.is(Items.BUCKET)) {
            return;
        }
        ServerLevel level = maid.serverLevel();
        AABB box = maid.getBoundingBox().inflate(ENTITY_WORK_RANGE);
        List<Animal> animals = level.getEntitiesOfClass(Animal.class, box, e ->
                e.isAlive() && !e.isBaby() && (e instanceof Cow || e instanceof Goat)
        );
        for (Animal animal : animals) {
            Long cd = MILK_COOLDOWN_UNTIL.get(animal.getUUID());
            if (cd != null && tick < cd) {
                continue;
            }
            MILK_COOLDOWN_UNTIL.put(animal.getUUID(), tick + MILK_ENTITY_COOLDOWN_TICKS);
            if (!maid.isCreative()) {
                held.shrink(1);
            }
            giveOrDrop(maid, new ItemStack(Items.MILK_BUCKET));
            level.playSound(null, animal.getX(), animal.getY(), animal.getZ(),
                    animal instanceof Goat ? SoundEvents.GOAT_MILK : SoundEvents.COW_MILK,
                    SoundSource.NEUTRAL, 1.0F, 1.0F);
            maid.swing(InteractionHand.MAIN_HAND, true);
            DiaryManager.onWorkAction(maid, DiaryManager.WorkCategory.RANCH);
            return;
        }
    }

    private static void tickTorch(ServerPlayer maid) {
        ItemStack held = maid.getMainHandItem();
        if (!held.is(Items.TORCH)) {
            return;
        }
        ServerLevel level = maid.serverLevel();
        BlockPos center = maid.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-WORK_RADIUS_XZ, -WORK_RADIUS_Y, -WORK_RADIUS_XZ),
                center.offset(WORK_RADIUS_XZ, WORK_RADIUS_Y, WORK_RADIUS_XZ))) {
            if (!level.getBlockState(pos).isAir()) {
                continue;
            }
            BlockPos below = pos.below();
            if (!level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) {
                continue;
            }
            if (level.getBrightness(LightLayer.BLOCK, pos) <= 7) {
                level.setBlock(pos, Blocks.TORCH.defaultBlockState(), 3);
                level.playSound(null, pos, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.8F, 1.0F);
                if (!maid.isCreative()) {
                    held.shrink(1);
                }
                maid.swing(InteractionHand.MAIN_HAND, true);
                DiaryManager.onWorkAction(maid, DiaryManager.WorkCategory.UTILITY);
                return;
            }
        }
    }

    private static void tickBreed(ServerPlayer maid) {
        ItemStack held = maid.getMainHandItem();
        if (held.isEmpty()) {
            return;
        }
        ServerLevel level = maid.serverLevel();
        AABB box = maid.getBoundingBox().inflate(ENTITY_WORK_RANGE);
        List<Animal> candidates = level.getEntitiesOfClass(Animal.class, box, a ->
                a.isAlive() && a.getAge() == 0 && a.canFallInLove() && a.isFood(held)
        );
        for (Animal animal : candidates) {
            AABB mateBox = animal.getBoundingBox().inflate(8.0D);
            List<Animal> mates = level.getEntitiesOfClass(Animal.class, mateBox, other ->
                    other != animal
                            && other.isAlive()
                            && other.getClass() == animal.getClass()
                            && other.getAge() == 0
                            && (other.canFallInLove() || other.isInLove())
            );
            if (!mates.isEmpty()) {
                animal.setInLove(maid);
                if (!maid.isCreative()) {
                    held.shrink(1);
                }
                maid.swing(InteractionHand.MAIN_HAND, true);
                DiaryManager.onWorkAction(maid, DiaryManager.WorkCategory.RANCH);
                return;
            }
        }
    }

    private static void tickFishing(ServerPlayer maid, long tick) {
        ItemStack rod = maid.getMainHandItem();
        if (!(rod.getItem() instanceof FishingRodItem)) {
            return;
        }
        ServerLevel level = maid.serverLevel();

        if (maid.fishing != null) {
            FishingHook hook = maid.fishing;
            int nibble = ((FishingHookAccessor) hook).playermaid$getNibble();
            if (nibble > 0 || hook.tickCount > 600) {
                int damage = hook.retrieve(rod);
                if (!maid.isCreative() && damage > 0) {
                    rod.hurtAndBreak(damage, maid, EquipmentSlot.MAINHAND);
                }
                level.playSound(null, maid.getX(), maid.getY(), maid.getZ(),
                        SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.NEUTRAL, 1.0F, 1.0F);
                maid.swing(InteractionHand.MAIN_HAND, true);
                if (nibble > 0) {
                    DiaryManager.onWorkAction(maid, DiaryManager.WorkCategory.FISH);
                }
                NEXT_ACTION_TICK.put(maid.getUUID(), tick + 20L);
            }
            return;
        }

        Long nextAllowed = NEXT_ACTION_TICK.get(maid.getUUID());
        if (nextAllowed != null && tick < nextAllowed) {
            return;
        }
        NEXT_ACTION_TICK.put(maid.getUUID(), tick + 10L);

        BlockPos waterPos = findNearbyWater(level, maid.blockPosition(), 6);
        if (waterPos == null) {
            return;
        }

        int luck = EnchantmentHelper.getFishingLuckBonus(level, rod, maid);
        int lure = (int) EnchantmentHelper.getFishingTimeReduction(level, rod, maid);
        FishingHook hook = new FishingHook(maid, level, luck, lure);

        Vec3 target = Vec3.atCenterOf(waterPos);
        Vec3 diff = target.subtract(maid.getEyePosition());
        double horiz = Math.sqrt(diff.x * diff.x + diff.z * diff.z);
        hook.shoot(diff.x, diff.y + horiz * 0.2D + 0.4D, diff.z, 0.9F, 0.5F);
        level.addFreshEntity(hook);

        level.playSound(null, maid.getX(), maid.getY(), maid.getZ(),
                SoundEvents.FISHING_BOBBER_THROW, SoundSource.NEUTRAL, 0.5F, 0.4F / (maid.getRandom().nextFloat() * 0.4F + 0.8F));
        maid.swing(InteractionHand.MAIN_HAND, true);
    }

    @Nullable
    private static BlockPos findNearbyWater(ServerLevel level, BlockPos center, int radius) {
        BlockPos best = null;
        double bestDistSqr = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-radius, -3, -radius),
                center.offset(radius, 2, radius))) {
            if (level.getFluidState(pos).is(FluidTags.WATER) && level.getBlockState(pos.above()).isAir()) {
                double d = pos.distSqr(center);
                if (d < bestDistSqr) {
                    bestDistSqr = d;
                    best = pos.immutable();
                }
            }
        }
        return best;
    }

    private static void tickExtinguishing(ServerPlayer maid, @Nullable UUID masterUuid) {
        ItemStack held = maid.getMainHandItem();
        if (!held.is(InitItems.EXTINGUISHER.get())) {
            return;
        }
        ServerLevel level = maid.serverLevel();

        // 1. Extinguish burning friendly entities (self, master, same-master maids)
        AABB box = maid.getBoundingBox().inflate(ENTITY_WORK_RANGE);
        List<LivingEntity> burningAllies = level.getEntitiesOfClass(LivingEntity.class, box, e ->
                e.isAlive() && e.isOnFire() && isFriendlyEntity(maid, masterUuid, e)
        );
        if (!burningAllies.isEmpty()) {
            LivingEntity ally = burningAllies.get(0);
            ally.clearFire();
            level.playSound(null, ally.getX(), ally.getY(), ally.getZ(),
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.7F, 1.4F);
            level.sendParticles(ParticleTypes.SMOKE, ally.getX(), ally.getY() + 0.8D, ally.getZ(),
                    12, 0.3D, 0.4D, 0.3D, 0.05D);
            if (!maid.isCreative()) {
                held.hurtAndBreak(1, maid, EquipmentSlot.MAINHAND);
            }
            maid.swing(InteractionHand.MAIN_HAND, true);
            DiaryManager.onWorkAction(maid, DiaryManager.WorkCategory.UTILITY);
            return;
        }

        // 2. Extinguish nearby fire blocks
        BlockPos center = maid.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-5, -2, -5),
                center.offset(5, 3, 5))) {
            if (level.getBlockState(pos).getBlock() instanceof BaseFireBlock) {
                level.removeBlock(pos, false);
                level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.6F, 1.4F);
                level.sendParticles(ParticleTypes.LARGE_SMOKE,
                        pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
                        6, 0.25D, 0.25D, 0.25D, 0.02D);
                if (!maid.isCreative()) {
                    held.hurtAndBreak(1, maid, EquipmentSlot.MAINHAND);
                }
                maid.swing(InteractionHand.MAIN_HAND, true);
                DiaryManager.onWorkAction(maid, DiaryManager.WorkCategory.UTILITY);
                return;
            }
        }
    }

    // ==================== HELPERS ====================

    private static int getEnchantLevel(ServerLevel level, ItemStack stack, ResourceKey<Enchantment> key) {
        Optional<Holder.Reference<Enchantment>> holder = level.registryAccess()
                .lookupOrThrow(Registries.ENCHANTMENT)
                .get(key);
        return holder.map(h -> EnchantmentHelper.getItemEnchantmentLevel(h, stack)).orElse(0);
    }

    private static ItemStack findAmmo(ServerPlayer player, Predicate<ItemStack> predicate) {
        ItemStack offhand = player.getOffhandItem();
        if (!offhand.isEmpty() && predicate.test(offhand)) {
            return offhand;
        }
        Inventory inv = player.getInventory();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && predicate.test(stack)) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    private static ItemStack findItemInInventory(ServerPlayer player, Item target) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && stack.is(target)) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    private static boolean isFarmSeed(ItemStack stack) {
        return stack.is(Items.WHEAT_SEEDS)
                || stack.is(Items.CARROT)
                || stack.is(Items.POTATO)
                || stack.is(Items.BEETROOT_SEEDS)
                || stack.is(Items.NETHER_WART);
    }

    private static ItemStack findSeedInHandOrInv(ServerPlayer player, boolean netherWartOnly) {
        ItemStack main = player.getMainHandItem();
        if (netherWartOnly ? main.is(Items.NETHER_WART) : getCropBlockForSeed(main) != null) {
            return main;
        }
        Inventory inv = player.getInventory();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (netherWartOnly ? stack.is(Items.NETHER_WART) : getCropBlockForSeed(stack) != null) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    @Nullable
    private static Block getCropBlockForSeed(ItemStack stack) {
        if (stack.is(Items.WHEAT_SEEDS)) {
            return Blocks.WHEAT;
        }
        if (stack.is(Items.CARROT)) {
            return Blocks.CARROTS;
        }
        if (stack.is(Items.POTATO)) {
            return Blocks.POTATOES;
        }
        if (stack.is(Items.BEETROOT_SEEDS)) {
            return Blocks.BEETROOTS;
        }
        return null;
    }

    private static void giveOrDrop(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        ItemStack copy = stack.copy();
        if (!player.getInventory().add(copy) || !copy.isEmpty()) {
            player.drop(copy, false);
        }
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
    }

    public static void clearForPlayer(UUID uuid) {
        NEXT_ACTION_TICK.remove(uuid);
        TaCZCompat.clearForPlayer(uuid);
        MaidSpellCompat.clearForPlayer(uuid);
    }

    public static void clearAll() {
        NEXT_ACTION_TICK.clear();
        MILK_COOLDOWN_UNTIL.clear();
        TaCZCompat.clearAll();
        MaidSpellCompat.clearAll();
    }
}
