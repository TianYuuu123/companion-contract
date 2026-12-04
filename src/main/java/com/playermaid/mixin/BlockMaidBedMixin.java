package com.playermaid.mixin;

import com.github.tartaricacid.touhoulittlemaid.block.BlockMaidBed;
import com.playermaid.relation.MaidRelationManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/**
 * Allows contracted player maids to sleep and respawn on Touhou Little Maid's BlockMaidBed.
 */
@Mixin(value = BlockMaidBed.class, remap = false)
public abstract class BlockMaidBedMixin extends HorizontalDirectionalBlock {

    protected BlockMaidBedMixin(Properties properties) {
        super(properties);
    }

    @Inject(method = "isBed", at = @At("HEAD"), cancellable = true)
    private void playermaid$isBedForPlayerMaid(
            BlockState state,
            BlockGetter level,
            BlockPos pos,
            @Nullable LivingEntity sleeper,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (sleeper instanceof Player player && MaidRelationManager.getRelation(player).hasMaster()) {
            cir.setReturnValue(true);
        }
    }

    @Override
    public Direction getBedDirection(BlockState state, LevelReader level, BlockPos pos) {
        return state.getValue(BlockMaidBed.FACING);
    }

    @Override
    public void setBedOccupied(BlockState state, Level level, BlockPos pos, LivingEntity sleeper, boolean occupied) {
        level.setBlock(pos, state.setValue(BlockMaidBed.OCCUPIED, occupied), 3);
    }

    @Override
    public Optional<ServerPlayer.RespawnPosAngle> getRespawnPosition(
            BlockState state,
            EntityType<?> type,
            LevelReader levelReader,
            BlockPos pos,
            float orientation
    ) {
        if (levelReader instanceof Level level && BedBlock.canSetSpawn(level)) {
            Direction facing = state.getValue(BlockMaidBed.FACING);
            return BedBlock.findStandUpPosition(type, levelReader, pos, facing, orientation)
                    .map(vec -> ServerPlayer.RespawnPosAngle.of(vec, pos));
        }
        return Optional.empty();
    }
}
