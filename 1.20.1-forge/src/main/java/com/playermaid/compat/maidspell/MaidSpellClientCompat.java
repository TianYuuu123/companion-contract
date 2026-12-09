package com.playermaid.compat.maidspell;

import com.playermaid.client.MaidSpellClientCache;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.tags.FluidTags;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Client-side MaidSpell compat registering {@link PlayerMaidHaloLayer} on both default and slim
 * player renderers and driving smooth client-side fluid surface walking for Fox Leaf baubles.
 * Loaded ONLY on client when {@link MaidSpellCompat#isLoaded()} is {@code true}.
 */
public final class MaidSpellClientCompat {

    private MaidSpellClientCompat() {
    }

    static void registerClientEvents(IEventBus modEventBus) {
        modEventBus.addListener(MaidSpellClientCompat::onAddLayers);
        MinecraftForge.EVENT_BUS.register(new ClientHandler());
    }

    private static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        attachHaloLayer(event.getSkin("default"));
        attachHaloLayer(event.getSkin("slim"));
    }

    private static void attachHaloLayer(EntityRenderer<?> renderer) {
        if (renderer instanceof PlayerRenderer playerRenderer) {
            playerRenderer.addLayer(new PlayerMaidHaloLayer(playerRenderer));
        }
    }

    public static final class ClientHandler {

        @SubscribeEvent
        public void onLocalPlayerTick(TickEvent.PlayerTickEvent event) {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            if (!(event.player instanceof LocalPlayer localPlayer)) {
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
