package com.playermaid.compat.maidspell;

import com.github.yimeng261.maidspell.client.model.SharedHaloModel;
import com.github.yimeng261.maidspell.item.bauble.transmogNecklace.TransmogHaloStyle;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.playermaid.client.MaidSpellClientCache;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;

/**
 * Renders the Touhou Little Maid: Spell Transmog Necklace halo behind/above a contracted
 * player maid's head using MaidSpell 1.20.1's native {@link SharedHaloModel} and {@link TransmogHaloStyle} textures.
 */
final class PlayerMaidHaloLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

    private static final float HALO_SCALE = 1.45F;

    private final SharedHaloModel haloModel;

    PlayerMaidHaloLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
        this.haloModel = new SharedHaloModel(SharedHaloModel.createBodyLayer().bakeRoot());
    }

    @Override
    public void render(
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            AbstractClientPlayer player,
            float limbSwing,
            float limbSwingAmount,
            float partialTick,
            float ageInTicks,
            float netHeadYaw,
            float headPitch
    ) {
        MaidSpellClientCompat.markLayerRendered(player.getId());
        if (player.isInvisible()) {
            return;
        }
        if (!MaidRelationManager.getRelation(player).hasMaster()) {
            return;
        }
        int styleIndex = MaidSpellClientCache.getHaloStyle(player.getId());
        if (styleIndex < 0) {
            return;
        }

        TransmogHaloStyle style = TransmogHaloStyle.byIndex(styleIndex);

        poseStack.pushPose();
        this.getParentModel().head.translateAndRotate(poseStack);
        // Position behind & slightly above the player's head, matching MaidSpell's vertical halo orientation
        poseStack.translate(0.0D, -0.45D, 0.36D);
        poseStack.mulPose(Axis.ZP.rotationDegrees((player.tickCount + partialTick) * 0.6F));
        poseStack.scale(HALO_SCALE, HALO_SCALE, HALO_SCALE);

        VertexConsumer consumer = buffer.getBuffer(RenderType.eyes(style.texture()));
        this.haloModel.renderToBuffer(
                poseStack,
                consumer,
                LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY,
                1.0F,
                1.0F,
                1.0F,
                1.0F
        );
        poseStack.popPose();
    }
}
