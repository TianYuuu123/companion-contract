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

import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.UUID;

/**
 * Exposes contracted player maids and Water Mirror self-contracted players as {@link OwnableEntity}
 * so summon/pet-buffing relics and curios (such as Relics' Hunting Belt or Enigmatic Legacy Plus's
 * Hunter Guidebook) recognize them automatically.
 *
 * Includes a hurt re-entrancy depth guard and two-stage self-loop circuit breakers so damage-redirection
 * curios and third-party recursive/iterative {@code OwnableEntity#getOwner()} tracers cannot trigger
 * {@link StackOverflowError} or infinite loops when {@code owner == self} under Water Mirror Self-Contract.
 */
@Mixin(Player.class)
public abstract class PlayerOwnableMixin extends LivingEntity implements OwnableEntity {

    @Unique
    private static final StackWalker COMPANION_CONTRACT$STACK_WALKER = StackWalker.getInstance();

    @Unique
    private static final int COMPANION_CONTRACT$SELF_OWNER_TICK_BURST_LIMIT = 256;

    @Unique
    private int companionContract$hurtDepth = 0;

    @Unique
    private int companionContract$selfOwnerLastTick = Integer.MIN_VALUE;

    @Unique
    private int companionContract$selfOwnerTickBurst = 0;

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
            int curTick = self.tickCount;
            if (curTick != this.companionContract$selfOwnerLastTick) {
                this.companionContract$selfOwnerLastTick = curTick;
                this.companionContract$selfOwnerTickBurst = 0;
            }
            int burst = ++this.companionContract$selfOwnerTickBurst;
            if (burst > COMPANION_CONTRACT$SELF_OWNER_TICK_BURST_LIMIT) {
                // Breaks iterative `while (e.getOwner() != null) e = e.getOwner()` loops within <0.05ms
                return null;
            }
            if (burst >= 2 && companionContract$isRecursiveOwnerTrace()) {
                // Breaks recursive owner-tracing methods (e.g. SomeOwner / getTrueFaction) cleanly at depth 2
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

    @Unique
    private static boolean companionContract$isRecursiveOwnerTrace() {
        return COMPANION_CONTRACT$STACK_WALKER.walk(frames -> {
            Set<String> seen = new HashSet<>(16);
            Iterator<StackWalker.StackFrame> it = frames.skip(1).limit(24).iterator();
            while (it.hasNext()) {
                StackWalker.StackFrame frame = it.next();
                String className = frame.getClassName();
                if (className.startsWith("net.neoforged.bus.")
                        || className.startsWith("net.minecraftforge.eventbus.")
                        || className.startsWith("net.minecraft.server.MinecraftServer")
                        || className.startsWith("net.minecraft.server.level.ServerLevel")
                        || className.startsWith("net.minecraft.client.Minecraft")) {
                    return false;
                }
                if (className.startsWith("java.")
                        || className.startsWith("jdk.")
                        || className.startsWith("sun.")
                        || className.startsWith("org.spongepowered.")
                        || className.startsWith("cpw.mods.")) {
                    continue;
                }
                if (!seen.add(className + "#" + frame.getMethodName())) {
                    return true;
                }
            }
            return false;
        });
    }
}
