package com.playermaid.item;

import com.playermaid.PlayerMaidMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Dedicated creative mode tab for Player Maid items.
 */
public final class ModCreativeTabs {

    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, PlayerMaidMod.MODID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> PLAYER_MAID_TAB = CREATIVE_MODE_TABS.register(
            "main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.companion_contract.main"))
                    .icon(() -> ModItems.FORCED_CONTRACT.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        output.accept(ModItems.FORCED_CONTRACT.get());
                        output.accept(ModItems.RELEASE_CONTRACT.get());
                        output.accept(ModItems.MAID_ROSTER.get());
                        output.accept(ModItems.TEATIME_DIARY.get());
                    })
                    .build()
    );

    private ModCreativeTabs() {
    }
}
