package com.playermaid.attachment;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.NonNullList;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Persistent 30-slot bauble inventory (5x6 grid, stepped unlock by favorability level)
 * attached to each player maid. Backward-compatible with legacy 9-slot saves.
 */
public final class MaidBaubleData {

    public static final int SLOT_COUNT = 30;

    public static final Codec<MaidBaubleData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ItemStack.OPTIONAL_CODEC.listOf()
                    .optionalFieldOf("items", List.of())
                    .forGetter(MaidBaubleData::toSerializableList)
    ).apply(instance, MaidBaubleData::fromSerializableList));

    private final NonNullList<ItemStack> items;

    public MaidBaubleData() {
        this.items = NonNullList.withSize(SLOT_COUNT, ItemStack.EMPTY);
    }

    private MaidBaubleData(NonNullList<ItemStack> items) {
        this.items = items;
    }

    private List<ItemStack> toSerializableList() {
        return new ArrayList<>(this.items);
    }

    private static MaidBaubleData fromSerializableList(List<ItemStack> list) {
        NonNullList<ItemStack> result = NonNullList.withSize(SLOT_COUNT, ItemStack.EMPTY);
        if (list != null) {
            int limit = Math.min(SLOT_COUNT, list.size());
            for (int i = 0; i < limit; i++) {
                ItemStack stack = list.get(i);
                result.set(i, stack == null ? ItemStack.EMPTY : stack);
            }
        }
        return new MaidBaubleData(result);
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
