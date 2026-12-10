package com.playermaid.mixin;

import com.playermaid.attachment.MaidRelationData;
import com.playermaid.config.CompanionCommonConfig;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/**
 * Exposes contracted player maids and Water Mirror self-contracted players as {@link OwnableEntity}
 * so summon/pet-buffing relics and curios (such as Relics' Hunting Belt or Enigmatic Legacy Plus's
 * Hunter Guidebook) recognize them automatically.
 *
 * Includes a hurt re-entrancy depth guard so damage-redirection curios targeting {@code getOwner()}
 * cannot trigger infinite recursion when {@code owner == self} under Water Mirror Self-Contract.
 */
@Mixin(Player.class)
public abstract class PlayerOwnableMixin extends LivingEntity implements OwnableEntity {

    @Unique
    private int companionContract$hurtDepth = 0;

    protected PlayerOwnableMixin(EntityType<? extends LivingEntity> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "hurt", at = @At("HEAD"))
    private void companionContract$onHurtEnter(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        this.companionContract$hurtDepth++;
    }

    @Inject(method = "hurt", at = @At("RETURN"))
    private void companionContract$onHurtExit(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        this.companionContract$hurtDepth = Math.max(0, this.companionContract$hurtDepth - 1);
    }

    @Override
    @Nullable
    public UUID getOwnerUUID() {
        Player self = (Player) (Object) this;
        MaidRelationData relation = MaidRelationManager.getRelation(self);
        if (!relation.hasMaster()) {
            return null;
        }
        if (relation.isSelfContract(self)) {
            if (!CompanionCommonConfig.isTreatSelfContractAsOwnable() || this.companionContract$hurtDepth >= 2) {
                return null;
            }
            return self.getUUID();
        }
        if (!CompanionCommonConfig.isTreatPlayerMaidAsOwnable()) {
            return null;
        }
        return relation.masterUuid().orElse(null);
    }

    @Override
    @Nullable
    public LivingEntity getOwner() {
        UUID ownerUuid = this.getOwnerUUID();
        if (ownerUuid == null) {
            return null;
        }
        Player self = (Player) (Object) this;
        if (ownerUuid.equals(self.getUUID())) {
            return self;
        }
        return self.level().getPlayerByUUID(ownerUuid);
    }
}
