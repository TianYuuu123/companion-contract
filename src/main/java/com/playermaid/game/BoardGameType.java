package com.playermaid.game;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public enum BoardGameType {
    GOMOKU("gomoku"),
    CCHESS("cchess"),
    WCHESS("wchess");

    public static final StreamCodec<ByteBuf, BoardGameType> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(BoardGameType::byOrdinal, Enum::ordinal);

    private final String id;

    BoardGameType(String id) {
        this.id = id;
    }

    public String getTranslationKey() {
        return "gui.companion_contract.board_game.type." + this.id;
    }

    public static BoardGameType byOrdinal(int ordinal) {
        BoardGameType[] values = values();
        if (ordinal < 0 || ordinal >= values.length) {
            return GOMOKU;
        }
        return values[ordinal];
    }
}
