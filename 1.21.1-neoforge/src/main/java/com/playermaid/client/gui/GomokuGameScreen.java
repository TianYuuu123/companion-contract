package com.playermaid.client.gui;

import com.playermaid.network.SyncBoardGamePayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Two-player Gomoku screen reusing Touhou Little Maid's native gomoku.png board & stones.
 */
public class GomokuGameScreen extends AbstractBoardGameScreen {

    private static final ResourceLocation GOMOKU_TEX =
            ResourceLocation.fromNamespaceAndPath("touhou_little_maid", "textures/gui/gomoku.png");

    private static final int BOARD_SIZE = 151;
    private static final int GRID_OFFSET = 5;
    private static final int CELL_STEP = 10;

    private final byte[][] board = new byte[15][15];

    public GomokuGameScreen(SyncBoardGamePayload state) {
        super(state);
        parseBoard(state.boardState());
    }

    @Override
    protected void onStateUpdated(SyncBoardGamePayload payload) {
        parseBoard(payload.boardState());
    }

    private void parseBoard(String serialized) {
        for (int y = 0; y < 15; y++) {
            for (int x = 0; x < 15; x++) {
                int idx = y * 15 + x;
                byte val = 0;
                if (serialized != null && idx < serialized.length()) {
                    char ch = serialized.charAt(idx);
                    if (ch == '1') {
                        val = 1;
                    } else if (ch == '2') {
                        val = 2;
                    }
                }
                this.board[x][y] = val;
            }
        }
    }

    @Override
    protected Component getFirstSideLabel() {
        return Component.translatable("gui.companion_contract.board_game.side.black");
    }

    @Override
    protected Component getSecondSideLabel() {
        return Component.translatable("gui.companion_contract.board_game.side.white");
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

        // Native 151x151 Gomoku board from Touhou Little Maid
        guiGraphics.blit(GOMOKU_TEX, bx, by, 0, 0, BOARD_SIZE, BOARD_SIZE, 256, 256);

        // Stones
        for (int y = 0; y < 15; y++) {
            for (int x = 0; x < 15; x++) {
                byte stone = this.board[x][y];
                if (stone == 0) {
                    continue;
                }
                int sx = bx + GRID_OFFSET + x * CELL_STEP - 4;
                int sy = by + GRID_OFFSET + y * CELL_STEP - 4;
                int texV = (stone == 1) ? 151 : 160;
                guiGraphics.blit(GOMOKU_TEX, sx, sy, 0, texV, 9, 9, 256, 256);

                if (this.state.lastTo() == y * 15 + x) {
                    guiGraphics.fill(sx + 3, sy + 3, sx + 6, sy + 6, 0xFFE53935);
                }
            }
        }

        // Hover indicator when it is local player's turn
        if (isLocalPlayersTurn()) {
            int gx = Math.round((mouseX - (bx + GRID_OFFSET)) / (float) CELL_STEP);
            int gy = Math.round((mouseY - (by + GRID_OFFSET)) / (float) CELL_STEP);
            if (gx >= 0 && gx < 15 && gy >= 0 && gy < 15 && this.board[gx][gy] == 0) {
                int hx = bx + GRID_OFFSET + gx * CELL_STEP - 4;
                int hy = by + GRID_OFFSET + gy * CELL_STEP - 4;
                guiGraphics.fill(hx, hy, hx + 9, hy + 9, 0x66E86A92);
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && isLocalPlayersTurn()) {
            int left = (this.width - PANEL_WIDTH) / 2;
            int top = (this.height - PANEL_HEIGHT) / 2;
            int bx = getBoardX(left);
            int by = getBoardY(top);

            if (mouseX >= bx && mouseX <= bx + BOARD_SIZE && mouseY >= by && mouseY <= by + BOARD_SIZE) {
                int gx = Math.round(((float) mouseX - (bx + GRID_OFFSET)) / CELL_STEP);
                int gy = Math.round(((float) mouseY - (by + GRID_OFFSET)) / CELL_STEP);
                if (gx >= 0 && gx < 15 && gy >= 0 && gy < 15 && this.board[gx][gy] == 0) {
                    sendMove(-1, gy * 15 + gx);
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
