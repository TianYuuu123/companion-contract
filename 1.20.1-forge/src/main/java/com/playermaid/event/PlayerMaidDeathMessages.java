package com.playermaid.event;

import com.playermaid.capability.MaidRelationData;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Builds light-hearted, slightly clumsy and witty custom death broadcast messages
 * for contracted player maids and Water Mirror self-contracted players.
 */
public final class PlayerMaidDeathMessages {

    private static final String[] FALL_KEYS = {
            "death.companion_contract.fall.1",
            "death.companion_contract.fall.2"
    };

    private static final String[] PROJECTILE_KEYS = {
            "death.companion_contract.projectile.1",
            "death.companion_contract.projectile.2"
    };

    private static final String[] MELEE_KEYS = {
            "death.companion_contract.melee.1",
            "death.companion_contract.melee.2",
            "death.companion_contract.melee.3"
    };

    private PlayerMaidDeathMessages() {
    }

    public static Component buildDeathMessage(ServerPlayer maid, DamageSource source, MaidRelationData relation) {
        Component subject = buildSubject(maid, relation);
        Component attacker = resolveAttackerName(maid, source);
        RandomSource random = maid.getRandom();

        // 1. Fall / Stalagmite
        if (source.is(DamageTypes.FALL) || source.is(DamageTypes.STALAGMITE)) {
            if (attacker != null) {
                return Component.translatable("death.companion_contract.fall.attacker", subject, attacker);
            }
            return Component.translatable(pick(random, FALL_KEYS), subject);
        }

        // 2. Lava
        if (source.is(DamageTypes.LAVA)) {
            return Component.translatable("death.companion_contract.lava", subject);
        }

        // 3. Fire
        if (source.is(DamageTypes.IN_FIRE) || source.is(DamageTypes.ON_FIRE)) {
            return Component.translatable("death.companion_contract.fire", subject);
        }

        // 4. Magma block (hot floor)
        if (source.is(DamageTypes.HOT_FLOOR)) {
            return Component.translatable("death.companion_contract.hot_floor", subject);
        }

        // 5. Drowning
        if (source.is(DamageTypes.DROWN)) {
            return Component.translatable("death.companion_contract.drown", subject);
        }

        // 6. Explosion / Bad respawn point
        if (source.is(DamageTypes.EXPLOSION)
                || source.is(DamageTypes.PLAYER_EXPLOSION)
                || source.is(DamageTypes.BAD_RESPAWN_POINT)
                || source.is(DamageTypeTags.IS_EXPLOSION)) {
            if (attacker != null) {
                return Component.translatable("death.companion_contract.explosion.attacker", subject, attacker);
            }
            return Component.translatable("death.companion_contract.explosion", subject);
        }

        // 7. Void
        if (source.is(DamageTypes.FELL_OUT_OF_WORLD)) {
            return Component.translatable("death.companion_contract.void", subject);
        }

        // 8. Starve
        if (source.is(DamageTypes.STARVE)) {
            return Component.translatable("death.companion_contract.starve", subject);
        }

        // 9. Suffocation in wall
        if (source.is(DamageTypes.IN_WALL)) {
            return Component.translatable("death.companion_contract.in_wall", subject);
        }

        // 10. Entity cramming
        if (source.is(DamageTypes.CRAMMING)) {
            return Component.translatable("death.companion_contract.cramming", subject);
        }

        // 11. Falling block / anvil / stalactite
        if (source.is(DamageTypes.FALLING_BLOCK)
                || source.is(DamageTypes.FALLING_ANVIL)
                || source.is(DamageTypes.FALLING_STALACTITE)) {
            return Component.translatable("death.companion_contract.falling_block", subject);
        }

        // 12. Cactus
        if (source.is(DamageTypes.CACTUS)) {
            return Component.translatable("death.companion_contract.cactus", subject);
        }

        // 13. Sweet berry bush
        if (source.is(DamageTypes.SWEET_BERRY_BUSH)) {
            return Component.translatable("death.companion_contract.sweet_berry_bush", subject);
        }

        // 14. Magic / Potion / Dragon breath
        if (source.is(DamageTypes.MAGIC)
                || source.is(DamageTypes.INDIRECT_MAGIC)
                || source.is(DamageTypes.DRAGON_BREATH)) {
            return Component.translatable("death.companion_contract.magic", subject);
        }

        // 15. Wither
        if (source.is(DamageTypes.WITHER)) {
            return Component.translatable("death.companion_contract.wither", subject);
        }

        // 16. Warden sonic boom
        if (source.is(DamageTypes.SONIC_BOOM)) {
            if (attacker != null) {
                return Component.translatable("death.companion_contract.sonic_boom", subject, attacker);
            }
            return Component.translatable("death.companion_contract.generic", subject);
        }

        // 17. Lightning bolt
        if (source.is(DamageTypes.LIGHTNING_BOLT)) {
            return Component.translatable("death.companion_contract.lightning_bolt", subject);
        }

        // 18. Powder snow freeze
        if (source.is(DamageTypes.FREEZE)) {
            return Component.translatable("death.companion_contract.freeze", subject);
        }

        // 19. Elytra wall collision
        if (source.is(DamageTypes.FLY_INTO_WALL)) {
            return Component.translatable("death.companion_contract.fly_into_wall", subject);
        }

        // 20. Projectiles (arrows, tridents, danmaku, etc.) with attacker
        if (source.is(DamageTypeTags.IS_PROJECTILE) && attacker != null) {
            return Component.translatable(pick(random, PROJECTILE_KEYS), subject, attacker);
        }

        // 21. Melee / direct mob or player attack / sting / thorns with attacker
        if (attacker != null && (source.is(DamageTypes.MOB_ATTACK)
                || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO)
                || source.is(DamageTypes.PLAYER_ATTACK)
                || source.is(DamageTypes.STING)
                || source.is(DamageTypes.THORNS))) {
            return Component.translatable(pick(random, MELEE_KEYS), subject, attacker);
        }

        // 22. Generic fallbacks
        if (attacker != null) {
            return Component.translatable("death.companion_contract.generic.attacker", subject, attacker);
        }
        return Component.translatable("death.companion_contract.generic", subject);
    }

    private static Component buildSubject(ServerPlayer maid, MaidRelationData relation) {
        if (relation.isSelfContract(maid)) {
            return Component.translatable("death.companion_contract.subject.self", maid.getDisplayName());
        }
        Component masterName = resolveMasterDisplayName(maid, relation);
        return Component.translatable("death.companion_contract.subject.maid", masterName, maid.getDisplayName());
    }

    private static Component resolveMasterDisplayName(ServerPlayer maid, MaidRelationData relation) {
        UUID masterUuid = relation.masterUuid().orElse(null);
        MinecraftServer server = maid.getServer();
        if (server != null && masterUuid != null) {
            ServerPlayer onlineMaster = server.getPlayerList().getPlayer(masterUuid);
            if (onlineMaster != null) {
                return onlineMaster.getDisplayName();
            }
        }
        if (!relation.masterName().isEmpty()) {
            return Component.literal(relation.masterName());
        }
        return Component.literal(masterUuid != null ? masterUuid.toString().substring(0, 8) : "???");
    }

    @Nullable
    private static Component resolveAttackerName(ServerPlayer maid, DamageSource source) {
        Entity attacker = source.getEntity();
        if (attacker == null || attacker == maid) {
            attacker = maid.getKillCredit();
        }
        if (attacker == null || attacker == maid) {
            return null;
        }
        return attacker.getDisplayName();
    }

    private static String pick(RandomSource random, String[] keys) {
        return keys[random.nextInt(keys.length)];
    }
}
