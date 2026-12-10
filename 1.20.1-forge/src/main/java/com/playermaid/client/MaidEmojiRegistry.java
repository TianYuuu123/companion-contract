package com.playermaid.client;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Client-side scanner for Touhou Little Maid's built-in chat bubble emoji textures
 * ({@code touhou_little_maid:textures/chat_bubble/maid_emoji/*.png}), with a deterministic
 * fallback list of all 20 built-in emojis and automatic support for resource-pack additions.
 */
public final class MaidEmojiRegistry {

    public static final String TLM_NAMESPACE = "touhou_little_maid";
    public static final String EMOJI_FOLDER = "textures/chat_bubble/maid_emoji";

    private static final List<ResourceLocation> FALLBACK_EMOJIS = buildFallbackList();

    private MaidEmojiRegistry() {
    }

    private static List<ResourceLocation> buildFallbackList() {
        List<ResourceLocation> list = new ArrayList<>(20);
        for (int i = 1; i <= 19; i++) {
            String path = String.format("%s/emoji_%02d.png", EMOJI_FOLDER, i);
            list.add(new ResourceLocation(TLM_NAMESPACE, path));
        }
        list.add(new ResourceLocation(TLM_NAMESPACE, EMOJI_FOLDER + "/emoji_20-24x24.png"));
        return List.copyOf(list);
    }

    public static List<ResourceLocation> getEmojis() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return FALLBACK_EMOJIS;
        }
        ResourceManager resourceManager = mc.getResourceManager();
        if (resourceManager == null) {
            return FALLBACK_EMOJIS;
        }
        try {
            Map<ResourceLocation, ?> found = resourceManager.listResources(
                    EMOJI_FOLDER,
                    loc -> TLM_NAMESPACE.equals(loc.getNamespace()) && loc.getPath().endsWith(".png")
            );
            if (found == null || found.isEmpty()) {
                return FALLBACK_EMOJIS;
            }
            List<ResourceLocation> sorted = new ArrayList<>(found.keySet());
            sorted.sort(Comparator.comparing(ResourceLocation::getPath));
            return sorted;
        } catch (Exception ignored) {
            return FALLBACK_EMOJIS;
        }
    }
}
