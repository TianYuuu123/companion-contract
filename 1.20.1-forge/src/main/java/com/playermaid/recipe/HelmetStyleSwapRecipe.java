package com.playermaid.recipe;

import com.playermaid.item.ModItems;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Lossless crafting-grid recipe allowing a single Oath Maid or Water Mirror helmet
 * to swap freely between headband and cat-ear styles while preserving all NBT
 * (enchantments, damage, custom name, trims, etc.).
 */
public class HelmetStyleSwapRecipe extends CustomRecipe {

    public HelmetStyleSwapRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    @Override
    public boolean matches(CraftingContainer container, Level level) {
        ItemStack found = findSingleSwappableHelmet(container);
        return !found.isEmpty();
    }

    @Override
    public ItemStack assemble(CraftingContainer container, RegistryAccess registryAccess) {
        ItemStack found = findSingleSwappableHelmet(container);
        if (found.isEmpty()) {
            return ItemStack.EMPTY;
        }
        Item swapped = getSwappedItem(found.getItem());
        if (swapped == null) {
            return ItemStack.EMPTY;
        }
        ItemStack result = new ItemStack(swapped, 1);
        if (found.hasTag() && found.getTag() != null) {
            result.setTag(found.getTag().copy());
        }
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

    private static ItemStack findSingleSwappableHelmet(CraftingContainer container) {
        ItemStack candidate = ItemStack.EMPTY;
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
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
