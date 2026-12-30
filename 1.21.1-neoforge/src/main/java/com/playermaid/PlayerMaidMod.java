package com.playermaid;

import com.mojang.logging.LogUtils;
import com.playermaid.armor.CompanionArmorHandler;
import com.playermaid.attachment.ModAttachments;
import com.playermaid.bauble.PlayerMaidBaubleHandler;
import com.playermaid.compat.maidspell.MaidSpellCompat;
import com.playermaid.compat.relics.RelicsCompat;
import com.playermaid.compat.tacz.TaCZCompat;
import com.playermaid.config.CompanionCommonConfig;
import com.playermaid.event.PlayerMaidEvents;
import com.playermaid.item.ModArmorMaterials;
import com.playermaid.item.ModCreativeTabs;
import com.playermaid.item.ModItems;
import com.playermaid.menu.ModMenus;
import com.playermaid.network.ModNetwork;
import com.playermaid.recipe.ModRecipeSerializers;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(PlayerMaidMod.MODID)
public class PlayerMaidMod {

    public static final String MODID = "companion_contract";
    public static final Logger LOGGER = LogUtils.getLogger();

    public PlayerMaidMod(IEventBus modEventBus, ModContainer modContainer) {
        CompanionCommonConfig.loadIfNeeded();

        ModAttachments.ATTACHMENTS.register(modEventBus);
        ModArmorMaterials.ARMOR_MATERIALS.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        ModCreativeTabs.CREATIVE_MODE_TABS.register(modEventBus);
        ModMenus.MENUS.register(modEventBus);
        ModRecipeSerializers.RECIPE_SERIALIZERS.register(modEventBus);

        modEventBus.addListener(ModNetwork::register);

        NeoForge.EVENT_BUS.register(new PlayerMaidEvents());
        NeoForge.EVENT_BUS.register(new PlayerMaidBaubleHandler());
        NeoForge.EVENT_BUS.register(new CompanionArmorHandler());
        TaCZCompat.registerEvents();
        MaidSpellCompat.registerEvents();
        if (ModList.get().isLoaded("relics")) {
            RelicsCompat.init(modEventBus);
        }

        LOGGER.info("Initialized {} addon for Touhou Little Maid", MODID);
    }
}
