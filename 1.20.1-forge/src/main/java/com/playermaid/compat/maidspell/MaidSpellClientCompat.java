package com.playermaid.compat.maidspell;

import com.github.yimeng261.maidspell.client.model.SharedHaloModel;
import com.github.yimeng261.maidspell.item.bauble.transmogNecklace.TransmogHaloStyle;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.playermaid.client.MaidSpellClientCache;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.HashSet;
import java.util.Set;

/**
 * Client-side MaidSpell compat registering {@link PlayerMaidHaloLayer} on both default and slim
 * player renderers, providing fallback halo rendering when custom player model mods skip vanilla
 * {@link PlayerRenderer#render}, and driving smooth client-side fluid surface walking for Fox Leaf baubles.
 * Loaded ONLY on client when {@link MaidSpellCompat#isLoaded()} is {@code true}.
 */
public final class MaidSpellClientCompat {

    private static final float HALO_SCALE = 1.45F;
    private static final float DREAM_HALO_SCALE = 1.55F;

    private static final ResourceLocation[] DREAM_HALO_BASE = {
            new ResourceLocation("touhou_little_maid_spell", "textures/entity/maid/halo/dream_halo_1.png"),
            new ResourceLocation("touhou_little_maid_spell", "textures/entity/maid/halo/dream_halo_2.png"),
            new ResourceLocation("touhou_little_maid_spell", "textures/entity/maid/halo/dream_halo_3.png")
    };
    private static final ResourceLocation[] DREAM_HALO_PART_1 = {
            new ResourceLocation("touhou_little_maid_spell", "textures/entity/maid/halo/dream_halo_1_part_1.png"),
            new ResourceLocation("touhou_little_maid_spell", "textures/entity/maid/halo/dream_halo_2_part_1.png"),
            new ResourceLocation("touhou_little_maid_spell", "textures/entity/maid/halo/dream_halo_3_part_1.png")
    };
    private static final ResourceLocation[] DREAM_HALO_PART_2 = {
            new ResourceLocation("touhou_little_maid_spell", "textures/entity/maid/halo/dream_halo_1_part_2.png"),
            new ResourceLocation("touhou_little_maid_spell", "textures/entity/maid/halo/dream_halo_2_part_2.png"),
            new ResourceLocation("touhou_little_maid_spell", "textures/entity/maid/halo/dream_halo_3_part_2.png")
    };

    private static final Set<Integer> LAYER_RENDERED_ENTITIES = new HashSet<>();
    private static SharedHaloModel fallbackHaloModel;

    private MaidSpellClientCompat() {
    }

    static void registerClientEvents(IEventBus modEventBus) {
        modEventBus.addListener(MaidSpellClientCompat::onAddLayers);
        MinecraftForge.EVENT_BUS.register(new ClientHandler());
    }

    public static void beginPlayerRenderPass(int entityId) {
        LAYER_RENDERED_ENTITIES.remove(entityId);
    }

    static void markLayerRendered(int entityId) {
        LAYER_RENDERED_ENTITIES.add(entityId);
    }

    public static void renderFallbackHalo(
            Player player,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource buffer
    ) {
        if (LAYER_RENDERED_ENTITIES.remove(player.getId())) {
            return;
        }
        if (!(player instanceof AbstractClientPlayer clientPlayer)
                || clientPlayer.isInvisible()
                || clientPlayer.isSpectator()) {
            return;
        }
        if (!MaidRelationManager.getRelation(clientPlayer).hasMaster()) {
            return;
        }
        int styleIndex = MaidSpellClientCache.getHaloStyle(clientPlayer.getId());
        if (styleIndex < 0) {
            return;
        }

        SharedHaloModel model = getOrCreateFallbackHaloModel();

        float bodyYaw = Mth.rotLerp(partialTick, clientPlayer.yBodyRotO, clientPlayer.yBodyRot);
        float headYaw = Mth.rotLerp(partialTick, clientPlayer.yHeadRotO, clientPlayer.yHeadRot);
        float netHeadYaw = headYaw - bodyYaw;
        if (clientPlayer.isPassenger() && clientPlayer.getVehicle() instanceof LivingEntity vehicle) {
            bodyYaw = Mth.rotLerp(partialTick, vehicle.yBodyRotO, vehicle.yBodyRot);
            netHeadYaw = headYaw - bodyYaw;
            float clamped = Mth.wrapDegrees(netHeadYaw);
            if (clamped < -85.0F) {
                clamped = -85.0F;
            }
            if (clamped >= 85.0F) {
                clamped = 85.0F;
            }
            bodyYaw = headYaw - clamped;
            if (clamped * clamped > 2500.0F) {
                bodyYaw += clamped * 0.2F;
            }
            netHeadYaw = headYaw - bodyYaw;
        }
        float headPitch = Mth.lerp(partialTick, clientPlayer.xRotO, clientPlayer.getXRot());

        poseStack.pushPose();
        try {
            if (clientPlayer.hasPose(Pose.SLEEPING)) {
                Direction bedDirection = clientPlayer.getBedOrientation();
                float sleepYaw = bedDirection != null ? sleepDirectionToRotation(bedDirection) : bodyYaw;
                poseStack.mulPose(Axis.YP.rotationDegrees(sleepYaw));
                poseStack.mulPose(Axis.ZP.rotationDegrees(90.0F));
                poseStack.mulPose(Axis.YP.rotationDegrees(270.0F));
            } else {
                poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
                float swimAmount = clientPlayer.getSwimAmount(partialTick);
                float viewXRot = clientPlayer.getViewXRot(partialTick);
                if (clientPlayer.isFallFlying()) {
                    float flyTicks = clientPlayer.getFallFlyingTicks() + partialTick;
                    float flyFactor = Mth.clamp(flyTicks * flyTicks / 100.0F, 0.0F, 1.0F);
                    if (!clientPlayer.isAutoSpinAttack()) {
                        poseStack.mulPose(Axis.XP.rotationDegrees(flyFactor * (-90.0F - viewXRot)));
                    }
                    Vec3 viewVec = clientPlayer.getViewVector(partialTick);
                    Vec3 moveVec = clientPlayer.getDeltaMovementLerped(partialTick);
                    double moveHoriz = moveVec.horizontalDistanceSqr();
                    double viewHoriz = viewVec.horizontalDistanceSqr();
                    if (moveHoriz > 0.0D && viewHoriz > 0.0D) {
                        double dot = Mth.clamp(
                                (moveVec.x * viewVec.x + moveVec.z * viewVec.z) / Math.sqrt(moveHoriz * viewHoriz),
                                -1.0D,
                                1.0D
                        );
                        double cross = moveVec.x * viewVec.z - moveVec.z * viewVec.x;
                        poseStack.mulPose(Axis.YP.rotation((float) (Math.signum(cross) * Math.acos(dot))));
                    }
                } else if (swimAmount > 0.0F) {
                    float swimPitch = clientPlayer.isInWater()
                            || clientPlayer.isInFluidType((fluidType, height) -> clientPlayer.canSwimInFluidType(fluidType))
                            ? -90.0F - viewXRot
                            : -90.0F;
                    float lerpedPitch = Mth.lerp(swimAmount, 0.0F, swimPitch);
                    poseStack.mulPose(Axis.XP.rotationDegrees(lerpedPitch));
                    if (clientPlayer.isVisuallySwimming()) {
                        poseStack.translate(0.0F, -1.0F, 0.3F);
                    }
                }
            }

            poseStack.scale(0.9375F, 0.9375F, 0.9375F);
            poseStack.scale(-1.0F, -1.0F, 1.0F);
            poseStack.translate(0.0F, -1.501F, 0.0F);

            if (clientPlayer.isCrouching()) {
                poseStack.translate(0.0F, 4.2F / 16.0F, 0.0F);
            }
            poseStack.mulPose(Axis.YP.rotationDegrees(netHeadYaw));
            poseStack.mulPose(Axis.XP.rotationDegrees(headPitch));

            renderHaloGeometry(poseStack, buffer, model, clientPlayer, partialTick, styleIndex);
        } finally {
            poseStack.popPose();
        }
    }

    /**
     * Shared halo renderer used by both {@link PlayerMaidHaloLayer} (vanilla player model)
     * and {@link #renderFallbackHalo} (YSM and custom player models).
     */
    static void renderHaloGeometry(
            PoseStack poseStack,
            MultiBufferSource buffer,
            SharedHaloModel model,
            AbstractClientPlayer player,
            float partialTick,
            int styleIndex
    ) {
        // Position behind & slightly above the player's head, matching MaidSpell's vertical halo orientation
        poseStack.translate(0.0D, -0.52D, 0.62D);

        if (MaidSpellClientCache.isDreamHalo(styleIndex)) {
            int idx = MaidSpellClientCache.getDreamHaloIndex(styleIndex);
            float time = player.tickCount + partialTick;
            poseStack.scale(DREAM_HALO_SCALE, DREAM_HALO_SCALE, DREAM_HALO_SCALE);

            // Base static layer (180 deg, z = 0.0)
            poseStack.pushPose();
            poseStack.mulPose(Axis.ZP.rotationDegrees(180.0F));
            renderSingleHaloLayer(poseStack, buffer, model, DREAM_HALO_BASE[idx]);
            poseStack.popPose();

            // Inner rotating ring (z = +0.001, clockwise +2.4 deg/tick)
            poseStack.pushPose();
            poseStack.translate(0.0F, 0.0F, 0.001F);
            poseStack.mulPose(Axis.ZP.rotationDegrees(180.0F + time * 2.4F));
            renderSingleHaloLayer(poseStack, buffer, model, DREAM_HALO_PART_1[idx]);
            poseStack.popPose();

            // Outer counter-rotating ring (z = -0.001, counter-clockwise -1.9 deg/tick)
            poseStack.pushPose();
            poseStack.translate(0.0F, 0.0F, -0.001F);
            poseStack.mulPose(Axis.ZP.rotationDegrees(180.0F - time * 1.9F));
            renderSingleHaloLayer(poseStack, buffer, model, DREAM_HALO_PART_2[idx]);
            poseStack.popPose();
            return;
        }

        TransmogHaloStyle style = TransmogHaloStyle.byIndex(styleIndex);
        poseStack.mulPose(Axis.ZP.rotationDegrees((player.tickCount + partialTick) * 0.6F));
        poseStack.scale(HALO_SCALE, HALO_SCALE, HALO_SCALE);
        renderSingleHaloLayer(poseStack, buffer, model, style.texture());
    }

    private static void renderSingleHaloLayer(
            PoseStack poseStack,
            MultiBufferSource buffer,
            SharedHaloModel model,
            ResourceLocation texture
    ) {
        VertexConsumer consumer = buffer.getBuffer(RenderType.entityCutoutNoCull(texture));
        model.renderToBuffer(
                poseStack,
                consumer,
                LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY,
                1.0F,
                1.0F,
                1.0F,
                1.0F
        );
    }

    private static SharedHaloModel getOrCreateFallbackHaloModel() {
        if (fallbackHaloModel == null) {
            fallbackHaloModel = new SharedHaloModel(SharedHaloModel.createBodyLayer().bakeRoot());
        }
        return fallbackHaloModel;
    }

    private static float sleepDirectionToRotation(Direction facing) {
        return switch (facing) {
            case SOUTH -> 90.0F;
            case WEST -> 0.0F;
            case NORTH -> 270.0F;
            case EAST -> 180.0F;
            default -> 0.0F;
        };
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
            LAYER_RENDERED_ENTITIES.clear();
        }
    }
}
