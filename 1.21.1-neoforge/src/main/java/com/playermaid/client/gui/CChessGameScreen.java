package com.playermaid.client.gui;

import com.github.tartaricacid.touhoulittlemaid.api.game.xqwlight.Position;
import com.playermaid.network.SyncBoardGamePayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * Two-player Chinese Chess (Xiangqi) screen backed by Touhou Little Maid's xqwlight Position engine.
 */
public class CChessGameScreen extends AbstractBoardGameScreen {

    private static final int COLS = 9;
    private static final int ROWS = 10;
    private static final int CELL = 18;
    private static final int PAD = 12;
    private static final int BOARD_W = (COLS - 1) * CELL + PAD * 2; // 168
    private static final int BOARD_H = (ROWS - 1) * CELL + PAD * 2; // 186

    private static final String[] RED_NAMES = {"帅", "仕", "相", "马", "车", "炮", "兵"};
    private static final String[] BLACK_NAMES = {"将", "士", "象", "马", "车", "炮", "卒"};

    private final Position position = new Position();
    private int selectedSquare = -1;

    public CChessGameScreen(SyncBoardGamePayload state) {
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
        return Component.translatable("gui.companion_contract.board_game.side.red");
    }

    @Override
    protected Component getSecondSideLabel() {
        return Component.translatable("gui.companion_contract.board_game.side.black");
    }

    private int getBoardX(int left) {
        return left + 6 + (BOARD_AREA_WIDTH - 2 - BOARD_W) / 2;
    }

    private int getBoardY(int top) {
        return top + 25 + (PANEL_HEIGHT - 31 - BOARD_H) / 2;
    }

    @Override
    protected void renderBoard(GuiGraphics guiGraphics, int left, int top, int mouseX, int mouseY) {
        int bx = getBoardX(left);
        int by = getBoardY(top);

        // Wooden Xiangqi board background
        guiGraphics.fill(bx, by, bx + BOARD_W, by + BOARD_H, 0xFF6B4828);
        guiGraphics.fill(bx + 2, by + 2, bx + BOARD_W - 2, by + BOARD_H - 2, 0xFFD9AE73);

        int gx0 = bx + PAD;
        int gy0 = by + PAD;
        int lineColor = 0xFF4B2F18;

        // Horizontal grid lines (10 rows)
        for (int r = 0; r < ROWS; r++) {
            int y = gy0 + r * CELL;
            guiGraphics.fill(gx0, y, gx0 + (COLS - 1) * CELL + 1, y + 1, lineColor);
        }
        // Vertical grid lines (outer edges full height; inner columns split across the river)
        for (int c = 0; c < COLS; c++) {
            int x = gx0 + c * CELL;
            if (c == 0 || c == COLS - 1) {
                guiGraphics.fill(x, gy0, x + 1, gy0 + (ROWS - 1) * CELL + 1, lineColor);
            } else {
                guiGraphics.fill(x, gy0, x + 1, gy0 + 4 * CELL + 1, lineColor);
                guiGraphics.fill(x, gy0 + 5 * CELL, x + 1, gy0 + 9 * CELL + 1, lineColor);
            }
        }

        // Palace borders (subtle diagonal markers)
        drawPalaceCross(guiGraphics, gx0 + 3 * CELL, gy0, 2 * CELL, lineColor);
        drawPalaceCross(guiGraphics, gx0 + 3 * CELL, gy0 + 7 * CELL, 2 * CELL, lineColor);

        // River text ("楚河  汉界")
        Component river = Component.translatable("gui.companion_contract.board_game.cchess.river");
        guiGraphics.drawString(
                this.font,
                river,
                gx0 + ((COLS - 1) * CELL - this.font.width(river)) / 2,
                gy0 + 4 * CELL + 5,
                0xFF6B4226,
                false
        );

        // Highlight last move and selected piece
        if (this.state.lastFrom() >= 0) {
            highlightSquare(guiGraphics, gx0, gy0, this.state.lastFrom(), 0x55E8B938);
        }
        if (this.state.lastTo() >= 0) {
            highlightSquare(guiGraphics, gx0, gy0, this.state.lastTo(), 0x88E8B938);
        }
        if (this.selectedSquare >= 0) {
            highlightSquare(guiGraphics, gx0, gy0, this.selectedSquare, 0x99E86A92);
        }

        // Draw pieces
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                int sq = Position.COORD_XY(Position.FILE_LEFT + c, Position.RANK_TOP + r);
                int piece = this.position.squares[sq] & 0xFF;
                if (piece == 0) {
                    continue;
                }
                boolean isRed = (piece & Position.SIDE_TAG(0)) != 0;
                int type = piece - (isRed ? Position.SIDE_TAG(0) : Position.SIDE_TAG(1));
                if (type < 0 || type >= 7) {
                    continue;
                }
                int cx = gx0 + c * CELL;
                int cy = gy0 + r * CELL;

                // Disc
                int rim = isRed ? 0xFFA62626 : 0xFF222222;
                guiGraphics.fill(cx - 7, cy - 7, cx + 8, cy + 8, rim);
                guiGraphics.fill(cx - 6, cy - 6, cx + 7, cy + 7, 0xFFF5E5C0);

                String label = isRed ? RED_NAMES[type] : BLACK_NAMES[type];
                int textColor = isRed ? 0xFFB71C1C : 0xFF1A1A1A;
                guiGraphics.drawString(this.font, label, cx - this.font.width(label) / 2 + 1, cy - 3, textColor, false);
            }
        }
    }

    private static void drawPalaceCross(GuiGraphics guiGraphics, int x, int y, int size, int color) {
        for (int i = 0; i <= size; i++) {
            guiGraphics.fill(x + i, y + i, x + i + 1, y + i + 1, color);
            guiGraphics.fill(x + size - i, y + i, x + size - i + 1, y + i + 1, color);
        }
    }

    private static void highlightSquare(GuiGraphics guiGraphics, int gx0, int gy0, int sq, int color) {
        int c = Position.FILE_X(sq) - Position.FILE_LEFT;
        int r = Position.RANK_Y(sq) - Position.RANK_TOP;
        if (c >= 0 && c < COLS && r >= 0 && r < ROWS) {
            int cx = gx0 + c * CELL;
            int cy = gy0 + r * CELL;
            guiGraphics.fill(cx - 8, cy - 8, cx + 9, cy + 9, color);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && isLocalPlayersTurn()) {
            int left = (this.width - PANEL_WIDTH) / 2;
            int top = (this.height - PANEL_HEIGHT) / 2;
            int gx0 = getBoardX(left) + PAD;
            int gy0 = getBoardY(top) + PAD;

            int c = Math.round(((float) mouseX - gx0) / CELL);
            int r = Math.round(((float) mouseY - gy0) / CELL);
            if (c >= 0 && c < COLS && r >= 0 && r < ROWS) {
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
