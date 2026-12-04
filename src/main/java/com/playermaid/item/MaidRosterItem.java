package com.playermaid.item;

import com.playermaid.relation.MaidRelationManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Maid Roster item:
 * - Sneak + right-click a block: record the block position and dimension as the selected anchor.
 * - Normal right-click: open the Maid Roster & activity range management UI.
 */
public class MaidRosterItem extends Item {

    private static final String TAG_SELECTED_X = "SelectedX";
    private static final String TAG_SELECTED_Y = "SelectedY";
    private static final String TAG_SELECTED_Z = "SelectedZ";
    private static final String TAG_SELECTED_DIM = "SelectedDim";

    public record SelectedAnchor(BlockPos pos, ResourceLocation dimension) {
    }

    public MaidRosterItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || !player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }

        Level level = context.getLevel();
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
            BlockPos pos = context.getClickedPos().immutable();
            ResourceLocation dim = level.dimension().location();
            ItemStack stack = context.getItemInHand();

            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
                tag.putInt(TAG_SELECTED_X, pos.getX());
                tag.putInt(TAG_SELECTED_Y, pos.getY());
                tag.putInt(TAG_SELECTED_Z, pos.getZ());
                tag.putString(TAG_SELECTED_DIM, dim.toString());
            });
            MaidRelationManager.setSelectedAnchor(serverPlayer, pos, dim);

            serverPlayer.displayClientMessage(
                    Component.translatable("message.companion_contract.roster.pos_selected",
                            pos.getX(), pos.getY(), pos.getZ(), dim.toString())
                            .withStyle(ChatFormatting.AQUA),
                    true
            );
        }

        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand usedHand) {
        ItemStack stack = player.getItemInHand(usedHand);
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
            MaidRelationManager.openMaidRoster(serverPlayer, stack);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Nullable
    public static SelectedAnchor readSelectedAnchor(ItemStack stack) {
        CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
        if (customData == null) {
            return null;
        }
        CompoundTag tag = customData.copyTag();
        if (!tag.contains(TAG_SELECTED_X, Tag.TAG_INT)
                || !tag.contains(TAG_SELECTED_Y, Tag.TAG_INT)
                || !tag.contains(TAG_SELECTED_Z, Tag.TAG_INT)
                || !tag.contains(TAG_SELECTED_DIM, Tag.TAG_STRING)) {
            return null;
        }
        ResourceLocation dim = ResourceLocation.tryParse(tag.getString(TAG_SELECTED_DIM));
        if (dim == null) {
            return null;
        }
        BlockPos pos = new BlockPos(
                tag.getInt(TAG_SELECTED_X),
                tag.getInt(TAG_SELECTED_Y),
                tag.getInt(TAG_SELECTED_Z)
        );
        return new SelectedAnchor(pos, dim);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        tooltipComponents.add(Component.translatable("tooltip.companion_contract.maid_roster")
                .withStyle(ChatFormatting.GRAY));
        tooltipComponents.add(Component.translatable("tooltip.companion_contract.maid_roster.pick")
                .withStyle(ChatFormatting.DARK_GRAY));

        SelectedAnchor anchor = readSelectedAnchor(stack);
        if (anchor != null) {
            tooltipComponents.add(Component.translatable(
                    "tooltip.companion_contract.maid_roster.selected",
                    anchor.pos().getX(),
                    anchor.pos().getY(),
                    anchor.pos().getZ(),
                    anchor.dimension().toString()
            ).withStyle(ChatFormatting.AQUA));
        }

        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
    }
}
