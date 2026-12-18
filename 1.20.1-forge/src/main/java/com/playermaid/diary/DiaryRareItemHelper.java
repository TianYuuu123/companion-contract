package com.playermaid.diary;

import com.playermaid.item.ModItems;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;

import java.util.Set;

/**
 * Classifies rare/high-value items for the Teatime Diary activity log:
 * - Tier 4: EPIC (purple)
 * - Tier 3: RARE (aqua)
 * - Tier 2: UNCOMMON (yellow)
 * - Tier 1: Hard-currency valuables (diamond, emerald, netherite, ancient debris) or enchanted items
 * Excludes this mod's own contract/diary utility items to avoid noisy repetition.
 */
public final class DiaryRareItemHelper {

    public static final int TIER_NONE = 0;
    public static final int TIER_CURRENCY = 1;
    public static final int TIER_UNCOMMON = 2;
    public static final int TIER_RARE = 3;
    public static final int TIER_EPIC = 4;

    private static final Set<Item> HARD_CURRENCY_WHITELIST = Set.of(
            Items.DIAMOND,
            Items.DIAMOND_BLOCK,
            Items.EMERALD,
            Items.EMERALD_BLOCK,
            Items.NETHERITE_INGOT,
            Items.NETHERITE_SCRAP,
            Items.ANCIENT_DEBRIS
    );

    private DiaryRareItemHelper() {
    }

    public static boolean isExcludedUtilityItem(ItemStack stack) {
        return stack.is(ModItems.TEATIME_DIARY.get())
                || stack.is(ModItems.FORCED_CONTRACT.get())
                || stack.is(ModItems.RELEASE_CONTRACT.get())
                || stack.is(ModItems.MAID_ROSTER.get());
    }

    public static int evaluateTier(ItemStack stack) {
        if (stack == null || stack.isEmpty() || isExcludedUtilityItem(stack)) {
            return TIER_NONE;
        }
        Rarity rarity = stack.getRarity();
        if (rarity == Rarity.EPIC) {
            return TIER_EPIC;
        }
        if (rarity == Rarity.RARE) {
            return TIER_RARE;
        }
        if (rarity == Rarity.UNCOMMON) {
            return TIER_UNCOMMON;
        }
        if (HARD_CURRENCY_WHITELIST.contains(stack.getItem()) || stack.isEnchanted()) {
            return TIER_CURRENCY;
        }
        return TIER_NONE;
    }

    public static String itemCategoryKey(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()
                + (stack.isEnchanted() ? "#ench" : "");
    }
}
