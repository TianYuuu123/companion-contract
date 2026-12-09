package com.playermaid.game;

import net.minecraft.network.FriendlyByteBuf;

public enum BoardGameStatus {
    PLAYING,
    FIRST_WIN,
    SECOND_WIN,
    DRAW;

    public void writeToBuf(FriendlyByteBuf buf) {
        buf.writeVarInt(this.ordinal());
    }

    public static BoardGameStatus readFromBuf(FriendlyByteBuf buf) {
        return byOrdinal(buf.readVarInt());
    }

    public static BoardGameStatus byOrdinal(int ordinal) {
        BoardGameStatus[] values = values();
        if (ordinal < 0 || ordinal >= values.length) {
            return PLAYING;
        }
        return values[ordinal];
    }
}
