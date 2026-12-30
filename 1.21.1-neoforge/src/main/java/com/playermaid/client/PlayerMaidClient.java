package com.playermaid.client;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.init.InitDataAttachment;
import com.github.tartaricacid.touhoulittlemaid.init.InitItems;
import com.mojang.blaze3d.platform.InputConstants;
import com.playermaid.PlayerMaidMod;
import com.playermaid.client.gui.PlayerMaidBaubleScreen;
import com.playermaid.client.gui.PlayerMaidEmojiScreen;
import com.playermaid.client.gui.PlayerMaidScreen;
import com.playermaid.client.hud.PlayerMaidHudOverlay;
import com.playermaid.client.model.CompanionArmorModels;
import com.playermaid.client.render.PlayerMaidEmojiRenderer;
import com.playermaid.client.render.WaterMirrorRenderer;
import com.playermaid.client.sound.PlayerMaidVoiceClient;
import com.playermaid.compat.maidspell.MaidSpellCompat;
import com.playermaid.item.CompanionArmorItem;
import com.playermaid.item.StarWishEmaItem;
import com.playermaid.menu.ModMenus;
import com.playermaid.network.ClientPacketHandlers;
import com.playermaid.network.OpenSelfBaublePayload;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@Mod(value = PlayerMaidMod.MODID, dist = Dist.CLIENT)
public class PlayerMaidClient {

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

    public PlayerMaidClient(IEventBus modEventBus) {
        MaidRelationManager.setClientRelationLookup(ClientPacketHandlers::getCachedRelation);
        CompanionArmorItem.setClientTooltipLookups(
                () -> Minecraft.getInstance().player,
                PlayerMaidClient::isClientMasterIdentityActive
        );
        StarWishEmaItem.setClientTooltipLookups(
                () -> Minecraft.getInstance().player,
                PlayerMaidClient::isClientPlayerMaidMaster
        );
        modEventBus.addListener(PlayerMaidClient::registerScreens);
        modEventBus.addListener(PlayerMaidClient::registerKeyMappings);
        modEventBus.addListener(PlayerMaidClient::registerGuiLayers);
        modEventBus.addListener(CompanionArmorModels::registerLayerDefinitions);
        modEventBus.addListener(CompanionArmorModels::registerClientExtensions);
        NeoForge.EVENT_BUS.register(new ClientEvents());
        NeoForge.EVENT_BUS.register(new WaterMirrorRenderer());
        NeoForge.EVENT_BUS.register(new PlayerMaidVoiceClient());
        MaidSpellCompat.registerClientEvents(modEventBus);
    }

    private static boolean isClientMasterIdentityActive(Player player) {
        if (player == null) {
            return false;
        }
        if (ClientPacketHandlers.hasCachedPlayerMaidForMaster(player.getUUID())) {
            return true;
        }
        if (player.getData(InitDataAttachment.MAID_NUM.get()).get() > 0) {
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

    private static boolean isClientPlayerMaidMaster(Player player) {
        if (player == null) {
            return false;
        }
        if (ClientPacketHandlers.hasCachedPlayerMaidForMaster(player.getUUID())) {
            return true;
        }
        for (Player other : player.level().players()) {
            if (other != player && MaidRelationManager.isDirectMaster(player, other)) {
                return true;
            }
        }
        return false;
    }

    private static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.PLAYER_MAID_MENU.get(), PlayerMaidScreen::new);
        event.register(ModMenus.PLAYER_MAID_BAUBLE_MENU.get(), PlayerMaidBaubleScreen::new);
    }

    private static void registerKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(OPEN_SELF_BAUBLE_KEY);
        event.register(OPEN_EMOJI_KEY);
    }

    private static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(
                VanillaGuiLayers.HOTBAR,
                ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "maid_status_hud"),
                new PlayerMaidHudOverlay()
        );
    }

    private static final class ClientEvents {

        @SubscribeEvent
        public void onClientTick(ClientTickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            while (OPEN_SELF_BAUBLE_KEY.consumeClick()) {
                if (mc.player != null && mc.screen == null) {
                    PacketDistributor.sendToServer(OpenSelfBaublePayload.INSTANCE);
                }
            }
            while (OPEN_EMOJI_KEY.consumeClick()) {
                if (mc.player != null && mc.screen == null) {
                    if (!MaidRelationManager.getRelation(mc.player).hasMaster()) {
                        mc.player.displayClientMessage(
                                Component.translatable("message.companion_contract.emoji.only_maid")
                                        .withStyle(ChatFormatting.YELLOW),
                                true
                        );
                    } else {
                        mc.setScreen(new PlayerMaidEmojiScreen());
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
            MaidSpellClientCache.clear();
            WaterMirrorRenderer.clear();
            PlayerMaidEmojiRenderer.clear();
            PlayerMaidVoiceClient.clear();
        }

        @SubscribeEvent
        public void onClientLogin(ClientPlayerNetworkEvent.LoggingIn event) {
            ClientPacketHandlers.clearMasterStatus();
            ClientPacketHandlers.clearRelationCache();
            WaterMirrorRenderer.clear();
            PlayerMaidEmojiRenderer.clear();
            PlayerMaidVoiceClient.clear();
        }
    }
}
