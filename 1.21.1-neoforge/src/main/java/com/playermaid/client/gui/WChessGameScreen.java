package com.playermaid.client.gui;

import com.github.tartaricacid.touhoulittlemaid.api.game.chess.Position;
import com.playermaid.network.SyncBoardGamePayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Two-player Western Chess screen reusing Touhou Little Maid's native chess.png board & piece sprites
 * and chess.Position rule engine.
 */
public class WChessGameScreen extends AbstractBoardGameScreen {

    private static final ResourceLocation CHESS_TEX =
            ResourceLocation.fromNamespaceAndPath("touhou_little_maid", "textures/gui/chess.png");

    // Half-scale of TLM's 408x408 board (12px border + 8*48px squares) -> 204x204 (6px border + 8*24px)
    private static final int BOARD_SIZE = 204;
    private static final int BORDER = 6;
    private static final int CELL = 24;

    private final Position position = new Position();
    private int selectedSquare = -1;

    public WChessGameScreen(SyncBoardGamePayload state) {
        super(state);
        loadFen(state.boardState());
    }

    @Override
    protected void onStateUpdated(SyncBoardGamePayload payload) {
        loadFen(payload.boardState());
        this.selectedSquare = -1;
    }

    private void loadFen(String fen) {
        if (fen != null && !fen.isEmpty()) {
            this.position.fromFen(fen);
        } else {
            this.position.fromFen(Position.STARTUP_FEN[0]);
        }
    }

    @Override
    protected Component getFirstSideLabel() {
        return Component.translatable("gui.companion_contract.board_game.side.white");
    }

    @Override
    protected Component getSecondSideLabel() {
        return Component.translatable("gui.companion_contract.board_game.side.black");
    }

    private int getBoardX(int left) {
        return left + 6 + (BOARD_AREA_WIDTH - 2 - BOARD_SIZE) / 2;
    }

    private int getBoardY(int top) {
        return top + 25 + (PANEL_HEIGHT - 31 - BOARD_SIZE) / 2;
    }

    @Override
    protected void renderBoard(GuiGraphics guiGraphics, int left, int top, int mouseX, int mouseY) {
        int bx = getBoardX(left);
        int by = getBoardY(top);

        // Native Touhou Little Maid 408x408 board scaled cleanly to 204x204
        guiGraphics.blit(CHESS_TEX, bx, by, BOARD_SIZE, BOARD_SIZE, 0, 0, 408, 408, 512, 512);

        int gx0 = bx + BORDER;
        int gy0 = by + BORDER;

        if (this.state.lastFrom() >= 0) {
            highlightSquare(guiGraphics, gx0, gy0, this.state.lastFrom(), 0x55E8B938);
        }
        if (this.state.lastTo() >= 0) {
            highlightSquare(guiGraphics, gx0, gy0, this.state.lastTo(), 0x88E8B938);
        }
        if (this.selectedSquare >= 0) {
            highlightSquare(guiGraphics, gx0, gy0, this.selectedSquare, 0x99E86A92);
        }

        // Render pieces from chess.png (48x48 sprites at v=408 white, v=456 black)
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                int sq = Position.COORD_XY(Position.FILE_LEFT + c, Position.RANK_TOP + r);
                int piece = this.position.squares[sq] & 0xFF;
                if (piece == 0) {
                    continue;
                }
                boolean isWhite = (piece & Position.SIDE_TAG(0)) != 0;
                int type = Position.PIECE_TYPE(piece);
                if (type < 0 || type > 5) {
                    continue;
                }
                int u = type * 48;
                int v = isWhite ? 408 : 456;
                guiGraphics.blit(CHESS_TEX, gx0 + c * CELL, gy0 + r * CELL, CELL, CELL, u, v, 48, 48, 512, 512);
            }
        }
    }

    private static void highlightSquare(GuiGraphics guiGraphics, int gx0, int gy0, int sq, int color) {
        int c = Position.FILE_X(sq) - Position.FILE_LEFT;
        int r = Position.RANK_Y(sq) - Position.RANK_TOP;
        if (c >= 0 && c < 8 && r >= 0 && r < 8) {
            guiGraphics.fill(gx0 + c * CELL, gy0 + r * CELL, gx0 + (c + 1) * CELL, gy0 + (r + 1) * CELL, color);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && isLocalPlayersTurn()) {
            int left = (this.width - PANEL_WIDTH) / 2;
            int top = (this.height - PANEL_HEIGHT) / 2;
            int gx0 = getBoardX(left) + BORDER;
            int gy0 = getBoardY(top) + BORDER;

            int c = (int) Math.floor((mouseX - gx0) / CELL);
            int r = (int) Math.floor((mouseY - gy0) / CELL);
            if (c >= 0 && c < 8 && r >= 0 && r < 8) {
                int sq = Position.COORD_XY(Position.FILE_LEFT + c, Position.RANK_TOP + r);
                int piece = this.position.squares[sq] & 0xFF;
                int ownSideTag = Position.SIDE_TAG(this.state.firstPlayerTurn() ? 0 : 1);

                if ((piece & ownSideTag) != 0) {
                    this.selectedSquare = sq;
                    return true;
                }
                if (this.selectedSquare >= 0) {
                    int mv = Position.MOVE(this.selectedSquare, sq);
                    if (this.position.legalMove(mv)) {
                        sendMove(this.selectedSquare, sq);
                        this.selectedSquare = -1;
                        return true;
                    }
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
