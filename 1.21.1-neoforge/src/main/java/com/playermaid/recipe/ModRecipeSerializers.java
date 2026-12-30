package com.playermaid.recipe;

import com.playermaid.PlayerMaidMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers custom crafting recipe serializers for Companion Contract.
 */
public final class ModRecipeSerializers {

    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, PlayerMaidMod.MODID);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<HelmetStyleSwapRecipe>> HELMET_STYLE_SWAP =
            RECIPE_SERIALIZERS.register(
                    "helmet_style_swap",
                    () -> new SimpleCraftingRecipeSerializer<>(HelmetStyleSwapRecipe::new)
            );

    private ModRecipeSerializers() {
    }
}
