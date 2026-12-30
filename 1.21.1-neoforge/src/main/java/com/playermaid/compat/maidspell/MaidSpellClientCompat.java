package com.playermaid.compat.maidspell;

import com.github.yimeng261.maidspell.client.model.AscensionHaloModel;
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
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashSet;
import java.util.Set;

/**
 * Client-side MaidSpell compat registering {@link PlayerMaidHaloLayer} on both WIDE and SLIM
 * player renderers, providing fallback halo rendering when custom player model mods skip vanilla
 * {@link PlayerRenderer#render}, and driving smooth client-side fluid surface walking for Fox Leaf baubles.
 * Loaded ONLY on client when {@link MaidSpellCompat#isLoaded()} is {@code true}.
 */
public final class MaidSpellClientCompat {

    private static final float HALO_SCALE = 1.45F;
    private static final float DREAM_HALO_SCALE = 1.55F;
    static final double HALO_OFFSET_Y = -0.52D;
    static final double HALO_OFFSET_Z = 0.62D;

    private static final ResourceLocation[] DREAM_HALO_BASE = {
            ResourceLocation.fromNamespaceAndPath(MaidSpellCompat.MOD_ID, "textures/entity/maid/halo/dream_halo_1.png"),
            ResourceLocation.fromNamespaceAndPath(MaidSpellCompat.MOD_ID, "textures/entity/maid/halo/dream_halo_2.png"),
            ResourceLocation.fromNamespaceAndPath(MaidSpellCompat.MOD_ID, "textures/entity/maid/halo/dream_halo_3.png")
    };
    private static final ResourceLocation[] DREAM_HALO_PART_1 = {
            ResourceLocation.fromNamespaceAndPath(MaidSpellCompat.MOD_ID, "textures/entity/maid/halo/dream_halo_1_part_1.png"),
            ResourceLocation.fromNamespaceAndPath(MaidSpellCompat.MOD_ID, "textures/entity/maid/halo/dream_halo_2_part_1.png"),
            ResourceLocation.fromNamespaceAndPath(MaidSpellCompat.MOD_ID, "textures/entity/maid/halo/dream_halo_3_part_1.png")
    };
    private static final ResourceLocation[] DREAM_HALO_PART_2 = {
            ResourceLocation.fromNamespaceAndPath(MaidSpellCompat.MOD_ID, "textures/entity/maid/halo/dream_halo_1_part_2.png"),
            ResourceLocation.fromNamespaceAndPath(MaidSpellCompat.MOD_ID, "textures/entity/maid/halo/dream_halo_2_part_2.png"),
            ResourceLocation.fromNamespaceAndPath(MaidSpellCompat.MOD_ID, "textures/entity/maid/halo/dream_halo_3_part_2.png")
    };

    private static final Set<Integer> LAYER_RENDERED_ENTITIES = new HashSet<>();
    private static AscensionHaloModel fallbackHaloModel;

    private MaidSpellClientCompat() {
    }

    static void registerClientEvents(IEventBus modEventBus) {
        modEventBus.addListener(MaidSpellClientCompat::onAddLayers);
        NeoForge.EVENT_BUS.register(new ClientHandler());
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

        AscensionHaloModel model = getOrCreateFallbackHaloModel();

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
            float entityScale = clientPlayer.getScale();
            if (entityScale != 1.0F) {
                poseStack.scale(entityScale, entityScale, entityScale);
            }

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

            poseStack.translate(0.0D, HALO_OFFSET_Y, HALO_OFFSET_Z);
            renderHaloLayers(model, poseStack, buffer, clientPlayer, partialTick, styleIndex);
        } finally {
            poseStack.popPose();
        }
    }

    /**
     * Renders either the 3-layer counter-rotating Dream Cat Crystal halo ({@code haloStyle >= 100})
     * or the single-layer Transmog Necklace halo ({@code 0..2}) using depth-writing cutout rendering.
     */
    static void renderHaloLayers(
            AscensionHaloModel model,
            PoseStack poseStack,
            MultiBufferSource buffer,
            AbstractClientPlayer player,
            float partialTick,
            int haloStyle
    ) {
        float age = player.tickCount + partialTick;
        if (haloStyle >= MaidSpellClientCache.DREAM_HALO_OFFSET) {
            int dreamIdx = Mth.clamp(haloStyle - MaidSpellClientCache.DREAM_HALO_OFFSET, 0, 2);

            // Layer 1: static base
            poseStack.pushPose();
            poseStack.mulPose(Axis.ZP.rotationDegrees(180.0F));
            poseStack.scale(DREAM_HALO_SCALE, DREAM_HALO_SCALE, DREAM_HALO_SCALE);
            VertexConsumer baseConsumer = buffer.getBuffer(RenderType.entityCutoutNoCull(DREAM_HALO_BASE[dreamIdx]));
            model.renderToBuffer(poseStack, baseConsumer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, -1);
            poseStack.popPose();

            // Layer 2: inner ring (clockwise, slight +Z offset against Z-fighting)
            poseStack.pushPose();
            poseStack.translate(0.0D, 0.0D, 0.001D);
            poseStack.mulPose(Axis.ZP.rotationDegrees(180.0F + age * 2.4F));
            poseStack.scale(DREAM_HALO_SCALE, DREAM_HALO_SCALE, DREAM_HALO_SCALE);
            VertexConsumer part1Consumer = buffer.getBuffer(RenderType.entityCutoutNoCull(DREAM_HALO_PART_1[dreamIdx]));
            model.renderToBuffer(poseStack, part1Consumer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, -1);
            poseStack.popPose();

            // Layer 3: outer ring (counter-clockwise, slight -Z offset against Z-fighting)
            poseStack.pushPose();
            poseStack.translate(0.0D, 0.0D, -0.001D);
            poseStack.mulPose(Axis.ZP.rotationDegrees(180.0F - age * 1.9F));
            poseStack.scale(DREAM_HALO_SCALE, DREAM_HALO_SCALE, DREAM_HALO_SCALE);
            VertexConsumer part2Consumer = buffer.getBuffer(RenderType.entityCutoutNoCull(DREAM_HALO_PART_2[dreamIdx]));
            model.renderToBuffer(poseStack, part2Consumer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, -1);
            poseStack.popPose();
            return;
        }

        TransmogHaloStyle style = TransmogHaloStyle.byIndex(haloStyle);
        poseStack.pushPose();
        poseStack.mulPose(Axis.ZP.rotationDegrees(age * 0.6F));
        poseStack.scale(HALO_SCALE, HALO_SCALE, HALO_SCALE);
        VertexConsumer consumer = buffer.getBuffer(RenderType.entityCutoutNoCull(style.texture()));
        model.renderToBuffer(poseStack, consumer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, -1);
        poseStack.popPose();
    }

    private static AscensionHaloModel getOrCreateFallbackHaloModel() {
        if (fallbackHaloModel == null) {
            fallbackHaloModel = new AscensionHaloModel(AscensionHaloModel.createBodyLayer().bakeRoot());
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
            LAYER_RENDERED_ENTITIES.clear();
        }
    }
}
