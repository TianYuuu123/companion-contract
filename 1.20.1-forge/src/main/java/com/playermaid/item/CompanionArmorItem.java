package com.playermaid.item;

import com.playermaid.client.model.CompanionArmorModel;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.ChatFormatting;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Custom 3D-modeled netherite-tier armor item for the 3 Companion Contract sets (1.20.1 Forge).
 * Uses a single unified 128x128 texture sheet per set (bypassing vanilla _layer_1/_layer_2 split)
 * and displays live set count, identity resonance, 2/4-piece effects, and headband/cat-ear swap hints.
 */
public class CompanionArmorItem extends ArmorItem {

    private static volatile Supplier<@Nullable Player> clientPlayerLookup = () -> null;
    private static volatile Predicate<Player> clientMasterIdentityLookup = player -> false;

    private final CompanionArmorSet armorSet;
    private final boolean catEarVariant;

    public CompanionArmorItem(
            ArmorMaterial material,
            Type type,
            CompanionArmorSet armorSet,
            boolean catEarVariant
    ) {
        super(
                material,
                type,
                new Item.Properties()
                        .fireResistant()
                        .rarity(Rarity.EPIC)
        );
        this.armorSet = armorSet;
        this.catEarVariant = catEarVariant;
    }

    public static void setClientTooltipLookups(
            Supplier<@Nullable Player> playerLookup,
            Predicate<Player> masterIdentityLookup
    ) {
        clientPlayerLookup = playerLookup != null ? playerLookup : () -> null;
        clientMasterIdentityLookup = masterIdentityLookup != null ? masterIdentityLookup : player -> false;
    }

    public CompanionArmorSet getArmorSet() {
        return this.armorSet;
    }

    public boolean isCatEarVariant() {
        return this.catEarVariant;
    }

    public boolean supportsStyleSwap() {
        return this.type == Type.HELMET
                && (this.armorSet == CompanionArmorSet.OATH_MAID || this.armorSet == CompanionArmorSet.WATER_MIRROR);
    }

    @Override
    @Nullable
    public String getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, String type) {
        return this.armorSet.getTexturePath();
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            @Override
            public @NotNull HumanoidModel<?> getHumanoidArmorModel(
                    LivingEntity livingEntity,
                    ItemStack itemStack,
                    EquipmentSlot equipmentSlot,
                    HumanoidModel<?> original
            ) {
                CompanionArmorModel model = CompanionArmorModel.getBakedModel(CompanionArmorItem.this.armorSet);
                model.configureForSlot(equipmentSlot, CompanionArmorItem.this.catEarVariant);
                return model;
            }
        });
    }

    public static int countWornPieces(@Nullable Player player, CompanionArmorSet set) {
        if (player == null || set == null) {
            return 0;
        }
        int count = 0;
        for (EquipmentSlot slot : new EquipmentSlot[]{
                EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
        }) {
            ItemStack stack = player.getItemBySlot(slot);
            if (stack.getItem() instanceof CompanionArmorItem armor && armor.getArmorSet() == set) {
                count++;
            }
        }
        return count;
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            @Nullable Level level,
            List<Component> tooltipComponents,
            TooltipFlag tooltipFlag
    ) {
        super.appendHoverText(stack, level, tooltipComponents, tooltipFlag);

        Player viewer = clientPlayerLookup.get();
        int worn = countWornPieces(viewer, this.armorSet);
        boolean identityActive = isClientIdentityActive(viewer, this.armorSet);

        tooltipComponents.add(Component.translatable(
                "tooltip.companion_contract.armor.set_header",
                Component.translatable(this.armorSet.getSetNameKey()),
                worn
        ).withStyle(this.armorSet.getAccentColor()));

        if (identityActive) {
            tooltipComponents.add(Component.translatable(
                    "tooltip.companion_contract.armor.resonance_active"
            ).withStyle(ChatFormatting.GREEN));
        } else {
            tooltipComponents.add(Component.translatable(
                    "tooltip.companion_contract.armor.resonance_inactive",
                    Component.translatable(this.armorSet.getIdentityRequirementKey())
            ).withStyle(ChatFormatting.GRAY));
        }

        boolean twoActive = identityActive && worn >= 2;
        boolean fourActive = identityActive && worn >= 4;

        tooltipComponents.add(Component.translatable(this.armorSet.getTwoPieceBonusKey())
                .withStyle(twoActive ? ChatFormatting.YELLOW : ChatFormatting.DARK_GRAY));
        tooltipComponents.add(Component.translatable(this.armorSet.getFourPieceBonusKey())
                .withStyle(fourActive ? ChatFormatting.GOLD : ChatFormatting.DARK_GRAY));

        if (this.supportsStyleSwap()) {
            tooltipComponents.add(Component.translatable("tooltip.companion_contract.armor.helmet_swap_hint")
                    .withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC));
        }
    }

    private static boolean isClientIdentityActive(@Nullable Player viewer, CompanionArmorSet set) {
        if (viewer == null) {
            return false;
        }
        return switch (set) {
            case CONTRACT_MASTER -> clientMasterIdentityLookup.test(viewer);
            case OATH_MAID -> MaidRelationManager.getRelation(viewer).hasMaster()
                    && !MaidRelationManager.isSelfContract(viewer);
            case WATER_MIRROR -> MaidRelationManager.isSelfContract(viewer);
        };
    }
}
