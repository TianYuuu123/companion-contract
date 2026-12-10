package com.playermaid.client;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Client-side registry discovering Touhou Little Maid's built-in maid_emoji textures
 * (with automatic resource-pack extension support and a 20-emoji fallback list).
 */
public final class MaidEmojiRegistry {

    private static final String TLM_NAMESPACE = "touhou_little_maid";
    private static final String EMOJI_DIR = "textures/chat_bubble/maid_emoji";

    private static final List<ResourceLocation> FALLBACK_EMOJIS = buildFallbackList();

    private MaidEmojiRegistry() {
    }

    private static List<ResourceLocation> buildFallbackList() {
        List<ResourceLocation> list = new ArrayList<>(20);
        for (int i = 1; i <= 19; i++) {
            String name = String.format("emoji_%02d.png", i);
            list.add(ResourceLocation.fromNamespaceAndPath(TLM_NAMESPACE, EMOJI_DIR + "/" + name));
        }
        list.add(ResourceLocation.fromNamespaceAndPath(TLM_NAMESPACE, EMOJI_DIR + "/emoji_20-24x24.png"));
        return List.copyOf(list);
    }

    public static List<ResourceLocation> getEmojis() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getResourceManager() == null) {
            return FALLBACK_EMOJIS;
        }
        try {
            Map<ResourceLocation, Resource> found = mc.getResourceManager().listResources(
                    EMOJI_DIR,
                    loc -> TLM_NAMESPACE.equals(loc.getNamespace()) && loc.getPath().endsWith(".png")
            );
            if (found.isEmpty()) {
                return FALLBACK_EMOJIS;
            }
            List<ResourceLocation> sorted = new ArrayList<>(found.keySet());
            sorted.sort(NATURAL_PATH_COMPARATOR);
            return List.copyOf(sorted);
        } catch (Exception ignored) {
            return FALLBACK_EMOJIS;
        }
    }

    private static final Comparator<ResourceLocation> NATURAL_PATH_COMPARATOR = (a, b) -> {
        String s1 = a.getPath();
        String s2 = b.getPath();
        int i = 0;
        int j = 0;
        int n1 = s1.length();
        int n2 = s2.length();
        while (i < n1 && j < n2) {
            char c1 = s1.charAt(i);
            char c2 = s2.charAt(j);
            if (Character.isDigit(c1) && Character.isDigit(c2)) {
                int start1 = i;
                while (i < n1 && Character.isDigit(s1.charAt(i))) {
                    i++;
                }
                int start2 = j;
                while (j < n2 && Character.isDigit(s2.charAt(j))) {
                    j++;
                }
                int numCmp = compareDigitRuns(s1.substring(start1, i), s2.substring(start2, j));
                if (numCmp != 0) {
                    return numCmp;
                }
            } else {
                if (c1 != c2) {
                    return Character.compare(c1, c2);
                }
                i++;
                j++;
            }
        }
        return Integer.compare(n1 - i, n2 - j);
    };

    private static int compareDigitRuns(String a, String b) {
        String ta = stripLeadingZeros(a);
        String tb = stripLeadingZeros(b);
        if (ta.length() != tb.length()) {
            return Integer.compare(ta.length(), tb.length());
        }
        int cmp = ta.compareTo(tb);
        return cmp != 0 ? cmp : Integer.compare(a.length(), b.length());
    }

    private static String stripLeadingZeros(String digits) {
        int idx = 0;
        while (idx < digits.length() - 1 && digits.charAt(idx) == '0') {
            idx++;
        }
        return digits.substring(idx);
    }
}
