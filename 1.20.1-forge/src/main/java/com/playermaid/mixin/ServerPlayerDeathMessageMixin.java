package com.playermaid.mixin;

import com.playermaid.capability.MaidRelationData;
import com.playermaid.event.PlayerMaidDeathMessages;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.CombatTracker;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Replaces vanilla death broadcast messages cleanly for contracted player maids (and self-contracted
 * players) by redirecting {@link CombatTracker#getDeathMessage()} inside {@link ServerPlayer#die(DamageSource)}.
 * Respects {@code showDeathMessages}, team visibility rules, and never conflicts with death-canceling baubles.
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerDeathMessageMixin {

    @Redirect(
            method = "die",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/damagesource/CombatTracker;getDeathMessage()Lnet/minecraft/network/chat/Component;"
            )
    )
    private Component companionContract$redirectDeathMessage(CombatTracker tracker, DamageSource source) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        MaidRelationData relation = MaidRelationManager.getRelation(self);
        if (relation.hasMaster()) {
            return PlayerMaidDeathMessages.buildDeathMessage(self, source, relation);
        }
        return tracker.getDeathMessage();
    }
}
