package com.playermaid.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Renders overhead Touhou Little Maid emoji bubbles above contracted player maids.
 * Invoked from {@code EntityRenderDispatcherMixin} so it works with both vanilla player models
 * and model-replacement mods (such as Yes Steve Model). Uses vanilla {@link MultiBufferSource}
 * RenderTypes (no raw RenderSystem state mutations) for full shader and mod compatibility.
 */
public final class PlayerMaidEmojiRenderer {

    private static final float BASE_SCALE = 0.025F;
    private static final float FADE_IN_TICKS = 6.0F;
    private static final float FADE_OUT_TICKS = 12.0F;

    private record ActiveEmoji(ResourceLocation texture, long startGameTime, int durationTicks) {
    }

    private static final Map<UUID, ActiveEmoji> ACTIVE_EMOJIS = new ConcurrentHashMap<>();

    private PlayerMaidEmojiRenderer() {
    }

    public static void showEmoji(UUID playerUuid, ResourceLocation texture, int durationTicks) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || playerUuid == null || texture == null || durationTicks <= 0) {
            return;
        }
        int duration = Math.max(20, durationTicks);
        ACTIVE_EMOJIS.put(playerUuid, new ActiveEmoji(texture, level.getGameTime(), duration));
    }

    public static void clear() {
        ACTIVE_EMOJIS.clear();
    }

    public static boolean hasActiveEmoji(UUID playerUuid) {
        if (playerUuid == null) {
            return false;
        }
        ActiveEmoji active = ACTIVE_EMOJIS.get(playerUuid);
        if (active == null) {
            return false;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return false;
        }
        return (level.getGameTime() - active.startGameTime()) < active.durationTicks();
    }

    public static void renderForPlayer(
            Player player,
            float partialTick,
            PoseStack pose,
            MultiBufferSource bufferSource
    ) {
        if (player == null || player.level() == null || player.isInvisible() || player.isSpectator()) {
            return;
        }
        ActiveEmoji active = ACTIVE_EMOJIS.get(player.getUUID());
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
            ACTIVE_EMOJIS.remove(player.getUUID(), active);
            return;
        }

        float animScale;
        float alpha;
        if (elapsed < FADE_IN_TICKS) {
            float t = Mth.clamp(elapsed / FADE_IN_TICKS, 0.0F, 1.0F);
            // Gentle spring ease-out-back pop-in
            float c1 = 1.70158F;
            float c3 = c1 + 1.0F;
            float inv = t - 1.0F;
            float eased = 1.0F + c3 * inv * inv * inv + c1 * inv * inv;
            animScale = 0.35F + 0.65F * eased;
            alpha = t;
        } else if (elapsed > active.durationTicks() - FADE_OUT_TICKS) {
            float remain = Mth.clamp((active.durationTicks() - elapsed) / FADE_OUT_TICKS, 0.0F, 1.0F);
            animScale = 0.85F + 0.15F * remain;
            alpha = remain;
        } else {
            animScale = 1.0F;
            alpha = 1.0F;
        }

        int alphaInt = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
        if (alphaInt <= 4) {
            return;
        }

        pose.pushPose();
        try {
            // Position slightly above the player's nameplate with gentle float
            float bob = Mth.sin(elapsed * 0.15F) * 0.035F;
            pose.translate(0.0D, player.getBbHeight() + 0.95D + bob, 0.0D);
            pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
            float worldScale = BASE_SCALE * animScale;
            // Match 1.20.1 EntityRenderer#renderNameTag billboard orientation (-X, -Y, +Z; -Z faces camera)
            pose.scale(-worldScale, -worldScale, worldScale);

            Matrix4f mat = pose.last().pose();

            // 1. Soft rounded parchment-cream speech bubble backdrop + 1px border + bottom tail (non-overlapping strips)
            VertexConsumer bgConsumer = bufferSource.getBuffer(RenderType.textBackground());
            int borderAlpha = Mth.clamp(Math.round(alpha * 220.0F), 0, 255);
            int fillAlpha = Mth.clamp(Math.round(alpha * 238.0F), 0, 255);

            // Outer 1px border ring at z = 0.01F (non-overlapping strips prevent translucent double-blending)
            emitSolidQuad(bgConsumer, mat, -15.0F, -16.0F, 15.0F, -15.0F, 0.01F, 138, 102, 128, borderAlpha); // top
            emitSolidQuad(bgConsumer, mat, -15.0F, 15.0F, -3.0F, 16.0F, 0.01F, 138, 102, 128, borderAlpha);   // bottom-left
            emitSolidQuad(bgConsumer, mat, 3.0F, 15.0F, 15.0F, 16.0F, 0.01F, 138, 102, 128, borderAlpha);     // bottom-right
            emitSolidQuad(bgConsumer, mat, -16.0F, -15.0F, -15.0F, 15.0F, 0.01F, 138, 102, 128, borderAlpha); // left
            emitSolidQuad(bgConsumer, mat, 15.0F, -15.0F, 16.0F, 15.0F, 0.01F, 138, 102, 128, borderAlpha);   // right
            // Tail border
            emitSolidQuad(bgConsumer, mat, -4.0F, 16.0F, -2.0F, 17.5F, 0.01F, 138, 102, 128, borderAlpha);
            emitSolidQuad(bgConsumer, mat, 2.0F, 16.0F, 4.0F, 17.5F, 0.01F, 138, 102, 128, borderAlpha);
            emitSolidQuad(bgConsumer, mat, -2.0F, 17.5F, 2.0F, 19.5F, 0.01F, 138, 102, 128, borderAlpha);

            // Inner warm cream fill at z = 0.0F (non-overlapping strips)
            emitSolidQuad(bgConsumer, mat, -15.0F, -15.0F, 15.0F, 15.0F, 0.0F, 252, 246, 236, fillAlpha);
            emitSolidQuad(bgConsumer, mat, -3.0F, 15.0F, 3.0F, 16.0F, 0.0F, 252, 246, 236, fillAlpha);
            emitSolidQuad(bgConsumer, mat, -2.0F, 16.0F, 2.0F, 17.5F, 0.0F, 252, 246, 236, fillAlpha);

            // 2. Centered 24x24 Touhou Little Maid emoji texture at z = -0.02F (closest to camera)
            VertexConsumer iconConsumer = bufferSource.getBuffer(RenderType.text(active.texture()));
            emitTexturedQuad(iconConsumer, mat, -12.0F, -12.0F, 12.0F, 12.0F, -0.02F, 255, 255, 255, alphaInt);
        } finally {
            pose.popPose();
        }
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

    private static void emitTexturedQuad(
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
        consumer.vertex(mat, minX, maxY, z).color(r, g, b, a).uv(0.0F, 1.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
        consumer.vertex(mat, maxX, maxY, z).color(r, g, b, a).uv(1.0F, 1.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
        consumer.vertex(mat, maxX, minY, z).color(r, g, b, a).uv(1.0F, 0.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
        consumer.vertex(mat, minX, minY, z).color(r, g, b, a).uv(0.0F, 0.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
    }
}
