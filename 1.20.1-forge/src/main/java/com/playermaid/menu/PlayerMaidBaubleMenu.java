package com.playermaid.menu;

import com.github.tartaricacid.touhoulittlemaid.init.InitItems;
import com.github.tartaricacid.touhoulittlemaid.item.bauble.BaubleManager;
import com.playermaid.capability.MaidBaubleData;
import com.playermaid.capability.PlayerMaidCapability;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Container menu for managing a player maid's 9-slot Touhou Little Maid bauble inventory.
 * When opened by a non-self-contracted player maid themselves, Mute Bauble and Wireless IO are permission-locked.
 */
public class PlayerMaidBaubleMenu extends AbstractPlayerMaidMenu {

    public static final int BAUBLE_START = 0;
    public static final int BAUBLE_END = MaidBaubleData.SLOT_COUNT; // 9 (exclusive)

    public static final int MASTER_INV_START = BAUBLE_END; // 9
    public static final int MASTER_MAIN_END = MASTER_INV_START + 27; // 36
    public static final int MASTER_INV_END = MASTER_INV_START + 36;  // 45

    private final boolean selfOpened;

    public PlayerMaidBaubleMenu(int containerId, Inventory viewerInventory, FriendlyByteBuf extraData) {
        this(containerId, viewerInventory, readExtraData(extraData));
    }

    private PlayerMaidBaubleMenu(int containerId, Inventory viewerInventory, ExtraMenuData extra) {
        this(containerId, viewerInventory, resolveMaid(viewerInventory.player, extra.entityId()), extra);
    }

    public PlayerMaidBaubleMenu(int containerId, Inventory viewerInventory, @Nullable Player maidPlayer) {
        this(
                containerId,
                viewerInventory,
                maidPlayer,
                new ExtraMenuData(
                        maidPlayer != null ? maidPlayer.getId() : -1,
                        maidPlayer != null ? maidPlayer.getGameProfile().getName() : "-",
                        "",
                        maidPlayer != null && MaidRelationManager.isSelfContract(maidPlayer)
                )
        );
    }

    private PlayerMaidBaubleMenu(
            int containerId,
            Inventory viewerInventory,
            @Nullable Player maidPlayer,
            ExtraMenuData extra
    ) {
        super(ModMenus.PLAYER_MAID_BAUBLE_MENU.get(), containerId, maidPlayer, extra);
        this.selfOpened = (maidPlayer != null && maidPlayer.getUUID().equals(viewerInventory.player.getUUID()))
                || (maidPlayer == null && extra.entityId() == viewerInventory.player.getId());

        Container baubleContainer = maidPlayer != null
                ? PlayerMaidCapability.getBaubles(maidPlayer).asContainer()
                : new SimpleContainer(MaidBaubleData.SLOT_COUNT);

        // 0..8: 3x3 centered bauble grid inside the right upper panel (x: 80..255, y: 28..164)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                int slotIndex = row * 3 + col;
                this.addSlot(new Slot(baubleContainer, slotIndex, 142 + col * 18, 72 + row * 18) {
                    @Override
                    public int getMaxStackSize() {
                        return 1;
                    }

                    @Override
                    public int getMaxStackSize(ItemStack stack) {
                        return 1;
                    }

                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        if (stack.isEmpty() || BaubleManager.getBauble(stack) == null) {
                            return false;
                        }
                        if (PlayerMaidBaubleMenu.this.isMasterBaubleLocked() && isMasterLockedBauble(stack)) {
                            return false;
                        }
                        return true;
                    }

                    @Override
                    public boolean mayPickup(Player player) {
                        if (PlayerMaidBaubleMenu.this.isMasterBaubleLocked() && isMasterLockedBauble(this.getItem())) {
                            return false;
                        }
                        return super.mayPickup(player);
                    }
                });
            }
        }

        // 9..44: Viewer's 36-slot inventory
        this.addMasterInventorySlots(viewerInventory);
    }

    public boolean isSelfOpened() {
        return this.selfOpened;
    }

    /**
     * Self-opened regular player maids cannot equip/remove Mute Bauble or Wireless IO,
     * whereas self-contracted players are their own master and have full access to all 9 slots.
     */
    public boolean isMasterBaubleLocked() {
        return this.selfOpened && !this.isSelfContract();
    }

    public static boolean isMasterLockedBauble(ItemStack stack) {
        return !stack.isEmpty()
                && (stack.is(InitItems.MUTE_BAUBLE.get()) || stack.is(InitItems.WIRELESS_IO.get()));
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
        // Enforce permission lock on Shift+Click for Mute Bauble & Wireless IO when self-opened by non-self-contracted maid
        if (this.isMasterBaubleLocked() && isMasterLockedBauble(stackInSlot)) {
            return ItemStack.EMPTY;
        }

        ItemStack copy = stackInSlot.copy();

        if (index < MASTER_INV_START) {
            if (!this.moveItemStackTo(stackInSlot, MASTER_INV_START, MASTER_INV_END, true)) {
                return ItemStack.EMPTY;
            }
        } else {
            boolean moved = false;
            if (BaubleManager.getBauble(stackInSlot) != null) {
                if (this.moveItemStackTo(stackInSlot, BAUBLE_START, BAUBLE_END, false)) {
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
