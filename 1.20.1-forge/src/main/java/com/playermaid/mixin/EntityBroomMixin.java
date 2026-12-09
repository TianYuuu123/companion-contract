package com.playermaid.mixin;

import com.github.tartaricacid.touhoulittlemaid.api.entity.IBroomControl;
import com.github.tartaricacid.touhoulittlemaid.entity.item.AbstractEntityFromItem;
import com.github.tartaricacid.touhoulittlemaid.entity.item.EntityBroom;
import com.playermaid.client.BroomClientHelper;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Allows a master (direct or superior) and their contracted player maid to co-ride Marisa's Broom,
 * and allows a solo Water Mirror self-contracted player to fly the broom directly:
 * - Unlocks raycast picking for a second non-riding player when 1 player is seated.
 * - Allows a master-maid pair to share the 2 seats (authoritative on server, permissive on client sync).
 * - Implements direct 3D broom flight controlled by the player maid (or solo self-contract rider).
 */
@Mixin(EntityBroom.class)
public abstract class EntityBroomMixin extends AbstractEntityFromItem {

    @Unique
    private static final float PLAYERMAID_INPUT_EPS = 1.0E-4F;

    protected EntityBroomMixin(EntityType<? extends LivingEntity> entityType, Level level) {
        super(entityType, level);
    }

    @Unique
    private static boolean playermaid$isMasterMaidPair(Player a, Player b) {
        if (a == null || b == null || a.getUUID().equals(b.getUUID())) {
            return false;
        }
        return MaidRelationManager.isSuperiorMaster(a, b)
                || MaidRelationManager.isSuperiorMaster(b, a);
    }

    /**
     * Returns the player maid if and only if this broom currently carries
     * both a master (direct or superior) and their subordinate player maid.
     */
    @Unique
    @Nullable
    private Player playermaid$findCoRidingPlayerMaid() {
        List<Entity> passengers = this.getPassengers();
        if (passengers.size() != 2) {
            return null;
        }
        if (passengers.get(0) instanceof Player p0 && passengers.get(1) instanceof Player p1) {
            if (MaidRelationManager.isSuperiorMaster(p1, p0)) {
                return p0;
            }
            if (MaidRelationManager.isSuperiorMaster(p0, p1)) {
                return p1;
            }
        }
        return null;
    }

    /**
     * Unlocks raycast selection of the broom when 1 player is seated,
     * for any player NOT currently riding this broom (so the seated rider still cannot misclick it).
     */
    @Inject(method = "isPickable", at = @At("HEAD"), cancellable = true)
    private void playermaid$isPickableForSecondRider(CallbackInfoReturnable<Boolean> cir) {
        List<Entity> passengers = this.getPassengers();
        if (this.isAlive() && passengers.size() == 1 && passengers.get(0) instanceof Player) {
            if (!this.level().isClientSide()) {
                cir.setReturnValue(true);
            } else if (BroomClientHelper.isLocalPlayerNotRiding(this)) {
                cir.setReturnValue(true);
            }
        }
    }

    @Inject(method = "canAddPassenger", at = @At("HEAD"), cancellable = true)
    private void playermaid$canAddPassenger(Entity passenger, CallbackInfoReturnable<Boolean> cir) {
        List<Entity> passengers = this.getPassengers();
        if (passengers.size() >= 2) {
            cir.setReturnValue(false);
            return;
        }
        if (passengers.size() == 1 && passengers.get(0) instanceof Player existing && passenger instanceof Player joining) {
            if (existing.getUUID().equals(joining.getUUID())) {
                cir.setReturnValue(false);
                return;
            }
            if (this.level().isClientSide()) {
                // Allow client passenger sync packet even if capability sync hasn't arrived yet; server is authoritative
                cir.setReturnValue(true);
            } else {
                cir.setReturnValue(playermaid$isMasterMaidPair(existing, joining));
            }
        }
    }

    @Inject(method = "interact", at = @At("HEAD"), cancellable = true)
    private void playermaid$interactSecondRider(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        if (player.isDiscrete() || this.isPassenger()) {
            return;
        }
        List<Entity> passengers = this.getPassengers();
        if (passengers.size() == 1 && passengers.get(0) instanceof Player existing && existing != player) {
            if (this.level().isClientSide()) {
                cir.setReturnValue(InteractionResult.SUCCESS);
            } else if (playermaid$isMasterMaidPair(existing, player)) {
                player.startRiding(this, true);
                cir.setReturnValue(InteractionResult.CONSUME);
            }
        }
    }

    /**
     * Returns the solo rider if and only if this broom carries exactly 1 passenger
     * who is currently in a Water Mirror Self-Contract.
     */
    @Unique
    @Nullable
    private Player playermaid$findSoloSelfContractDriver() {
        List<Entity> passengers = this.getPassengers();
        if (passengers.size() == 1 && passengers.get(0) instanceof Player driver
                && MaidRelationManager.isSelfContract(driver)) {
            return driver;
        }
        return null;
    }

    /**
     * Returns the controlling player maid for either a co-riding master-maid pair
     * or a solo self-contracted player.
     */
    @Unique
    @Nullable
    private Player playermaid$findActivePlayerMaidDriver() {
        Player coRiding = this.playermaid$findCoRidingPlayerMaid();
        if (coRiding != null) {
            return coRiding;
        }
        return this.playermaid$findSoloSelfContractDriver();
    }

    @Inject(method = "getControllingPassenger", at = @At("HEAD"), cancellable = true)
    private void playermaid$getControllingPassenger(CallbackInfoReturnable<LivingEntity> cir) {
        Player driver = this.playermaid$findActivePlayerMaidDriver();
        if (driver != null) {
            cir.setReturnValue(driver);
        }
    }

    @Inject(method = "tickRidden", at = @At("TAIL"))
    private void playermaid$tickRidden(Player driver, Vec3 travelVector, CallbackInfo ci) {
        Player activeDriver = this.playermaid$findActivePlayerMaidDriver();
        if (activeDriver != null && activeDriver == driver) {
            this.setNoGravity(true);
            this.fallDistance = 0.0F;
            this.yRotO = this.yBodyRot = this.yHeadRot = this.getYRot();
            this.setRot(driver.getYRot(), driver.getXRot());
        }
    }

    @Inject(method = "travel", at = @At("HEAD"), cancellable = true)
    private void playermaid$travel(Vec3 travelVector, CallbackInfo ci) {
        Player activeDriver = this.playermaid$findActivePlayerMaidDriver();
        if (activeDriver == null) {
            return;
        }

        this.setNoGravity(true);
        this.fallDistance = 0.0F;

        boolean forward = activeDriver.zza > PLAYERMAID_INPUT_EPS;
        boolean backward = activeDriver.zza < -PLAYERMAID_INPUT_EPS;
        boolean left = activeDriver.xxa > PLAYERMAID_INPUT_EPS;
        boolean right = activeDriver.xxa < -PLAYERMAID_INPUT_EPS;
        boolean down = activeDriver.isShiftKeyDown();
        boolean up = IBroomControl.keyJump(activeDriver);

        Vec3 currentVel = this.getDeltaMovement();
        if (forward || backward || left || right || up || down) {
            float strafe = activeDriver.xxa * 0.25F;
            float vertical = 0.0F;
            if (up) {
                vertical = 0.25F;
            } else if (down) {
                vertical = -0.2F;
            } else if (forward) {
                vertical = -Mth.sin(activeDriver.getXRot() * Mth.DEG_TO_RAD) * 0.2F;
            }
            float fwd = forward ? 0.35F : (backward ? -0.2F : 0.0F);

            Vec3 targetVel = new Vec3(strafe, vertical, fwd)
                    .scale(2.0D)
                    .yRot(-this.getYRot() * Mth.DEG_TO_RAD);
            this.setDeltaMovement(currentVel.lerp(targetVel, 0.25D));
        } else {
            this.setDeltaMovement(currentVel.scale(0.75D));
        }

        this.move(MoverType.SELF, this.getDeltaMovement());
        ci.cancel();
    }
}
