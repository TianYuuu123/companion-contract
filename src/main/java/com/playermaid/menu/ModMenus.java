package com.playermaid.menu;

import com.playermaid.PlayerMaidMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public final class ModMenus {

    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, PlayerMaidMod.MODID);

    public static final Supplier<MenuType<PlayerMaidMenu>> PLAYER_MAID_MENU = MENUS.register(
            "player_maid",
            () -> IMenuTypeExtension.create(PlayerMaidMenu::new)
    );

    public static final Supplier<MenuType<PlayerMaidBaubleMenu>> PLAYER_MAID_BAUBLE_MENU = MENUS.register(
            "player_maid_bauble",
            () -> IMenuTypeExtension.create(PlayerMaidBaubleMenu::new)
    );

    private ModMenus() {
    }
}
