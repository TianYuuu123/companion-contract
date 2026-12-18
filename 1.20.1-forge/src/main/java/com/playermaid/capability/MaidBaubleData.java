package com.playermaid.capability;

import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Persistent 30-slot (5x6) bauble inventory attached to each player maid.
 * Automatically compatible with legacy 9-slot NBT saves.
 */
public final class MaidBaubleData {

    public static final int SLOT_COUNT = 30;

    private final NonNullList<ItemStack> items;

    public MaidBaubleData() {
        this.items = NonNullList.withSize(SLOT_COUNT, ItemStack.EMPTY);
    }

    public int getSlotCount() {
        return SLOT_COUNT;
    }

    public ItemStack getStack(int slot) {
        if (slot < 0 || slot >= SLOT_COUNT) {
            return ItemStack.EMPTY;
        }
        return this.items.get(slot);
    }

    public void setStack(int slot, ItemStack stack) {
        if (slot < 0 || slot >= SLOT_COUNT) {
            return;
        }
        this.items.set(slot, stack == null ? ItemStack.EMPTY : stack);
    }

    public boolean isEmpty() {
        for (ItemStack stack : this.items) {
            if (!stack.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    public void copyFrom(MaidBaubleData other) {
        for (int i = 0; i < SLOT_COUNT; i++) {
            ItemStack src = other != null ? other.getStack(i) : ItemStack.EMPTY;
            this.items.set(i, src.isEmpty() ? ItemStack.EMPTY : src.copy());
        }
    }

    public CompoundTag toNbt() {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (int i = 0; i < SLOT_COUNT; i++) {
            ItemStack stack = this.items.get(i);
            if (!stack.isEmpty()) {
                CompoundTag itemTag = new CompoundTag();
                itemTag.putByte("Slot", (byte) i);
                stack.save(itemTag);
                list.add(itemTag);
            }
        }
        tag.put("Items", list);
        return tag;
    }

    public void loadFromNbt(CompoundTag tag) {
        this.items.clear();
        if (tag == null) {
            return;
        }
        ListTag list = tag.getList("Items", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag itemTag = list.getCompound(i);
            int slot = itemTag.getByte("Slot") & 255;
            if (slot >= 0 && slot < SLOT_COUNT) {
                this.items.set(slot, ItemStack.of(itemTag));
            }
        }
    }

    public Container asContainer() {
        return new Container() {
            @Override
            public int getContainerSize() {
                return SLOT_COUNT;
            }

            @Override
            public boolean isEmpty() {
                return MaidBaubleData.this.isEmpty();
            }

            @Override
            public ItemStack getItem(int slot) {
                return MaidBaubleData.this.getStack(slot);
            }

            @Override
            public ItemStack removeItem(int slot, int amount) {
                return ContainerHelper.removeItem(MaidBaubleData.this.items, slot, amount);
            }

            @Override
            public ItemStack removeItemNoUpdate(int slot) {
                return ContainerHelper.takeItem(MaidBaubleData.this.items, slot);
            }

            @Override
            public void setItem(int slot, ItemStack stack) {
                MaidBaubleData.this.setStack(slot, stack);
                if (!stack.isEmpty() && stack.getCount() > this.getMaxStackSize()) {
                    stack.setCount(this.getMaxStackSize());
                }
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }

            @Override
            public void setChanged() {
                // Backing NonNullList is mutated in-place and serialized on player save
            }

            @Override
            public boolean stillValid(Player player) {
                return true;
            }

            @Override
            public void clearContent() {
                MaidBaubleData.this.items.clear();
            }
        };
    }
}
