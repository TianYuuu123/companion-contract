package com.playermaid.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Renders Touhou Little Maid style overhead speech text bubbles above speaking player maids.
 * Invoked from {@code EntityRenderDispatcherMixin} so it works seamlessly with YSM and other
 * custom player model mods, and shifts upward automatically when an overhead emoji bubble is active.
 */
public final class PlayerMaidTextBubbleRenderer {

    private static final float BASE_SCALE = 0.022F;
    private static final float FADE_IN_TICKS = 6.0F;
    private static final float FADE_OUT_TICKS = 12.0F;
    private static final int MAX_LINE_WIDTH = 148;
    private static final int MAX_LINES = 3;
    private static final int LINE_HEIGHT = 10;
    private static final int PAD_X = 6;
    private static final int PAD_Y = 4;

    private record ActiveBubble(Component text, long startGameTime, int durationTicks) {
    }

    private static final Map<UUID, ActiveBubble> ACTIVE_BUBBLES = new ConcurrentHashMap<>();

    private PlayerMaidTextBubbleRenderer() {
    }

    public static void showBubble(UUID playerUuid, Component text, int durationTicks) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || playerUuid == null || text == null || text.getString().isBlank()) {
            return;
        }
        ACTIVE_BUBBLES.put(playerUuid, new ActiveBubble(
                text,
                level.getGameTime(),
                Math.max(20, durationTicks)
        ));
    }

    public static void clear() {
        ACTIVE_BUBBLES.clear();
    }

    public static void renderForPlayer(
            Player player,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource
    ) {
        if (player == null || player.isInvisible() || player.isSpectator()) {
            return;
        }
        ActiveBubble active = ACTIVE_BUBBLES.get(player.getUUID());
        if (active == null) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }

        float elapsed = (level.getGameTime() - active.startGameTime()) + partialTick;
        if (elapsed < 0.0F) {
            elapsed = 0.0F;
        }
        if (elapsed >= active.durationTicks()) {
            ACTIVE_BUBBLES.remove(player.getUUID(), active);
            return;
        }

        float animScale;
        float alpha;
        if (elapsed < FADE_IN_TICKS) {
            float t = Mth.clamp(elapsed / FADE_IN_TICKS, 0.0F, 1.0F);
            float c1 = 1.70158F;
            float c3 = c1 + 1.0F;
            float inv = t - 1.0F;
            float eased = 1.0F + c3 * inv * inv * inv + c1 * inv * inv;
            animScale = 0.35F + 0.65F * eased;
            alpha = t;
        } else if (elapsed > active.durationTicks() - FADE_OUT_TICKS) {
            float remain = Mth.clamp((active.durationTicks() - elapsed) / FADE_OUT_TICKS, 0.0F, 1.0F);
            animScale = 0.88F + 0.12F * remain;
            alpha = remain;
        } else {
            animScale = 1.0F;
            alpha = 1.0F;
        }

        int textAlpha = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
        if (textAlpha <= 4) {
            return;
        }

        Font font = mc.font;
        List<String> lines = wrapCjkLines(font, active.text().getString(), MAX_LINE_WIDTH, MAX_LINES);
        if (lines.isEmpty()) {
            return;
        }

        int maxLineW = 0;
        for (String line : lines) {
            maxLineW = Math.max(maxLineW, font.width(line));
        }

        int boxW = Math.max(24, maxLineW + PAD_X * 2);
        int boxH = lines.size() * LINE_HEIGHT + PAD_Y * 2 - 1;
        float halfW = boxW / 2.0F;
        float topY = -boxH - 4.0F;
        float bottomY = -4.0F;

        boolean hasEmoji = PlayerMaidEmojiRenderer.hasActiveEmoji(player.getUUID());
        double baseHeight = player.getBbHeight() + (hasEmoji ? 1.78D : 0.90D);
        float bob = Mth.sin(elapsed * 0.14F) * 0.03F;

        poseStack.pushPose();
        try {
            poseStack.translate(0.0D, baseHeight + bob, 0.0D);
            poseStack.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
            float finalScale = BASE_SCALE * animScale;
            // Match 1.20.1 EntityRenderer#renderNameTag billboard orientation (-X, -Y, +Z; -Z faces camera)
            poseStack.scale(-finalScale, -finalScale, finalScale);

            Matrix4f mat = poseStack.last().pose();

            // 1. Cream parchment bubble backdrop + warm rose-brown 1px border + bottom tail (non-overlapping quads)
            VertexConsumer bg = bufferSource.getBuffer(RenderType.textBackground());
            int borderAlpha = Mth.clamp(Math.round(alpha * 224.0F), 0, 255);
            int fillAlpha = Mth.clamp(Math.round(alpha * 240.0F), 0, 255);
            int br = 148, bgCol = 86, bb = 98;
            int fr = 252, fg = 246, fb = 236;

            // Outer 1px border strips at z = 0.01F
            emitSolidQuad(bg, mat, -halfW + 1.0F, topY - 1.0F, halfW - 1.0F, topY, 0.01F, br, bgCol, bb, borderAlpha); // top
            emitSolidQuad(bg, mat, -halfW + 1.0F, bottomY, -3.0F, bottomY + 1.0F, 0.01F, br, bgCol, bb, borderAlpha); // bottom-left
            emitSolidQuad(bg, mat, 3.0F, bottomY, halfW - 1.0F, bottomY + 1.0F, 0.01F, br, bgCol, bb, borderAlpha);   // bottom-right
            emitSolidQuad(bg, mat, -halfW, topY, -halfW + 1.0F, bottomY, 0.01F, br, bgCol, bb, borderAlpha);          // left
            emitSolidQuad(bg, mat, halfW - 1.0F, topY, halfW, bottomY, 0.01F, br, bgCol, bb, borderAlpha);            // right

            // Bottom speech tail border at z = 0.01F
            emitSolidQuad(bg, mat, -4.0F, bottomY + 1.0F, -2.0F, bottomY + 2.5F, 0.01F, br, bgCol, bb, borderAlpha);
            emitSolidQuad(bg, mat, 2.0F, bottomY + 1.0F, 4.0F, bottomY + 2.5F, 0.01F, br, bgCol, bb, borderAlpha);
            emitSolidQuad(bg, mat, -2.0F, bottomY + 2.5F, 2.0F, bottomY + 4.0F, 0.01F, br, bgCol, bb, borderAlpha);

            // Inner cream fill at z = 0.0F
            emitSolidQuad(bg, mat, -halfW + 1.0F, topY, halfW - 1.0F, bottomY, 0.0F, fr, fg, fb, fillAlpha);
            emitSolidQuad(bg, mat, -3.0F, bottomY, 3.0F, bottomY + 1.0F, 0.0F, fr, fg, fb, fillAlpha);
            emitSolidQuad(bg, mat, -2.0F, bottomY + 1.0F, 2.0F, bottomY + 2.5F, 0.0F, fr, fg, fb, fillAlpha);

            // 2. Centered text lines at z = -0.02F (closest to camera in 1.20.1)
            poseStack.translate(0.0F, 0.0F, -0.02F);
            Matrix4f textMat = poseStack.last().pose();
            int textColor = (textAlpha << 24) | 0x3B2A1E;
            float lineY = topY + PAD_Y;
            for (String line : lines) {
                float lineX = -font.width(line) / 2.0F;
                font.drawInBatch(
                        line,
                        lineX,
                        lineY,
                        textColor,
                        false,
                        textMat,
                        bufferSource,
                        Font.DisplayMode.NORMAL,
                        0,
                        LightTexture.FULL_BRIGHT
                );
                lineY += LINE_HEIGHT;
            }
        } finally {
            poseStack.popPose();
        }
    }

    private static List<String> wrapCjkLines(Font font, String raw, int maxWidth, int maxLines) {
        List<String> lines = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return lines;
        }
        String text = raw.replace('\r', ' ').replace('\n', ' ').trim();
        List<String> tokens = tokenize(text);
        StringBuilder current = new StringBuilder();
        boolean truncated = false;

        for (int idx = 0; idx < tokens.size(); idx++) {
            String token = tokens.get(idx);
            if (" ".equals(token)) {
                if (current.isEmpty()) {
                    continue;
                }
                if (font.width(current + token) <= maxWidth) {
                    current.append(token);
                } else {
                    lines.add(current.toString().stripTrailing());
                    current.setLength(0);
                    if (lines.size() >= maxLines) {
                        truncated = idx + 1 < tokens.size();
                        break;
                    }
                }
                continue;
            }

            if (font.width(current + token) <= maxWidth) {
                current.append(token);
                continue;
            }

            if (!current.isEmpty()) {
                lines.add(current.toString().stripTrailing());
                current.setLength(0);
                if (lines.size() >= maxLines) {
                    truncated = true;
                    break;
                }
            }

            if (font.width(token) <= maxWidth) {
                current.append(token);
            } else {
                int i = 0;
                while (i < token.length()) {
                    int cp = token.codePointAt(i);
                    int len = Character.charCount(cp);
                    String ch = token.substring(i, i + len);
                    if (!current.isEmpty() && font.width(current + ch) > maxWidth) {
                        lines.add(current.toString());
                        current.setLength(0);
                        if (lines.size() >= maxLines) {
                            truncated = true;
                            break;
                        }
                    }
                    current.append(ch);
                    i += len;
                }
                if (truncated) {
                    break;
                }
            }
        }

        if (!truncated && !current.isEmpty() && lines.size() < maxLines) {
            lines.add(current.toString().stripTrailing());
        } else if (!current.isEmpty() && lines.size() >= maxLines) {
            truncated = true;
        }

        if (truncated && !lines.isEmpty()) {
            int lastIdx = lines.size() - 1;
            String last = lines.get(lastIdx);
            String ellipsis = "...";
            int ellipsisW = font.width(ellipsis);
            if (font.width(last + ellipsis) > maxWidth) {
                last = font.plainSubstrByWidth(last, Math.max(0, maxWidth - ellipsisW));
            }
            lines.set(lastIdx, last.stripTrailing() + ellipsis);
        }

        return lines;
    }

    private static List<String> tokenize(String text) {
        List<String> tokens = new ArrayList<>();
        int i = 0;
        int len = text.length();
        while (i < len) {
            int cp = text.codePointAt(i);
            int charLen = Character.charCount(cp);
            if (cp == ' ' || cp == '\t') {
                tokens.add(" ");
                i += charLen;
            } else if ((cp >= 'A' && cp <= 'Z') || (cp >= 'a' && cp <= 'z') || (cp >= '0' && cp <= '9')
                    || cp == '.' || cp == '_' || cp == '\'') {
                int start = i;
                i += charLen;
                while (i < len) {
                    int next = text.codePointAt(i);
                    if (!((next >= 'A' && next <= 'Z') || (next >= 'a' && next <= 'z') || (next >= '0' && next <= '9')
                            || next == '.' || next == '_' || next == '\'')) {
                        break;
                    }
                    i += Character.charCount(next);
                }
                tokens.add(text.substring(start, i));
            } else {
                tokens.add(text.substring(i, i + charLen));
                i += charLen;
            }
        }
        return tokens;
    }

    private static void emitSolidQuad(
            VertexConsumer consumer,
            Matrix4f mat,
            float minX,
            float minY,
            float maxX,
            float maxY,
            float z,
            int r,
            int g,
            int b,
            int a
    ) {
        consumer.vertex(mat, minX, maxY, z).color(r, g, b, a).uv2(LightTexture.FULL_BRIGHT).endVertex();
        consumer.vertex(mat, maxX, maxY, z).color(r, g, b, a).uv2(LightTexture.FULL_BRIGHT).endVertex();
        consumer.vertex(mat, maxX, minY, z).color(r, g, b, a).uv2(LightTexture.FULL_BRIGHT).endVertex();
        consumer.vertex(mat, minX, minY, z).color(r, g, b, a).uv2(LightTexture.FULL_BRIGHT).endVertex();
    }
}
