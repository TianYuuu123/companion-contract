package com.playermaid.client;

import com.github.tartaricacid.touhoulittlemaid.capability.MaidNumCapability;
import com.github.tartaricacid.touhoulittlemaid.capability.MaidNumCapabilityProvider;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.init.InitItems;
import com.mojang.blaze3d.platform.InputConstants;
import com.playermaid.client.gui.PlayerMaidBaubleScreen;
import com.playermaid.client.gui.PlayerMaidEmojiScreen;
import com.playermaid.client.gui.PlayerMaidScreen;
import com.playermaid.client.hud.PlayerMaidHudOverlay;
import com.playermaid.client.model.CompanionArmorModel;
import com.playermaid.client.render.PlayerMaidEmojiRenderer;
import com.playermaid.client.render.WaterMirrorRenderer;
import com.playermaid.client.sound.PlayerMaidVoiceClient;
import com.playermaid.compat.maidspell.MaidSpellCompat;
import com.playermaid.item.CompanionArmorItem;
import com.playermaid.menu.ModMenus;
import com.playermaid.network.ClientPacketHandlers;
import com.playermaid.network.ModNetwork;
import com.playermaid.network.OpenSelfBaublePacket;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.lwjgl.glfw.GLFW;

/**
 * Client-only initialization: registers container screens, self-bauble hotkey (default C),
 * bottom status HUD overlay, client relation cache lookup, and Water Mirror reflection renderer.
 */
public final class PlayerMaidClient {

    public static final KeyMapping OPEN_SELF_BAUBLE_KEY = new KeyMapping(
            "key.companion_contract.open_self_bauble",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_C,
            "key.categories.companion_contract"
    );

    public static final KeyMapping OPEN_EMOJI_KEY = new KeyMapping(
            "key.companion_contract.open_emoji",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_B,
            "key.categories.companion_contract"
    );

    private PlayerMaidClient() {
    }

    public static void init(IEventBus modEventBus) {
        MaidRelationManager.setClientRelationLookup(ClientPacketHandlers::getCachedRelation);
        CompanionArmorItem.setClientTooltipLookups(
                () -> Minecraft.getInstance().player,
                PlayerMaidClient::isClientMasterIdentityActive
        );
        modEventBus.addListener(PlayerMaidClient::onClientSetup);
        modEventBus.addListener(PlayerMaidClient::registerKeyMappings);
        modEventBus.addListener(PlayerMaidClient::registerGuiOverlays);
        modEventBus.addListener(PlayerMaidClient::registerLayerDefinitions);
        MinecraftForge.EVENT_BUS.register(new ClientEvents());
        MinecraftForge.EVENT_BUS.register(new WaterMirrorRenderer());
        MinecraftForge.EVENT_BUS.register(new PlayerMaidVoiceClient());
        MaidSpellCompat.registerClientEvents(modEventBus);
    }

    private static boolean isClientMasterIdentityActive(Player player) {
        if (player == null) {
            return false;
        }
        if (ClientPacketHandlers.hasCachedPlayerMaidForMaster(player.getUUID())) {
            return true;
        }
        int tlmCount = player.getCapability(MaidNumCapabilityProvider.MAID_NUM_CAP)
                .map(MaidNumCapability::get)
                .orElse(0);
        if (tlmCount > 0) {
            return true;
        }
        for (Player other : player.level().players()) {
            if (other != player && MaidRelationManager.isDirectMaster(player, other)) {
                return true;
            }
        }
        return !player.level().getEntitiesOfClass(
                EntityMaid.class,
                player.getBoundingBox().inflate(64.0D),
                maid -> maid.isAlive() && maid.isOwnedBy(player)
        ).isEmpty();
    }

    private static void registerLayerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(
                CompanionArmorModel.CONTRACT_MASTER_LAYER,
                CompanionArmorModel::createContractMasterLayer
        );
        event.registerLayerDefinition(
                CompanionArmorModel.OATH_MAID_LAYER,
                CompanionArmorModel::createOathMaidLayer
        );
        event.registerLayerDefinition(
                CompanionArmorModel.WATER_MIRROR_LAYER,
                CompanionArmorModel::createWaterMirrorLayer
        );
        CompanionArmorModel.clearCache();
    }

    private static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            MenuScreens.register(ModMenus.PLAYER_MAID_MENU.get(), PlayerMaidScreen::new);
            MenuScreens.register(ModMenus.PLAYER_MAID_BAUBLE_MENU.get(), PlayerMaidBaubleScreen::new);
        });
    }

    private static void registerKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(OPEN_SELF_BAUBLE_KEY);
        event.register(OPEN_EMOJI_KEY);
    }

    private static void registerGuiOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAbove(
                VanillaGuiOverlay.HOTBAR.id(),
                "maid_status_hud",
                new PlayerMaidHudOverlay()
        );
    }

    private static final class ClientEvents {

        @SubscribeEvent
        public void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            while (OPEN_SELF_BAUBLE_KEY.consumeClick()) {
                if (mc.player != null && mc.screen == null) {
                    ModNetwork.sendToServer(OpenSelfBaublePacket.INSTANCE);
                }
            }
            while (OPEN_EMOJI_KEY.consumeClick()) {
                if (mc.player != null && mc.screen == null) {
                    if (MaidRelationManager.getRelation(mc.player).hasMaster()) {
                        mc.setScreen(new PlayerMaidEmojiScreen());
                    } else {
                        mc.player.displayClientMessage(
                                Component.translatable("message.companion_contract.emoji.only_maid")
                                        .withStyle(ChatFormatting.YELLOW),
                                true
                        );
                    }
                }
            }
        }

        @SubscribeEvent
        public void onItemTooltip(ItemTooltipEvent event) {
            if (event.getItemStack().is(InitItems.WIRELESS_IO.get())) {
                event.getToolTip().add(Component.translatable("tooltip.companion_contract.wireless_io.player_maid")
                        .withStyle(ChatFormatting.YELLOW));
            }
        }

        @SubscribeEvent
        public void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
            ClientPacketHandlers.clearMasterStatus();
            ClientPacketHandlers.clearRelationCache();
            WaterMirrorRenderer.clear();
            PlayerMaidEmojiRenderer.clear();
            PlayerMaidVoiceClient.clear();
            MaidSpellClientCache.clear();
        }

        @SubscribeEvent
        public void onClientLogin(ClientPlayerNetworkEvent.LoggingIn event) {
            ClientPacketHandlers.clearMasterStatus();
            ClientPacketHandlers.clearRelationCache();
            WaterMirrorRenderer.clear();
            PlayerMaidEmojiRenderer.clear();
            PlayerMaidVoiceClient.clear();
            MaidSpellClientCache.clear();
        }
    }
}
