package com.playermaid.compat.relics;

import com.playermaid.capability.MaidRelationData;
import com.playermaid.config.CompanionCommonConfig;
import com.playermaid.relation.MaidRelationManager;
import it.hurts.sskirillss.relics.init.ItemRegistry;
import it.hurts.sskirillss.relics.items.relics.base.IRelicItem;
import it.hurts.sskirillss.relics.utils.EntityUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Relics 1.20.1 (0.8.0.13) Hunter Belt soft-dependency bridge.
 * <p>
 * In Relics 1.20.1, {@code HunterBeltItem$HunterBeltEvents#onLivingDamage} strictly checks
 * {@code attacker instanceof TamableAnimal}, skipping {@link net.minecraft.world.entity.player.Player}.
 * This bridge faithfully reproduces the exact Hunter Belt training damage multiplier and XP spread
 * for contracted player maids and Water Mirror self-contracted players without double-stacking.
 * <p>
 * Loaded ONLY when {@link RelicsCompat#isLoaded()} is {@code true}.
 */
public final class RelicsCompatInner {

    private static final int MAX_MASTER_SEARCH_DEPTH = 16;

    private static boolean eventsRegistered = false;

    private RelicsCompatInner() {
    }

    static void registerEvents() {
        if (eventsRegistered) {
            return;
        }
        eventsRegistered = true;
        MinecraftForge.EVENT_BUS.register(new RelicsEventHandler());
    }

    public static final class RelicsEventHandler {

        @SubscribeEvent
        public void onLivingHurt(LivingHurtEvent event) {
            if (event.isCanceled() || event.getAmount() <= 0.0F) {
                return;
            }
            if (!(event.getSource().getEntity() instanceof ServerPlayer maid)) {
                return;
            }

            MaidRelationData relation = MaidRelationManager.getRelation(maid);
            if (!relation.hasMaster()) {
                return;
            }

            boolean isSelfContract = relation.isSelfContract(maid);
            if (isSelfContract) {
                if (!CompanionCommonConfig.isTreatSelfContractAsOwnable()) {
                    return;
                }
            } else if (!CompanionCommonConfig.isTreatPlayerMaidAsOwnable()) {
                return;
            }

            LivingEntity victim = event.getEntity();
            UUID directMasterUuid = relation.masterUuid().orElse(null);
            if (victim == null || MaidRelationManager.isFriendlyEntity(maid, directMasterUuid, victim)) {
                return;
            }

            Item hunterBelt = ItemRegistry.HUNTER_BELT.get();

            // Self-contract: check self directly
            if (isSelfContract) {
                applyHunterBeltIfEquipped(event, maid, hunterBelt);
                return;
            }

            // Regular player maid: search direct master first, then walk up multi-level master hierarchy
            // for the nearest online same-dimension superior master wearing Hunter Belt (apply at most once).
            MinecraftServer server = maid.getServer();
            if (server == null || directMasterUuid == null) {
                return;
            }

            Set<UUID> visited = new HashSet<>();
            visited.add(maid.getUUID());
            UUID candidateUuid = directMasterUuid;
            int depth = 0;

            while (candidateUuid != null && depth < MAX_MASTER_SEARCH_DEPTH && visited.add(candidateUuid)) {
                ServerPlayer candidate = server.getPlayerList().getPlayer(candidateUuid);
                if (candidate != null
                        && candidate.isAlive()
                        && candidate.level() == maid.level()
                        && applyHunterBeltIfEquipped(event, candidate, hunterBelt)) {
                    return;
                }
                UUID nextMaster = MaidRelationManager.getDirectMasterUuid(server, candidateUuid);
                if (nextMaster == null || nextMaster.equals(candidateUuid)) {
                    break;
                }
                candidateUuid = nextMaster;
                depth++;
            }
        }

        private static boolean applyHunterBeltIfEquipped(LivingHurtEvent event, ServerPlayer owner, Item hunterBelt) {
            ItemStack beltStack = EntityUtils.findEquippedCurio(owner, hunterBelt);
            if (beltStack != null && !beltStack.isEmpty() && beltStack.getItem() instanceof IRelicItem relic) {
                relic.spreadExperience(owner, beltStack, 1);
                double damageMultiplier = relic.getAbilityValue(beltStack, "training", "damage");
                if (damageMultiplier > 0.0D) {
                    event.setAmount((float) (event.getAmount() * damageMultiplier));
                }
                return true;
            }
            return false;
        }
    }
}
