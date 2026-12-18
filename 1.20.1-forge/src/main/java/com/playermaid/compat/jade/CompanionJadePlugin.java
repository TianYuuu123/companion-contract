package com.playermaid.compat.jade;

import com.playermaid.PlayerMaidMod;
import com.playermaid.capability.MaidRelationData;
import com.playermaid.favorability.FavorabilityManager;
import com.playermaid.network.ClientPacketHandlers;
import com.playermaid.relation.MaidRelationManager;
import com.playermaid.task.PlayerMaidTask;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

/**
 * Optional Jade (WAILA) soft-dependency plugin displaying contracted player maid details
 * (master / Water Mirror self-contract, task, working state, favorability level, and next-level points)
 * in a style consistent with Touhou Little Maid's native MaidProvider.
 * <p>
 * Strictly isolated: no class outside {@code com.playermaid.compat.jade} references {@code snownee.jade.*}.
 */
@WailaPlugin(PlayerMaidMod.MODID)
public final class CompanionJadePlugin implements IWailaPlugin {

    public static final ResourceLocation UID =
            new ResourceLocation(PlayerMaidMod.MODID, "player_maid");

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerEntityComponent(new PlayerMaidProvider(), Player.class);
    }

    private static final class PlayerMaidProvider implements IEntityComponentProvider {

        @Override
        public void appendTooltip(ITooltip tooltip, EntityAccessor accessor, IPluginConfig config) {
            if (!(accessor.getEntity() instanceof Player player)) {
                return;
            }
            MaidRelationData relation = MaidRelationManager.getRelation(player);
            if (!relation.hasMaster()) {
                MaidRelationData cached = ClientPacketHandlers.getCachedRelation(player.getUUID());
                if (cached != null) {
                    relation = cached;
                }
            }
            if (!relation.hasMaster()) {
                return;
            }

            // 1. Ownership line (Water Mirror Self-Contract vs Master)
            if (relation.isSelfContract(player)) {
                tooltip.add(Component.translatable("jade.companion_contract.self_contract")
                        .withStyle(ChatFormatting.AQUA));
            } else {
                tooltip.add(Component.translatable("jade.companion_contract.master", relation.masterName())
                        .withStyle(ChatFormatting.WHITE));
            }

            // 2. Current task (reuses native Touhou Little Maid prefix key)
            tooltip.add(Component.translatable("top.touhou_little_maid.entity_maid.task")
                    .append(Component.translatable(relation.task().getTranslationKey())));

            // 3. Schedule / working status (reuses native Touhou Little Maid prefix key)
            tooltip.add(Component.translatable("top.touhou_little_maid.entity_maid.schedule")
                    .append(Component.translatable(relation.task() == PlayerMaidTask.IDLE
                            ? "jade.companion_contract.idle"
                            : "jade.companion_contract.working")));

            // 4. Favorability level & 5. Remaining points to next level (reuses native TLM keys)
            int favorability = relation.favorability();
            int level = FavorabilityManager.getLevel(favorability);
            int remaining = FavorabilityManager.getRemainingToNextLevel(favorability);
            tooltip.add(Component.translatable("top.touhou_little_maid.entity_maid.favorability", level));
            tooltip.add(Component.translatable("top.touhou_little_maid.entity_maid.nex_favorability_point", remaining));
        }

        @Override
        public ResourceLocation getUid() {
            return UID;
        }
    }
}
