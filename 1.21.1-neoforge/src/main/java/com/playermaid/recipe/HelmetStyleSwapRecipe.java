package com.playermaid.recipe;

import com.playermaid.item.ModItems;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Lossless crafting-grid recipe allowing a single Oath Maid or Water Mirror helmet
 * to swap freely between headband and cat-ear styles while preserving all data components
 * (enchantments, damage, custom name, trims, etc.).
 */
public class HelmetStyleSwapRecipe extends CustomRecipe {

    public HelmetStyleSwapRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        ItemStack found = findSingleSwappableHelmet(input);
        return !found.isEmpty();
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        ItemStack found = findSingleSwappableHelmet(input);
        if (found.isEmpty()) {
            return ItemStack.EMPTY;
        }
        Item swapped = getSwappedItem(found.getItem());
        if (swapped == null) {
            return ItemStack.EMPTY;
        }
        ItemStack result = new ItemStack(swapped, 1);
        result.applyComponents(found.getComponents());
        return result;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 1;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipeSerializers.HELMET_STYLE_SWAP.get();
    }

    private static ItemStack findSingleSwappableHelmet(CraftingInput input) {
        ItemStack candidate = ItemStack.EMPTY;
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (!candidate.isEmpty() || getSwappedItem(stack.getItem()) == null) {
                return ItemStack.EMPTY;
            }
            candidate = stack;
        }
        return candidate;
    }

    @Nullable
    private static Item getSwappedItem(Item item) {
        if (item == ModItems.OATH_MAID_HELMET.get()) {
            return ModItems.OATH_MAID_CAT_HELMET.get();
        }
        if (item == ModItems.OATH_MAID_CAT_HELMET.get()) {
            return ModItems.OATH_MAID_HELMET.get();
        }
        if (item == ModItems.WATER_MIRROR_HELMET.get()) {
            return ModItems.WATER_MIRROR_CAT_HELMET.get();
        }
        if (item == ModItems.WATER_MIRROR_CAT_HELMET.get()) {
            return ModItems.WATER_MIRROR_HELMET.get();
        }
        return null;
    }
}
