package com.playermaid.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.playermaid.client.render.PlayerMaidEmojiRenderer;
import com.playermaid.client.render.PlayerMaidTextBubbleRenderer;
import com.playermaid.compat.maidspell.MaidSpellClientCompat;
import com.playermaid.compat.maidspell.MaidSpellCompat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks {@link EntityRenderDispatcher#render} after {@code EntityRenderer#render} (right before
 * {@link Entity#displayFireAnimation()}) so overhead emoji bubbles and fallback MaidSpell halos
 * still render when custom player model mods (such as Yes Steve Model) wrap and skip vanilla
 * {@code PlayerRenderer#render}.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {

    @Shadow
    private boolean shouldRenderShadow;

    @Inject(method = "render", at = @At("HEAD"))
    private <E extends Entity> void companionContract$beginPlayerRenderPass(
            E entity,
            double x,
            double y,
            double z,
            float rotationYaw,
            float partialTicks,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            CallbackInfo ci
    ) {
        if (entity instanceof Player player && MaidSpellCompat.isLoaded()) {
            MaidSpellClientCompat.beginPlayerRenderPass(player.getId());
        }
    }

    @Inject(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;displayFireAnimation()Z"
            )
    )
    private <E extends Entity> void companionContract$renderPlayerOverlays(
            E entity,
            double x,
            double y,
            double z,
            float rotationYaw,
            float partialTicks,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            CallbackInfo ci
    ) {
        if (entity instanceof Player player) {
            if (this.shouldRenderShadow) {
                PlayerMaidEmojiRenderer.renderForPlayer(player, partialTicks, poseStack, buffer);
                PlayerMaidTextBubbleRenderer.renderForPlayer(player, partialTicks, poseStack, buffer);
            }
            if (MaidSpellCompat.isLoaded()) {
                MaidSpellClientCompat.renderFallbackHalo(player, partialTicks, poseStack, buffer);
            }
        }
    }
}
