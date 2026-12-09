package com.playermaid.compat.maidspell;

import com.playermaid.client.MaidSpellClientCache;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.tags.FluidTags;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Client-side MaidSpell compat registering {@link PlayerMaidHaloLayer} on both WIDE and SLIM
 * player renderers and driving smooth client-side fluid surface walking for Fox Leaf baubles.
 * Loaded ONLY on client when {@link MaidSpellCompat#isLoaded()} is {@code true}.
 */
final class MaidSpellClientCompat {

    private MaidSpellClientCompat() {
    }

    static void registerClientEvents(IEventBus modEventBus) {
        modEventBus.addListener(MaidSpellClientCompat::onAddLayers);
        NeoForge.EVENT_BUS.register(new ClientHandler());
    }

    private static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        attachHaloLayer(event.getSkin(PlayerSkin.Model.WIDE));
        attachHaloLayer(event.getSkin(PlayerSkin.Model.SLIM));
    }

    private static void attachHaloLayer(EntityRenderer<?> renderer) {
        if (renderer instanceof PlayerRenderer playerRenderer) {
            playerRenderer.addLayer(new PlayerMaidHaloLayer(playerRenderer));
        }
    }

    public static final class ClientHandler {

        @SubscribeEvent
        public void onLocalPlayerTick(PlayerTickEvent.Post event) {
            if (!(event.getEntity() instanceof LocalPlayer localPlayer)) {
                return;
            }
            if (MaidSpellClientCache.hasWaterWalk(localPlayer.getId())) {
                MaidSpellBaubleCompat.applyFluidSurfaceWalk(localPlayer, FluidTags.WATER);
            }
            if (MaidSpellClientCache.hasLavaWalk(localPlayer.getId())) {
                MaidSpellBaubleCompat.applyFluidSurfaceWalk(localPlayer, FluidTags.LAVA);
            }
        }

        @SubscribeEvent
        public void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
            MaidSpellClientCache.clear();
        }
    }
}
