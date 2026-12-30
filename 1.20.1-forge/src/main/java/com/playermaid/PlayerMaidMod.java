package com.playermaid;

import com.mojang.logging.LogUtils;
import com.playermaid.armor.CompanionArmorHandler;
import com.playermaid.bauble.PlayerMaidBaubleHandler;
import com.playermaid.capability.PlayerMaidCapability;
import com.playermaid.client.PlayerMaidClient;
import com.playermaid.compat.maidspell.MaidSpellCompat;
import com.playermaid.compat.relics.RelicsCompat;
import com.playermaid.compat.tacz.TaCZCompat;
import com.playermaid.config.CompanionCommonConfig;
import com.playermaid.event.PlayerMaidEvents;
import com.playermaid.item.ModCreativeTabs;
import com.playermaid.item.ModItems;
import com.playermaid.menu.ModMenus;
import com.playermaid.network.ModNetwork;
import com.playermaid.recipe.ModRecipeSerializers;
import com.playermaid.relation.MaidRelationManager;
import com.playermaid.task.PlayerMaidTaskExecutor;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

@Mod(PlayerMaidMod.MODID)
public class PlayerMaidMod {

    public static final String MODID = "companion_contract";
    public static final Logger LOGGER = LogUtils.getLogger();

    public PlayerMaidMod() {
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();

        ModItems.ITEMS.register(modEventBus);
        ModCreativeTabs.CREATIVE_MODE_TABS.register(modEventBus);
        ModMenus.MENUS.register(modEventBus);
        ModRecipeSerializers.RECIPE_SERIALIZERS.register(modEventBus);

        modEventBus.addListener(PlayerMaidCapability::onRegisterCapabilities);
        modEventBus.addListener(PlayerMaidMod::onCommonSetup);

        CompanionCommonConfig.loadIfNeeded();

        MinecraftForge.EVENT_BUS.register(new PlayerMaidCapability.ForgeEvents());
        MinecraftForge.EVENT_BUS.register(new PlayerMaidEvents());
        MinecraftForge.EVENT_BUS.register(new PlayerMaidBaubleHandler());
        MinecraftForge.EVENT_BUS.register(new CompanionArmorHandler());

        // Optional soft-dependency integrations (strictly class-isolated behind ModList checks)
        TaCZCompat.registerEvents();
        MaidSpellCompat.registerEvents();
        RelicsCompat.registerEvents();

        MaidRelationManager.setRemoteBackpackHooks(
                MaidSpellCompat::hasEnderPocket,
                MaidSpellCompat::canRemoteOpenInventory
        );
        PlayerMaidEvents.setDreamCatHudProvider(maid -> {
            MaidSpellCompat.DreamCatHudStatus status = MaidSpellCompat.getDreamCatHudStatus(maid);
            return new PlayerMaidEvents.DreamCatHudStatus(
                    status.equipped(),
                    status.chancePercent(),
                    status.invulnSeconds(),
                    status.recoverSeconds()
            );
        });
        PlayerMaidTaskExecutor.setFeedCallback(MaidSpellCompat::onMaidFeedMaster);
        PlayerMaidTaskExecutor.setGunTaskHandler(TaCZCompat::tickGunTask);

        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> PlayerMaidClient.init(modEventBus));

        LOGGER.info("Initialized {} (1.20.1 Forge) addon for Touhou Little Maid", MODID);
    }

    private static void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(ModNetwork::register);
    }
}
