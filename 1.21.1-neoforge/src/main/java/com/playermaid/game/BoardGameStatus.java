package com.playermaid.game;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public enum BoardGameStatus {
    PLAYING,
    FIRST_WIN,
    SECOND_WIN,
    DRAW;

    public static final StreamCodec<ByteBuf, BoardGameStatus> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(BoardGameStatus::byOrdinal, Enum::ordinal);

    public static BoardGameStatus byOrdinal(int ordinal) {
        BoardGameStatus[] values = values();
        if (ordinal < 0 || ordinal >= values.length) {
            return PLAYING;
        }
        return values[ordinal];
    }
}
