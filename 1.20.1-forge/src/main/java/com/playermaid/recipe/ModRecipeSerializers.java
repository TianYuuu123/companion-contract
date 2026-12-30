package com.playermaid.recipe;

import com.playermaid.PlayerMaidMod;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Registers custom crafting recipe serializers for Companion Contract.
 */
public final class ModRecipeSerializers {

    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, PlayerMaidMod.MODID);

    public static final RegistryObject<RecipeSerializer<HelmetStyleSwapRecipe>> HELMET_STYLE_SWAP =
            RECIPE_SERIALIZERS.register(
                    "helmet_style_swap",
                    () -> new SimpleCraftingRecipeSerializer<>(HelmetStyleSwapRecipe::new)
            );

    private ModRecipeSerializers() {
    }
}
