package com.playermaid.menu;

import com.github.tartaricacid.touhoulittlemaid.init.InitItems;
import com.github.tartaricacid.touhoulittlemaid.item.bauble.BaubleManager;
import com.playermaid.capability.MaidBaubleData;
import com.playermaid.capability.PlayerMaidCapability;
import com.playermaid.favorability.FavorabilityManager;
import com.playermaid.item.ModItems;
import com.playermaid.relation.MaidRelationManager;
import com.playermaid.voice.PlayerMaidVoiceManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Container menu for managing a player maid's 30-slot (5x6) Touhou Little Maid bauble inventory,
 * unlocked progressively by favorability level (12 / 18 / 24 / 30).
 * When opened by a non-self-contracted player maid themselves, Mute Bauble and Wireless IO remain locked.
 */
public class PlayerMaidBaubleMenu extends AbstractPlayerMaidMenu {

    public static final int GRID_COLS = 6;
    public static final int GRID_ROWS = 5;
    public static final int GRID_X = 114;
    public static final int GRID_Y = 56;

    public static final int BAUBLE_START = 0;
    public static final int BAUBLE_END = MaidBaubleData.SLOT_COUNT; // 30 (exclusive)

    public static final int MASTER_INV_START = BAUBLE_END; // 30
    public static final int MASTER_MAIN_END = MASTER_INV_START + 27; // 57
    public static final int MASTER_INV_END = MASTER_INV_START + 36;  // 66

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

        // 0..29: 5x6 centered bauble grid inside the right upper panel (x: 114..222, y: 56..146)
        for (int row = 0; row < GRID_ROWS; row++) {
            for (int col = 0; col < GRID_COLS; col++) {
                final int slotIndex = row * GRID_COLS + col;
                this.addSlot(new Slot(baubleContainer, slotIndex, GRID_X + col * 18, GRID_Y + row * 18) {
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
                        if (slotIndex >= PlayerMaidBaubleMenu.this.getUnlockedSlotCount()) {
                            return false;
                        }
                        if (stack.isEmpty() || !isAllowedBauble(stack)) {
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

        // 30..65: Viewer's 36-slot inventory
        this.addMasterInventorySlots(viewerInventory);
    }

    public int getUnlockedSlotCount() {
        return FavorabilityManager.getUnlockedBaubleSlots(this.getMaidFavorability());
    }

    public boolean isSelfOpened() {
        return this.selfOpened;
    }

    /**
     * Self-opened regular player maids cannot equip/remove Mute Bauble or Wireless IO,
     * whereas self-contracted players are their own master and have full access to all unlocked slots.
     */
    public boolean isMasterBaubleLocked() {
        return this.selfOpened && !this.isSelfContract();
    }

    public static boolean isAllowedBauble(ItemStack stack) {
        return !stack.isEmpty()
                && (BaubleManager.getBauble(stack) != null || stack.is(ModItems.TEATIME_DIARY.get()));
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
            int unlockedEnd = Math.min(BAUBLE_END, this.getUnlockedSlotCount());
            if (unlockedEnd > BAUBLE_START && isAllowedBauble(stackInSlot)) {
                if (this.moveItemStackTo(stackInSlot, BAUBLE_START, unlockedEnd, false)) {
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
