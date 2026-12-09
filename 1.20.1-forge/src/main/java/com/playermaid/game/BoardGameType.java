package com.playermaid.game;

import net.minecraft.network.FriendlyByteBuf;

public enum BoardGameType {
    GOMOKU("gomoku"),
    CCHESS("cchess"),
    WCHESS("wchess");

    private final String id;

    BoardGameType(String id) {
        this.id = id;
    }

    public String getTranslationKey() {
        return "gui.companion_contract.board_game.type." + this.id;
    }

    public void writeToBuf(FriendlyByteBuf buf) {
        buf.writeVarInt(this.ordinal());
    }

    public static BoardGameType readFromBuf(FriendlyByteBuf buf) {
        return byOrdinal(buf.readVarInt());
    }

    public static BoardGameType byOrdinal(int ordinal) {
        BoardGameType[] values = values();
        if (ordinal < 0 || ordinal >= values.length) {
            return GOMOKU;
        }
        return values[ordinal];
    }
}
