package com.playermaid.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Renders an overhead speech bubble containing a Touhou Little Maid emoji above muted player maids.
 * Features elastic pop-in scaling (first 6 ticks) and smooth fade-out (last 12 ticks).
 */
public final class PlayerMaidEmojiRenderer {

    private static final float POP_IN_TICKS = 6.0F;
    private static final float FADE_OUT_TICKS = 12.0F;
    private static final float BASE_WORLD_SCALE = 0.025F;
    private static final float ICON_HALF = 12.0F; // 24x24 emoji
    private static final float BUBBLE_PAD = 4.0F; // 32x32 rounded bubble

    private record ActiveEmoji(ResourceLocation texture, long startGameTime, int durationTicks) {
    }

    private static final Map<UUID, ActiveEmoji> ACTIVE_EMOJIS = new ConcurrentHashMap<>();

    public static void showEmoji(UUID playerUuid, ResourceLocation texture, int durationTicks) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || playerUuid == null || texture == null || durationTicks <= 0) {
            return;
        }
        ACTIVE_EMOJIS.put(playerUuid, new ActiveEmoji(texture, mc.level.getGameTime(), durationTicks));
    }

    public static void clear() {
        ACTIVE_EMOJIS.clear();
    }

    @SubscribeEvent
    public void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        Player player = event.getEntity();
        if (player == null || player.level() == null || player.isInvisible()) {
            return;
        }

        ActiveEmoji active = ACTIVE_EMOJIS.get(player.getUUID());
        if (active == null) {
            return;
        }

        float elapsed = (player.level().getGameTime() - active.startGameTime()) + event.getPartialTick();
        if (elapsed < 0.0F) {
            elapsed = 0.0F;
        }
        if (elapsed >= active.durationTicks()) {
            ACTIVE_EMOJIS.remove(player.getUUID(), active);
            return;
        }

        // Elastic pop-in scale (first 6 ticks) and gentle fade-out (last 12 ticks)
        float animScale = 1.0F;
        float alpha = 1.0F;
        if (elapsed < POP_IN_TICKS) {
            float t = elapsed / POP_IN_TICKS;
            // Smooth elastic overshoot: 0.25 -> 1.12 -> 1.0
            float c1 = 1.70158F;
            float c3 = c1 + 1.0F;
            float inv = t - 1.0F;
            animScale = Math.max(0.2F, 1.0F + c3 * inv * inv * inv + c1 * inv * inv);
            alpha = Mth.clamp(t * 1.4F, 0.0F, 1.0F);
        } else if (elapsed > active.durationTicks() - FADE_OUT_TICKS) {
            float remain = active.durationTicks() - elapsed;
            alpha = Mth.clamp(remain / FADE_OUT_TICKS, 0.0F, 1.0F);
        }

        Minecraft mc = Minecraft.getInstance();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            // Position above player's nameplate, facing the camera
            pose.translate(0.0D, player.getBbHeight() + 0.95F, 0.0D);
            pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
            float worldScale = BASE_WORLD_SCALE * animScale;
            pose.scale(-worldScale, -worldScale, worldScale);

            Matrix4f matrix = pose.last().pose();

            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();

            float halfW = ICON_HALF + BUBBLE_PAD;
            float halfH = ICON_HALF + BUBBLE_PAD;

            // 1. Rounded cream-white bubble background + warm border + bottom pointer triangle
            drawRoundedBubble(matrix, -halfW, -halfH, halfW, halfH, alpha);

            // 2. 24x24 Touhou Little Maid emoji texture centered inside the bubble
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, active.texture());
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

            int iconAlpha = Math.round(255.0F * alpha);
            BufferBuilder texBuf = Tesselator.getInstance().getBuilder();
            texBuf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            texBuf.vertex(matrix, -ICON_HALF, ICON_HALF, -0.02F).uv(0.0F, 1.0F).color(255, 255, 255, iconAlpha).endVertex();
            texBuf.vertex(matrix, ICON_HALF, ICON_HALF, -0.02F).uv(1.0F, 1.0F).color(255, 255, 255, iconAlpha).endVertex();
            texBuf.vertex(matrix, ICON_HALF, -ICON_HALF, -0.02F).uv(1.0F, 0.0F).color(255, 255, 255, iconAlpha).endVertex();
            texBuf.vertex(matrix, -ICON_HALF, -ICON_HALF, -0.02F).uv(0.0F, 0.0F).color(255, 255, 255, iconAlpha).endVertex();
            BufferUploader.drawWithShader(texBuf.end());
        } finally {
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            pose.popPose();
        }
    }

    private static void drawRoundedBubble(Matrix4f matrix, float minX, float minY, float maxX, float maxY, float alpha) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

        // Soft warm-brown border (slightly larger chamfered rounded rect)
        int borderA = Math.round(225.0F * alpha);
        addRoundedRectQuads(buf, matrix, minX - 1.0F, minY - 1.0F, maxX + 1.0F, maxY + 1.0F, 0.01F, 140, 102, 86, borderA);

        // Soft cream-white interior
        int fillA = Math.round(238.0F * alpha);
        addRoundedRectQuads(buf, matrix, minX, minY, maxX, maxY, 0.0F, 252, 246, 234, fillA);

        // Small speech bubble tail below bottom center
        addQuad(buf, matrix, -3.5F, maxY, 3.5F, maxY + 2.5F, 0.01F, 140, 102, 86, borderA);
        addQuad(buf, matrix, -2.5F, maxY - 0.5F, 2.5F, maxY + 2.0F, 0.0F, 252, 246, 234, fillA);
        addQuad(buf, matrix, -1.5F, maxY + 2.0F, 1.5F, maxY + 4.0F, 0.01F, 140, 102, 86, borderA);
        addQuad(buf, matrix, -0.8F, maxY + 1.5F, 0.8F, maxY + 3.2F, 0.0F, 252, 246, 234, fillA);

        BufferUploader.drawWithShader(buf.end());
    }

    private static void addRoundedRectQuads(
            BufferBuilder buf,
            Matrix4f matrix,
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
        float corner = 2.0F;
        // Center horizontal band (full width, inset top & bottom by corner)
        addQuad(buf, matrix, minX, minY + corner, maxX, maxY - corner, z, r, g, b, a);
        // Top & bottom caps (inset left & right by corner)
        addQuad(buf, matrix, minX + corner, minY, maxX - corner, minY + corner, z, r, g, b, a);
        addQuad(buf, matrix, minX + corner, maxY - corner, maxX - corner, maxY, z, r, g, b, a);
    }

    private static void addQuad(
            BufferBuilder buf,
            Matrix4f matrix,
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
        buf.vertex(matrix, minX, maxY, z).color(r, g, b, a).endVertex();
        buf.vertex(matrix, maxX, maxY, z).color(r, g, b, a).endVertex();
        buf.vertex(matrix, maxX, minY, z).color(r, g, b, a).endVertex();
        buf.vertex(matrix, minX, minY, z).color(r, g, b, a).endVertex();
    }
}
