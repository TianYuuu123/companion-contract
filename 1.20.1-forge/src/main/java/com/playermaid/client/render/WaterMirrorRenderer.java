package com.playermaid.client.render;

import com.github.tartaricacid.touhoulittlemaid.entity.item.EntityBroom;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.playermaid.network.SyncRitualReflectionPacket;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side Water Mirror reflection renderer for:
 * 1. Inverted translucent cyan-blue player reflection beneath the water surface during the
 *    Narcissus Water Mirror Self-Contract ritual.
 * 2. Seated translucent cyan-blue player reflection riding behind a solo self-contracted player
 *    on Marisa's Broom, accompanied by subtle starlight and water-mist particles.
 */
public final class WaterMirrorRenderer {

    private static final long STALE_TIMEOUT_MS = 1500L;

    private static final class ClientRitualState {
        double waterX;
        double waterY;
        double waterZ;
        float prevProgress;
        float progress;
        float yaw;
        long lastUpdatedMs;
    }

    private static final Map<UUID, ClientRitualState> ACTIVE_RITUALS = new ConcurrentHashMap<>();

    public static void updateRitualState(SyncRitualReflectionPacket packet) {
        if (!packet.active() || packet.progress() <= 0.0F) {
            ACTIVE_RITUALS.remove(packet.playerUuid());
            return;
        }
        long now = System.currentTimeMillis();
        ACTIVE_RITUALS.compute(packet.playerUuid(), (uuid, existing) -> {
            ClientRitualState state = existing != null ? existing : new ClientRitualState();
            state.prevProgress = existing != null ? existing.progress : packet.progress();
            state.progress = packet.progress();
            state.waterX = packet.waterX();
            state.waterY = packet.waterY();
            state.waterZ = packet.waterZ();
            state.yaw = packet.yaw();
            state.lastUpdatedMs = now;
            return state;
        });
    }

    public static void clear() {
        ACTIVE_RITUALS.clear();
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.isPaused()) {
            return;
        }

        // Prune stale ritual states if server stop packet was missed
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, ClientRitualState>> it = ACTIVE_RITUALS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ClientRitualState> entry = it.next();
            ClientRitualState state = entry.getValue();
            if (now - state.lastUpdatedMs > STALE_TIMEOUT_MS) {
                it.remove();
                continue;
            }
            // Spawn gentle swirling halo particles around the water mirror surface
            if (level.getGameTime() % 3 == 0) {
                double angle = (level.getGameTime() * 0.25D) % (Math.PI * 2.0D);
                double r = 0.65D + (1.0D - state.progress) * 0.45D;
                double px = state.waterX + Math.cos(angle) * r;
                double pz = state.waterZ + Math.sin(angle) * r;
                level.addParticle(ParticleTypes.END_ROD, px, state.waterY + 0.08D, pz, 0.0D, 0.015D, 0.0D);
                if (level.random.nextFloat() < 0.5F) {
                    level.addParticle(ParticleTypes.SPLASH, state.waterX, state.waterY + 0.05D, state.waterZ, 0.0D, 0.02D, 0.0D);
                }
            }
        }

        // Spawn subtle starlight & water-mist particles behind solo self-contract broom riders
        if (level.getGameTime() % 3 == 0) {
            for (Entity entity : level.entitiesForRendering()) {
                if (!(entity instanceof EntityBroom broom) || !broom.isAlive()) {
                    continue;
                }
                List<Entity> passengers = broom.getPassengers();
                if (passengers.size() != 1 || !(passengers.get(0) instanceof AbstractClientPlayer driver)) {
                    continue;
                }
                if (!MaidRelationManager.isSelfContract(driver)) {
                    continue;
                }
                double rad = broom.getYRot() * Mth.DEG_TO_RAD;
                double seatX = driver.getX() + Math.sin(rad) * 0.55D;
                double seatY = driver.getY() + 0.65D;
                double seatZ = driver.getZ() - Math.cos(rad) * 0.55D;
                double ox = (level.random.nextDouble() - 0.5D) * 0.35D;
                double oy = (level.random.nextDouble() - 0.5D) * 0.35D;
                double oz = (level.random.nextDouble() - 0.5D) * 0.35D;
                level.addParticle(ParticleTypes.END_ROD, seatX + ox, seatY + oy, seatZ + oz, 0.0D, 0.01D, 0.0D);
                if (level.random.nextFloat() < 0.6F) {
                    level.addParticle(ParticleTypes.SPLASH, seatX + ox, seatY + oy - 0.15D, seatZ + oz, 0.0D, 0.01D, 0.0D);
                }
            }
        }
    }

    @SubscribeEvent
    public void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }

        float partialTick = event.getPartialTick();
        PoseStack poseStack = event.getPoseStack();
        Vec3 camPos = event.getCamera().getPosition();
        MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();

        // 1. Render active Water Mirror ritual reflections beneath the water surface
        if (!ACTIVE_RITUALS.isEmpty()) {
            long now = System.currentTimeMillis();
            for (Map.Entry<UUID, ClientRitualState> entry : ACTIVE_RITUALS.entrySet()) {
                ClientRitualState state = entry.getValue();
                if (now - state.lastUpdatedMs > STALE_TIMEOUT_MS) {
                    continue;
                }
                if (level.getPlayerByUUID(entry.getKey()) instanceof AbstractClientPlayer player) {
                    renderRitualWaterReflection(mc, poseStack, bufferSource, camPos, player, state, partialTick);
                }
            }
        }

        // 2. Render seated Water Mirror companion reflection on Marisa's Broom for solo self-contracted riders
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof EntityBroom broom) || !broom.isAlive()) {
                continue;
            }
            List<Entity> passengers = broom.getPassengers();
            if (passengers.size() != 1 || !(passengers.get(0) instanceof AbstractClientPlayer driver)) {
                continue;
            }
            if (!MaidRelationManager.isSelfContract(driver)) {
                continue;
            }
            renderBroomRearReflection(mc, poseStack, bufferSource, camPos, broom, driver, partialTick);
        }
    }

    private static void renderRitualWaterReflection(
            Minecraft mc,
            PoseStack poseStack,
            MultiBufferSource.BufferSource bufferSource,
            Vec3 camPos,
            AbstractClientPlayer player,
            ClientRitualState state,
            float partialTick
    ) {
        PlayerRenderer playerRenderer = resolvePlayerRenderer(mc, player);
        if (playerRenderer == null) {
            return;
        }

        float progress = Mth.clamp(Mth.lerp(partialTick, state.prevProgress, state.progress), 0.0F, 1.0F);
        float time = player.tickCount + partialTick;
        double waveBob = Math.sin(time * 0.16D) * 0.045D;
        double riseOffset = -0.35D + progress * 0.37D;

        float alpha = Mth.clamp(0.30F + progress * 0.45F, 40.0F / 255.0F, 210.0F / 255.0F);
        float red = Mth.clamp((115.0F + progress * 75.0F) / 255.0F, 0.0F, 1.0F);
        float green = Mth.clamp((215.0F + progress * 35.0F) / 255.0F, 0.0F, 1.0F);
        float blue = 1.0F;

        ResourceLocation skin = player.getSkinTextureLocation();
        RenderType renderType = RenderType.entityTranslucent(skin);
        PlayerModel<AbstractClientPlayer> model = playerRenderer.getModel();

        boolean oldRiding = model.riding;
        boolean oldCrouching = model.crouching;
        boolean oldYoung = model.young;

        poseStack.pushPose();
        try {
            poseStack.translate(
                    state.waterX - camPos.x,
                    state.waterY + riseOffset + waveBob - camPos.y,
                    state.waterZ - camPos.z
            );
            // Invert vertically across the water plane to form an upside-down mirror reflection
            poseStack.scale(1.0F, -1.0F, 1.0F);
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - state.yaw));
            poseStack.scale(-1.0F, -1.0F, 1.0F);
            poseStack.scale(0.9375F, 0.9375F, 0.9375F);
            poseStack.translate(0.0F, -1.501F, 0.0F);

            model.riding = false;
            model.crouching = false;
            model.young = false;
            model.setupAnim(player, 0.0F, 0.0F, time, 0.0F, -20.0F);

            VertexConsumer consumer = bufferSource.getBuffer(renderType);
            model.renderToBuffer(poseStack, consumer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, red, green, blue, alpha);
            bufferSource.endBatch(renderType);
        } finally {
            model.riding = oldRiding;
            model.crouching = oldCrouching;
            model.young = oldYoung;
            poseStack.popPose();
        }
    }

    private static void renderBroomRearReflection(
            Minecraft mc,
            PoseStack poseStack,
            MultiBufferSource.BufferSource bufferSource,
            Vec3 camPos,
            EntityBroom broom,
            AbstractClientPlayer driver,
            float partialTick
    ) {
        PlayerRenderer playerRenderer = resolvePlayerRenderer(mc, driver);
        if (playerRenderer == null) {
            return;
        }

        float broomYaw = Mth.rotLerp(partialTick, broom.yRotO, broom.getYRot());
        double rad = broomYaw * Mth.DEG_TO_RAD;
        float time = driver.tickCount + partialTick;
        double gentleFloat = Math.sin(time * 0.12D) * 0.025D;

        double seatX = Mth.lerp(partialTick, driver.xo, driver.getX()) + Math.sin(rad) * 0.55D;
        double seatY = Mth.lerp(partialTick, driver.yo, driver.getY()) + 0.08D + gentleFloat;
        double seatZ = Mth.lerp(partialTick, driver.zo, driver.getZ()) - Math.cos(rad) * 0.55D;

        float red = 128.0F / 255.0F;
        float green = 226.0F / 255.0F;
        float blue = 1.0F;
        float alpha = 160.0F / 255.0F;
        ResourceLocation skin = driver.getSkinTextureLocation();
        RenderType renderType = RenderType.entityTranslucent(skin);
        PlayerModel<AbstractClientPlayer> model = playerRenderer.getModel();

        boolean oldRiding = model.riding;
        boolean oldCrouching = model.crouching;
        boolean oldYoung = model.young;

        poseStack.pushPose();
        try {
            poseStack.translate(seatX - camPos.x, seatY - camPos.y, seatZ - camPos.z);
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - broomYaw));
            poseStack.scale(-1.0F, -1.0F, 1.0F);
            poseStack.scale(0.9375F, 0.9375F, 0.9375F);
            poseStack.translate(0.0F, -1.501F, 0.0F);

            model.riding = true;
            model.crouching = false;
            model.young = false;
            float headYawOffset = Mth.sin(time * 0.05F) * 6.0F;
            model.setupAnim(driver, 0.0F, 0.0F, time, headYawOffset, 4.0F);

            VertexConsumer consumer = bufferSource.getBuffer(renderType);
            model.renderToBuffer(poseStack, consumer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, red, green, blue, alpha);
            bufferSource.endBatch(renderType);
        } finally {
            model.riding = oldRiding;
            model.crouching = oldCrouching;
            model.young = oldYoung;
            poseStack.popPose();
        }
    }

    private static PlayerRenderer resolvePlayerRenderer(Minecraft mc, AbstractClientPlayer player) {
        EntityRenderer<? super AbstractClientPlayer> renderer = mc.getEntityRenderDispatcher().getRenderer(player);
        return renderer instanceof PlayerRenderer pr ? pr : null;
    }
}
