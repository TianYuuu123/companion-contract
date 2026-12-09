package com.playermaid.menu;

import com.playermaid.PlayerMaidMod;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModMenus {

    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(ForgeRegistries.MENU_TYPES, PlayerMaidMod.MODID);

    public static final RegistryObject<MenuType<PlayerMaidMenu>> PLAYER_MAID_MENU = MENUS.register(
            "player_maid",
            () -> IForgeMenuType.create(PlayerMaidMenu::new)
    );

    public static final RegistryObject<MenuType<PlayerMaidBaubleMenu>> PLAYER_MAID_BAUBLE_MENU = MENUS.register(
            "player_maid_bauble",
            () -> IForgeMenuType.create(PlayerMaidBaubleMenu::new)
    );

    private ModMenus() {
    }
}
