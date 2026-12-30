package com.playermaid.compat.maidspell;

import com.github.yimeng261.maidspell.client.model.SharedHaloModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.playermaid.client.MaidSpellClientCache;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;

/**
 * Renders the Touhou Little Maid: Spell Dream Cat Crystal (3-layer dynamic rotating) or
 * Transmog Necklace halo behind/above a contracted player maid's head using MaidSpell 1.20.1's
 * native {@link SharedHaloModel}.
 */
final class PlayerMaidHaloLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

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

        poseStack.pushPose();
        this.getParentModel().head.translateAndRotate(poseStack);
        MaidSpellClientCompat.renderHaloGeometry(poseStack, buffer, this.haloModel, player, partialTick, styleIndex);
        poseStack.popPose();
    }
}
