package com.playermaid.attachment;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

/**
 * Activity range constraint mode for a player maid.
 */
public enum MaidRangeMode implements StringRepresentable {
    NONE("none"),
    FOLLOW_MASTER("follow_master"),
    FIXED_POS("fixed_pos");

    public static final Codec<MaidRangeMode> CODEC = StringRepresentable.fromEnum(MaidRangeMode::values);

    public static final StreamCodec<ByteBuf, MaidRangeMode> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(MaidRangeMode::byOrdinal, Enum::ordinal);

    private final String serializedName;

    MaidRangeMode(String serializedName) {
        this.serializedName = serializedName;
    }

    @Override
    public String getSerializedName() {
        return this.serializedName;
    }

    public String getTranslationKey() {
        return "gui.companion_contract.range_mode." + this.serializedName;
    }

    public String getShortTranslationKey() {
        return "gui.companion_contract.range_mode.short." + this.serializedName;
    }

    public static MaidRangeMode byOrdinal(int ordinal) {
        MaidRangeMode[] values = values();
        if (ordinal < 0 || ordinal >= values.length) {
            return NONE;
        }
        return values[ordinal];
    }

    public static MaidRangeMode byName(String name) {
        if (name == null) {
            return NONE;
        }
        for (MaidRangeMode mode : values()) {
            if (mode.serializedName.equals(name)) {
                return mode;
            }
        }
        return NONE;
    }
}
