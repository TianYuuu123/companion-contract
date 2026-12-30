package com.playermaid.menu;

import com.mojang.datafixers.util.Pair;
import com.playermaid.relation.MaidRelationManager;
import com.playermaid.voice.PlayerMaidVoiceManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Container menu binding a maid player's real inventory (4 armor, 1 offhand, 36 slots)
 * together with the master's 36-slot inventory.
 */
public class PlayerMaidMenu extends AbstractPlayerMaidMenu {

    public static final int MAID_ARMOR_START = 0;
    public static final int MAID_ARMOR_END = 4; // exclusive: 0=HEAD, 1=CHEST, 2=LEGS, 3=FEET
    public static final int MAID_OFFHAND_INDEX = 4;
    public static final int MAID_INV_START = 5;
    public static final int MAID_MAIN_END = 32; // 5..31 (27 slots)
    public static final int MAID_INV_END = 41;  // 32..40 (9 hotbar slots)

    public static final int MASTER_INV_START = 41;
    public static final int MASTER_MAIN_END = 68; // 41..67 (27 slots)
    public static final int MASTER_INV_END = 77;  // 68..76 (9 hotbar slots)

    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,
            EquipmentSlot.FEET
    };

    private static final ResourceLocation[] EMPTY_ARMOR_ICONS = {
            InventoryMenu.EMPTY_ARMOR_SLOT_HELMET,
            InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE,
            InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS,
            InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS
    };

    // Indices inside Player Inventory container: 39=head, 38=chest, 37=legs, 36=feet, 40=offhand
    private static final int[] ARMOR_CONTAINER_INDICES = {39, 38, 37, 36};
    private static final int OFFHAND_CONTAINER_INDEX = 40;

    /**
     * Client-side constructor invoked by {@link net.minecraftforge.common.extensions.IForgeMenuType}.
     */
    public PlayerMaidMenu(int containerId, Inventory masterInventory, FriendlyByteBuf extraData) {
        this(containerId, masterInventory, readExtraData(extraData));
    }

    private PlayerMaidMenu(int containerId, Inventory masterInventory, ExtraMenuData extra) {
        this(containerId, masterInventory, resolveMaid(masterInventory.player, extra.entityId()), extra);
    }

    /**
     * Server-side (and shared) constructor.
     */
    public PlayerMaidMenu(int containerId, Inventory masterInventory, @Nullable Player maidPlayer) {
        this(
                containerId,
                masterInventory,
                maidPlayer,
                new ExtraMenuData(
                        maidPlayer != null ? maidPlayer.getId() : -1,
                        maidPlayer != null ? maidPlayer.getUUID() : null,
                        maidPlayer != null ? maidPlayer.getGameProfile().getName() : "-",
                        maidPlayer != null ? MaidRelationManager.getRelation(maidPlayer).masterName() : "",
                        maidPlayer != null && MaidRelationManager.isSelfContract(maidPlayer),
                        maidPlayer == null || MaidRelationManager.getRelation(maidPlayer).voiceEnabled(),
                        maidPlayer != null ? MaidRelationManager.getRelation(maidPlayer).soundPackId() : "",
                        PlayerMaidVoiceManager.hasAvailableTtsSite()
                )
        );
    }

    private PlayerMaidMenu(int containerId, Inventory masterInventory, @Nullable Player maidPlayer, ExtraMenuData extra) {
        super(ModMenus.PLAYER_MAID_MENU.get(), containerId, maidPlayer, extra);

        Container maidContainer = maidPlayer != null ? maidPlayer.getInventory() : new SimpleContainer(41);

        // 0..3: Maid 4 Armor slots (HEAD, CHEST, LEGS, FEET)
        for (int i = 0; i < 4; i++) {
            final EquipmentSlot equipmentSlot = ARMOR_SLOTS[i];
            final ResourceLocation emptyIcon = EMPTY_ARMOR_ICONS[i];
            this.addSlot(new Slot(maidContainer, ARMOR_CONTAINER_INDICES[i], 88 + i * 18, 47) {
                @Override
                public int getMaxStackSize() {
                    return 1;
                }

                @Override
                public boolean mayPlace(ItemStack stack) {
                    Player checkEntity = maidPlayer != null ? maidPlayer : masterInventory.player;
                    return stack.canEquip(equipmentSlot, checkEntity);
                }

                @Override
                public Pair<ResourceLocation, ResourceLocation> getNoItemIcon() {
                    return Pair.of(InventoryMenu.BLOCK_ATLAS, emptyIcon);
                }
            });
        }

        // 4: Maid Offhand slot (Inventory index 40)
        this.addSlot(new Slot(maidContainer, OFFHAND_CONTAINER_INDEX, 168, 47) {
            @Override
            public Pair<ResourceLocation, ResourceLocation> getNoItemIcon() {
                return Pair.of(InventoryMenu.BLOCK_ATLAS, InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD);
            }
        });

        // 5..31: Maid main inventory (27 slots, 9x3, indices 9..35)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(maidContainer, 9 + row * 9 + col, 88 + col * 18, 73 + row * 18));
            }
        }

        // 32..40: Maid hotbar (9 slots, 9x1, indices 0..8)
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(maidContainer, col, 88 + col * 18, 131));
        }

        // 41..76: Master 36-slot inventory
        this.addMasterInventorySlots(masterInventory);
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        // Push inventory modifications immediately to the maid player's own client
        if (this.maidPlayer instanceof ServerPlayer serverMaid) {
            serverMaid.inventoryMenu.broadcastChanges();
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= this.slots.size()) {
            return ItemStack.EMPTY;
        }

        Slot clickedSlot = this.slots.get(index);
        if (!clickedSlot.hasItem()) {
            return ItemStack.EMPTY;
        }

        ItemStack stackInSlot = clickedSlot.getItem();
        ItemStack copy = stackInSlot.copy();

        if (index < MASTER_INV_START) {
            if (!this.moveItemStackTo(stackInSlot, MASTER_INV_START, MASTER_INV_END, true)) {
                return ItemStack.EMPTY;
            }
        } else {
            boolean moved = false;

            if (this.maidPlayer != null) {
                for (int i = 0; i < ARMOR_SLOTS.length; i++) {
                    Slot armorSlot = this.slots.get(MAID_ARMOR_START + i);
                    if (!armorSlot.hasItem() && stackInSlot.canEquip(ARMOR_SLOTS[i], this.maidPlayer)) {
                        if (this.moveItemStackTo(stackInSlot, MAID_ARMOR_START + i, MAID_ARMOR_START + i + 1, false)) {
                            moved = true;
                            break;
                        }
                    }
                }
            }

            if (!moved && !stackInSlot.isEmpty()) {
                if (this.moveItemStackTo(stackInSlot, MAID_INV_START, MAID_INV_END, false)) {
                    moved = true;
                }
            }

            if (!moved && !stackInSlot.isEmpty()) {
                if (this.moveItemStackTo(stackInSlot, MAID_OFFHAND_INDEX, MAID_OFFHAND_INDEX + 1, false)) {
                    moved = true;
                }
            }

            if (!moved) {
                if (index < MASTER_MAIN_END) {
                    if (!this.moveItemStackTo(stackInSlot, MASTER_MAIN_END, MASTER_INV_END, false)) {
                        return ItemStack.EMPTY;
                    }
                } else {
                    if (!this.moveItemStackTo(stackInSlot, MASTER_INV_START, MASTER_MAIN_END, false)) {
                        return ItemStack.EMPTY;
                    }
                }
            }
        }

        if (stackInSlot.isEmpty()) {
            clickedSlot.setByPlayer(ItemStack.EMPTY);
        } else {
            clickedSlot.setChanged();
        }

        if (stackInSlot.getCount() == copy.getCount()) {
            return ItemStack.EMPTY;
        }

        clickedSlot.onTake(player, stackInSlot);
        return copy;
    }
}
