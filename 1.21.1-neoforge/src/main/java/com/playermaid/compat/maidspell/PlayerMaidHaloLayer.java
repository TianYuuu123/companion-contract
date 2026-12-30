package com.playermaid.compat.maidspell;

import com.github.yimeng261.maidspell.client.model.AscensionHaloModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.playermaid.client.MaidSpellClientCache;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;

/**
 * Renders either the Dream Cat Crystal 3-layer rotating halo (higher priority) or the
 * Transmog Necklace halo behind/above a contracted player maid's head using MaidSpell's native
 * {@link AscensionHaloModel}.
 */
final class PlayerMaidHaloLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

    private final AscensionHaloModel haloModel;

    PlayerMaidHaloLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
        this.haloModel = new AscensionHaloModel(AscensionHaloModel.createBodyLayer().bakeRoot());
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

        poseStack.pushPose();
        this.getParentModel().head.translateAndRotate(poseStack);
        // Position behind & slightly above the player's head, matching MaidSpell's vertical halo orientation
        poseStack.translate(0.0D, MaidSpellClientCompat.HALO_OFFSET_Y, MaidSpellClientCompat.HALO_OFFSET_Z);
        MaidSpellClientCompat.renderHaloLayers(this.haloModel, poseStack, buffer, player, partialTick, styleIndex);
        poseStack.popPose();
    }
}
