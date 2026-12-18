package com.playermaid.item;

import com.playermaid.diary.DiaryManager;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Teatime Diary: when equipped in an unlocked player maid bauble slot,
 * automatically records each day's adventures and writes a diary entry at day rollover.
 * Right-clicking while held opens the player maid's own diary book UI.
 */
public class TeatimeDiaryItem extends Item {

    public TeatimeDiaryItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand usedHand) {
        ItemStack stack = player.getItemInHand(usedHand);
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
            if (MaidRelationManager.getRelation(serverPlayer).hasMaster()) {
                DiaryManager.openDiaryForViewer(serverPlayer, serverPlayer.getUUID(), false);
            } else {
                serverPlayer.displayClientMessage(
                        Component.translatable("message.companion_contract.diary.only_maid")
                                .withStyle(ChatFormatting.YELLOW),
                        true
                );
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        tooltipComponents.add(Component.translatable("tooltip.companion_contract.teatime_diary.1")
                .withStyle(ChatFormatting.GRAY));
        tooltipComponents.add(Component.translatable("tooltip.companion_contract.teatime_diary.2")
                .withStyle(ChatFormatting.DARK_GRAY));
        super.appendHoverText(stack, level, tooltipComponents, tooltipFlag);
    }
}
