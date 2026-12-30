package com.playermaid.item;

import com.playermaid.relation.MaidRelationManager;
import com.playermaid.wish.WishManager;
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
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Star Wish Ema (星愿绘马): shrine-style wooden wishing plaque allowing contracted player maids
 * (and Water Mirror self-contracted players) to hang wishes, and masters to view & fulfill them.
 */
public class StarWishEmaItem extends Item {

    private static volatile Supplier<@Nullable Player> clientPlayerLookup = () -> null;
    private static volatile Predicate<Player> clientPlayerMasterLookup = player -> false;

    public StarWishEmaItem(Properties properties) {
        super(properties);
    }

    public static void setClientTooltipLookups(
            Supplier<@Nullable Player> playerLookup,
            Predicate<Player> playerMasterLookup
    ) {
        clientPlayerLookup = playerLookup != null ? playerLookup : () -> null;
        clientPlayerMasterLookup = playerMasterLookup != null ? playerMasterLookup : player -> false;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide()) {
            return InteractionResultHolder.sidedSuccess(stack, true);
        }
        if (player instanceof ServerPlayer serverPlayer) {
            WishManager.openFromItem(serverPlayer, serverPlayer.isShiftKeyDown());
        }
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            List<Component> tooltipComponents,
            TooltipFlag tooltipFlag
    ) {
        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);

        tooltipComponents.add(Component.translatable("tooltip.companion_contract.star_wish_ema.desc")
                .withStyle(ChatFormatting.GRAY));

        Player viewer = clientPlayerLookup.get();
        if (viewer != null) {
            boolean selfContract = MaidRelationManager.isSelfContract(viewer);
            boolean isMaid = !selfContract && MaidRelationManager.getRelation(viewer).hasMaster();
            boolean isMasterOfPlayerMaid = clientPlayerMasterLookup.test(viewer);

            if (selfContract) {
                tooltipComponents.add(Component.translatable("tooltip.companion_contract.star_wish_ema.use_self")
                        .withStyle(ChatFormatting.AQUA));
            } else if (isMaid) {
                tooltipComponents.add(Component.translatable("tooltip.companion_contract.star_wish_ema.use_maid")
                        .withStyle(ChatFormatting.LIGHT_PURPLE));
                if (isMasterOfPlayerMaid) {
                    tooltipComponents.add(Component.translatable("tooltip.companion_contract.star_wish_ema.use_sneak_master")
                            .withStyle(ChatFormatting.GOLD));
                }
            } else if (isMasterOfPlayerMaid) {
                tooltipComponents.add(Component.translatable("tooltip.companion_contract.star_wish_ema.use_master")
                        .withStyle(ChatFormatting.GOLD));
            } else {
                tooltipComponents.add(Component.translatable("tooltip.companion_contract.star_wish_ema.use_maid")
                        .withStyle(ChatFormatting.YELLOW));
            }
        } else {
            tooltipComponents.add(Component.translatable("tooltip.companion_contract.star_wish_ema.use_maid")
                    .withStyle(ChatFormatting.YELLOW));
        }

        tooltipComponents.add(Component.translatable("tooltip.companion_contract.star_wish_ema.expire_hint")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
