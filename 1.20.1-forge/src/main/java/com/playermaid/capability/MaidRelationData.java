package com.playermaid.capability;

import com.playermaid.task.PlayerMaidTask;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.Optional;
import java.util.UUID;

/**
 * Persistent player capability payload storing a player's maid contract relationship,
 * activity range config, and assigned task.
 */
public record MaidRelationData(
        Optional<UUID> masterUuid,
        String masterName,
        MaidRangeMode rangeMode,
        int rangeRadius,
        BlockPos anchorPos,
        ResourceLocation anchorDimension,
        PlayerMaidTask task
) {

    public static final int DEFAULT_RANGE_RADIUS = 32;
    public static final int MIN_RANGE_RADIUS = 4;
    public static final int MAX_RANGE_RADIUS = 256;
    public static final BlockPos DEFAULT_ANCHOR_POS = BlockPos.ZERO;
    public static final ResourceLocation DEFAULT_ANCHOR_DIMENSION = Level.OVERWORLD.location();

    public static final MaidRelationData EMPTY = new MaidRelationData(
            Optional.empty(),
            "",
            MaidRangeMode.NONE,
            DEFAULT_RANGE_RADIUS,
            DEFAULT_ANCHOR_POS,
            DEFAULT_ANCHOR_DIMENSION,
            PlayerMaidTask.IDLE
    );

    public MaidRelationData {
        masterUuid = masterUuid == null ? Optional.empty() : masterUuid;
        masterName = masterName == null ? "" : masterName;
        rangeMode = rangeMode == null ? MaidRangeMode.NONE : rangeMode;
        rangeRadius = clampRadius(rangeRadius);
        anchorPos = anchorPos == null ? DEFAULT_ANCHOR_POS : anchorPos.immutable();
        anchorDimension = anchorDimension == null ? DEFAULT_ANCHOR_DIMENSION : anchorDimension;
        task = task == null ? PlayerMaidTask.IDLE : task;
    }

    public static int clampRadius(int radius) {
        return Mth.clamp(radius, MIN_RANGE_RADIUS, MAX_RANGE_RADIUS);
    }

    /**
     * Creates a new relation with default (unrestricted) activity range and IDLE task.
     */
    public static MaidRelationData of(UUID masterUuid, String masterName) {
        return new MaidRelationData(
                Optional.of(masterUuid),
                masterName,
                MaidRangeMode.NONE,
                DEFAULT_RANGE_RADIUS,
                DEFAULT_ANCHOR_POS,
                DEFAULT_ANCHOR_DIMENSION,
                PlayerMaidTask.IDLE
        );
    }

    public MaidRelationData withRange(MaidRangeMode mode, int radius, BlockPos pos, ResourceLocation dimension) {
        return new MaidRelationData(
                this.masterUuid,
                this.masterName,
                mode,
                clampRadius(radius),
                pos,
                dimension,
                this.task
        );
    }

    public MaidRelationData withTask(PlayerMaidTask newTask) {
        return new MaidRelationData(
                this.masterUuid,
                this.masterName,
                this.rangeMode,
                this.rangeRadius,
                this.anchorPos,
                this.anchorDimension,
                newTask
        );
    }

    public boolean hasMaster() {
        return masterUuid.isPresent();
    }

    public boolean isMaster(UUID uuid) {
        return masterUuid.isPresent() && masterUuid.get().equals(uuid);
    }

    public boolean isMaster(Player player) {
        return player != null && isMaster(player.getUUID());
    }

    public boolean isSelfContract(UUID playerUuid) {
        return playerUuid != null && masterUuid.isPresent() && masterUuid.get().equals(playerUuid);
    }

    public boolean isSelfContract(Player player) {
        return player != null && isSelfContract(player.getUUID());
    }

    public CompoundTag toNbt() {
        CompoundTag tag = new CompoundTag();
        this.masterUuid.ifPresent(uuid -> tag.putUUID("MasterUuid", uuid));
        tag.putString("MasterName", this.masterName);
        tag.putString("RangeMode", this.rangeMode.getSerializedName());
        tag.putInt("RangeRadius", this.rangeRadius);
        tag.putInt("AnchorX", this.anchorPos.getX());
        tag.putInt("AnchorY", this.anchorPos.getY());
        tag.putInt("AnchorZ", this.anchorPos.getZ());
        tag.putString("AnchorDim", this.anchorDimension.toString());
        tag.putString("Task", this.task.getSerializedName());
        return tag;
    }

    public static MaidRelationData fromNbt(CompoundTag tag) {
        if (tag == null || tag.isEmpty()) {
            return EMPTY;
        }
        Optional<UUID> masterUuid = tag.hasUUID("MasterUuid")
                ? Optional.of(tag.getUUID("MasterUuid"))
                : Optional.empty();
        String masterName = tag.getString("MasterName");
        MaidRangeMode rangeMode = MaidRangeMode.byName(tag.getString("RangeMode"));
        int rangeRadius = tag.contains("RangeRadius", Tag.TAG_INT)
                ? tag.getInt("RangeRadius")
                : DEFAULT_RANGE_RADIUS;
        BlockPos anchorPos = new BlockPos(
                tag.getInt("AnchorX"),
                tag.getInt("AnchorY"),
                tag.getInt("AnchorZ")
        );
        ResourceLocation anchorDim = ResourceLocation.tryParse(tag.getString("AnchorDim"));
        if (anchorDim == null) {
            anchorDim = DEFAULT_ANCHOR_DIMENSION;
        }
        PlayerMaidTask task = PlayerMaidTask.byName(tag.getString("Task"));
        return new MaidRelationData(masterUuid, masterName, rangeMode, rangeRadius, anchorPos, anchorDim, task);
    }

    public void writeToBuf(FriendlyByteBuf buf) {
        buf.writeBoolean(this.masterUuid.isPresent());
        this.masterUuid.ifPresent(buf::writeUUID);
        buf.writeUtf(this.masterName);
        this.rangeMode.writeToBuf(buf);
        buf.writeVarInt(this.rangeRadius);
        buf.writeBlockPos(this.anchorPos);
        buf.writeResourceLocation(this.anchorDimension);
        this.task.writeToBuf(buf);
    }

    public static MaidRelationData readFromBuf(FriendlyByteBuf buf) {
        Optional<UUID> masterUuid = buf.readBoolean() ? Optional.of(buf.readUUID()) : Optional.empty();
        String masterName = buf.readUtf();
        MaidRangeMode rangeMode = MaidRangeMode.readFromBuf(buf);
        int rangeRadius = buf.readVarInt();
        BlockPos anchorPos = buf.readBlockPos();
        ResourceLocation anchorDim = buf.readResourceLocation();
        PlayerMaidTask task = PlayerMaidTask.readFromBuf(buf);
        return new MaidRelationData(masterUuid, masterName, rangeMode, rangeRadius, anchorPos, anchorDim, task);
    }
}
