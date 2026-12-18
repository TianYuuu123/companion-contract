package com.playermaid.game;

import com.github.tartaricacid.touhoulittlemaid.api.game.gomoku.Point;
import com.github.tartaricacid.touhoulittlemaid.api.game.gomoku.Statue;
import com.github.tartaricacid.touhoulittlemaid.block.BlockCChess;
import com.github.tartaricacid.touhoulittlemaid.block.BlockGomoku;
import com.github.tartaricacid.touhoulittlemaid.block.BlockWChess;
import com.github.tartaricacid.touhoulittlemaid.block.properties.GomokuPart;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.tileentity.TileEntityCChess;
import com.github.tartaricacid.touhoulittlemaid.tileentity.TileEntityGomoku;
import com.github.tartaricacid.touhoulittlemaid.tileentity.TileEntityWChess;
import com.playermaid.diary.DiaryManager;
import com.playermaid.favorability.FavorabilityManager;
import com.playermaid.network.BoardGameActionPayload;
import com.playermaid.network.OpenBoardGameInvitePayload;
import com.playermaid.network.SyncBoardGamePayload;
import com.playermaid.relation.MaidRelationManager;
import com.playermaid.task.PlayerMaidTask;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side manager for two-player Gomoku, Chinese Chess, and Western Chess sessions
 * between a master and their player maid on Touhou Little Maid board blocks.
 */
public final class BoardGameSessionManager {

    public static final int INVITE_TIMEOUT_SECONDS = 30;
    private static final long INVITE_TIMEOUT_MS = INVITE_TIMEOUT_SECONDS * 1000L;
    private static final double DETECT_RADIUS = 8.0D;
    private static final double DETECT_RADIUS_SQR = DETECT_RADIUS * DETECT_RADIUS;

    private static final Map<BoardKey, GameSession> SESSIONS = new ConcurrentHashMap<>();
    private static final Map<UUID, PendingInvite> PENDING_INVITES = new ConcurrentHashMap<>();

    private BoardGameSessionManager() {
    }

    public record BoardKey(ResourceLocation dimension, BlockPos centerPos) {
    }

    public record PendingInvite(
            BoardKey boardKey,
            BoardGameType gameType,
            UUID hostUuid,
            String hostName,
            UUID maidUuid,
            long expiresAtMs
    ) {
        public boolean isExpired(long nowMs) {
            return nowMs > expiresAtMs;
        }
    }

    public static final class GameSession {
        public final BoardKey key;
        public final BoardGameType type;
        public final UUID firstPlayerUuid;
        public final String firstPlayerName;
        public final UUID secondPlayerUuid;
        public final String secondPlayerName;
        public boolean firstPlayerTurn = true;
        public BoardGameStatus status = BoardGameStatus.PLAYING;
        public boolean inCheck = false;
        public int lastFrom = -1;
        public int lastTo = -1;

        public GameSession(
                BoardKey key,
                BoardGameType type,
                UUID firstPlayerUuid,
                String firstPlayerName,
                UUID secondPlayerUuid,
                String secondPlayerName
        ) {
            this.key = key;
            this.type = type;
            this.firstPlayerUuid = firstPlayerUuid;
            this.firstPlayerName = firstPlayerName;
            this.secondPlayerUuid = secondPlayerUuid;
            this.secondPlayerName = secondPlayerName;
        }

        public boolean isParticipant(UUID uuid) {
            return this.firstPlayerUuid.equals(uuid) || this.secondPlayerUuid.equals(uuid);
        }

        public boolean isPlayersTurn(UUID uuid) {
            return this.firstPlayerTurn ? this.firstPlayerUuid.equals(uuid) : this.secondPlayerUuid.equals(uuid);
        }
    }

    @Nullable
    public static BoardGameType getBoardType(Block block) {
        if (block instanceof BlockGomoku) {
            return BoardGameType.GOMOKU;
        }
        if (block instanceof BlockCChess) {
            return BoardGameType.CCHESS;
        }
        if (block instanceof BlockWChess) {
            return BoardGameType.WCHESS;
        }
        return null;
    }

    @Nullable
    public static BlockPos resolveCenterPos(BlockState state, BlockPos clickedPos) {
        GomokuPart part = null;
        if (state.getBlock() instanceof BlockGomoku) {
            part = state.getValue(BlockGomoku.PART);
        } else if (state.getBlock() instanceof BlockCChess) {
            part = state.getValue(BlockCChess.PART);
        } else if (state.getBlock() instanceof BlockWChess) {
            part = state.getValue(BlockWChess.PART);
        }
        if (part == null) {
            return null;
        }
        return clickedPos.subtract(new Vec3i(part.getPosX(), 0, part.getPosY())).immutable();
    }

    /**
     * Intercepts right-click on Gomoku / CChess / WChess blocks:
     * - If an active 2-player session exists and actor is in it -> reopen board UI.
     * - If an owned regular EntityMaid is within 8 blocks -> return false (keep native AI game).
     * - Otherwise if an owned online player maid is within 8 blocks -> send 2-player invite and return true.
     */
    public static boolean handleBoardRightClick(
            ServerPlayer actor,
            ServerLevel level,
            BlockPos clickedPos,
            BlockState state
    ) {
        BoardGameType gameType = getBoardType(state.getBlock());
        if (gameType == null) {
            return false;
        }
        BlockPos centerPos = resolveCenterPos(state, clickedPos);
        if (centerPos == null) {
            return false;
        }

        BoardKey key = new BoardKey(level.dimension().location(), centerPos);
        GameSession existing = SESSIONS.get(key);
        if (existing != null && existing.type == gameType && existing.isParticipant(actor.getUUID())) {
            sendSyncToPlayer(actor, level, existing, true);
            return true;
        }

        Vec3 centerVec = Vec3.atCenterOf(centerPos);
        AABB searchBox = AABB.ofSize(centerVec, DETECT_RADIUS * 2.0D, DETECT_RADIUS * 2.0D, DETECT_RADIUS * 2.0D);

        // 1. If the player has an owned regular EntityMaid within 8 blocks, allow native AI play
        List<EntityMaid> ownedEntityMaids = level.getEntitiesOfClass(
                EntityMaid.class,
                searchBox,
                maid -> maid.isAlive()
                        && maid.isOwnedBy(actor)
                        && maid.distanceToSqr(centerVec) <= DETECT_RADIUS_SQR
        );
        if (!ownedEntityMaids.isEmpty()) {
            return false;
        }

        // 2. Look for the nearest online player maid owned by actor within 8 blocks
        ServerPlayer nearestPlayerMaid = null;
        double nearestDistSqr = Double.MAX_VALUE;
        for (ServerPlayer candidate : level.players()) {
            if (candidate == actor || !candidate.isAlive()) {
                continue;
            }
            if (!MaidRelationManager.isSuperiorMaster(actor, candidate)) {
                continue;
            }
            double distSqr = candidate.distanceToSqr(centerVec);
            if (distSqr <= DETECT_RADIUS_SQR && distSqr < nearestDistSqr) {
                nearestDistSqr = distSqr;
                nearestPlayerMaid = candidate;
            }
        }

        if (nearestPlayerMaid == null) {
            return false;
        }

        // BOARD_GAMES task synergy: auto-accept immediately and start two-player match without popup
        if (MaidRelationManager.getRelation(nearestPlayerMaid).task() == PlayerMaidTask.BOARD_GAMES) {
            MinecraftServer server = actor.getServer();
            if (server != null && resetBoardTile(level, centerPos, gameType)) {
                PENDING_INVITES.remove(nearestPlayerMaid.getUUID());
                GameSession session = new GameSession(
                        key,
                        gameType,
                        actor.getUUID(),
                        actor.getGameProfile().getName(),
                        nearestPlayerMaid.getUUID(),
                        nearestPlayerMaid.getGameProfile().getName()
                );
                SESSIONS.put(key, session);
                broadcastSync(server, level, session, true);
                return true;
            }
        }

        long now = System.currentTimeMillis();
        PendingInvite activeInvite = PENDING_INVITES.get(nearestPlayerMaid.getUUID());
        if (activeInvite != null && !activeInvite.isExpired(now)) {
            actor.displayClientMessage(
                    Component.translatable("message.companion_contract.board_game.invite_pending",
                            nearestPlayerMaid.getDisplayName()).withStyle(ChatFormatting.YELLOW),
                    true
            );
            return true;
        }

        String hostName = actor.getGameProfile().getName();
        PENDING_INVITES.put(nearestPlayerMaid.getUUID(), new PendingInvite(
                key, gameType, actor.getUUID(), hostName, nearestPlayerMaid.getUUID(), now + INVITE_TIMEOUT_MS
        ));

        PacketDistributor.sendToPlayer(
                nearestPlayerMaid,
                new OpenBoardGameInvitePayload(
                        key.dimension(), key.centerPos(), gameType, actor.getUUID(), hostName, INVITE_TIMEOUT_SECONDS
                )
        );

        actor.sendSystemMessage(Component.translatable(
                "message.companion_contract.board_game.invite_sent",
                nearestPlayerMaid.getDisplayName(),
                Component.translatable(gameType.getTranslationKey())
        ).withStyle(ChatFormatting.GREEN));
        return true;
    }

    public static void handleInviteResponse(
            ServerPlayer maid,
            ResourceLocation dimension,
            BlockPos centerPos,
            boolean accepted
    ) {
        long now = System.currentTimeMillis();
        PendingInvite invite = PENDING_INVITES.get(maid.getUUID());
        BoardKey key = new BoardKey(dimension, centerPos.immutable());

        if (invite == null || !invite.boardKey().equals(key)) {
            if (accepted) {
                maid.sendSystemMessage(Component.translatable("message.companion_contract.board_game.invite_expired")
                        .withStyle(ChatFormatting.RED));
            }
            return;
        }

        PENDING_INVITES.remove(maid.getUUID());
        MinecraftServer server = maid.getServer();
        ServerPlayer host = server != null ? server.getPlayerList().getPlayer(invite.hostUuid()) : null;

        if (invite.isExpired(now)) {
            if (accepted) {
                maid.sendSystemMessage(Component.translatable("message.companion_contract.board_game.invite_expired")
                        .withStyle(ChatFormatting.RED));
            }
            if (host != null) {
                host.sendSystemMessage(Component.translatable("message.companion_contract.board_game.invite_timed_out",
                        maid.getDisplayName()).withStyle(ChatFormatting.GRAY));
            }
            return;
        }

        if (!accepted) {
            maid.sendSystemMessage(Component.translatable("message.companion_contract.board_game.declined_self",
                    invite.hostName()).withStyle(ChatFormatting.YELLOW));
            if (host != null) {
                host.sendSystemMessage(Component.translatable("message.companion_contract.board_game.declined_host",
                        maid.getDisplayName()).withStyle(ChatFormatting.RED));
            }
            return;
        }

        if (host == null || server == null) {
            maid.sendSystemMessage(Component.translatable("message.companion_contract.board_game.host_offline",
                    invite.hostName()).withStyle(ChatFormatting.RED));
            return;
        }

        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        if (level == null || !resetBoardTile(level, centerPos, invite.gameType())) {
            maid.sendSystemMessage(Component.translatable("message.companion_contract.board_game.board_missing")
                    .withStyle(ChatFormatting.RED));
            return;
        }

        GameSession session = new GameSession(
                key,
                invite.gameType(),
                host.getUUID(),
                host.getGameProfile().getName(),
                maid.getUUID(),
                maid.getGameProfile().getName()
        );
        SESSIONS.put(key, session);

        broadcastSync(server, level, session, true);
    }

    public static void handleMove(
            ServerPlayer actor,
            ResourceLocation dimension,
            BlockPos centerPos,
            int from,
            int to
    ) {
        MinecraftServer server = actor.getServer();
        if (server == null) {
            return;
        }
        BoardKey key = new BoardKey(dimension, centerPos.immutable());
        GameSession session = SESSIONS.get(key);
        if (session == null || session.status != BoardGameStatus.PLAYING || !session.isPlayersTurn(actor.getUUID())) {
            return;
        }

        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        if (level == null) {
            return;
        }

        BoardGameStatus previousStatus = session.status;
        boolean moved = switch (session.type) {
            case GOMOKU -> applyGomokuMove(level, session, to);
            case CCHESS -> applyCChessMove(level, session, from, to);
            case WCHESS -> applyWChessMove(level, session, from, to);
        };

        if (moved) {
            level.playSound(null, centerPos, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.7F, 1.1F);
            if (previousStatus == BoardGameStatus.PLAYING && session.status != BoardGameStatus.PLAYING) {
                awardBoardGameFavorability(server, session);
            }
            broadcastSync(server, level, session, false);
        }
    }

    private static void awardBoardGameFavorability(MinecraftServer server, GameSession session) {
        ServerPlayer maidPlayer = server.getPlayerList().getPlayer(session.secondPlayerUuid);
        if (maidPlayer == null || !maidPlayer.isAlive()) {
            return;
        }
        FavorabilityManager.Source source;
        if (session.status == BoardGameStatus.SECOND_WIN) {
            source = switch (session.type) {
                case GOMOKU -> FavorabilityManager.Source.GOMOKU_WIN;
                case CCHESS -> FavorabilityManager.Source.CCHESS_WIN;
                case WCHESS -> FavorabilityManager.Source.WCHESS_WIN;
            };
        } else {
            source = FavorabilityManager.Source.BOARD_GAME_COMPANION;
        }
        FavorabilityManager.apply(maidPlayer, source);
        DiaryManager.onBoardGameEnded(maidPlayer, session.type, session.status);
    }

    public static void handleAction(
            ServerPlayer actor,
            ResourceLocation dimension,
            BlockPos centerPos,
            int action
    ) {
        MinecraftServer server = actor.getServer();
        if (server == null) {
            return;
        }
        BoardKey key = new BoardKey(dimension, centerPos.immutable());
        GameSession session = SESSIONS.get(key);
        if (session == null || !session.isParticipant(actor.getUUID())) {
            return;
        }

        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        if (level == null) {
            return;
        }

        if (action == BoardGameActionPayload.ACTION_RESIGN && session.status == BoardGameStatus.PLAYING) {
            session.status = session.firstPlayerUuid.equals(actor.getUUID())
                    ? BoardGameStatus.SECOND_WIN
                    : BoardGameStatus.FIRST_WIN;
            session.inCheck = false;
            broadcastSync(server, level, session, false);
        } else if (action == BoardGameActionPayload.ACTION_RESTART) {
            if (resetBoardTile(level, centerPos, session.type)) {
                session.firstPlayerTurn = true;
                session.status = BoardGameStatus.PLAYING;
                session.inCheck = false;
                session.lastFrom = -1;
                session.lastTo = -1;
                broadcastSync(server, level, session, false);
            }
        }
    }

    private static boolean applyGomokuMove(ServerLevel level, GameSession session, int cellIndex) {
        if (cellIndex < 0 || cellIndex >= 225) {
            return false;
        }
        int x = cellIndex % 15;
        int y = cellIndex / 15;

        BlockEntity be = level.getBlockEntity(session.key.centerPos());
        if (!(be instanceof TileEntityGomoku tile)) {
            return false;
        }
        byte[][] board = tile.getChessData();
        if (board[x][y] != Point.EMPTY) {
            return false;
        }

        int stone = session.firstPlayerTurn ? Point.BLACK : Point.WHITE;
        tile.setChessData(x, y, stone);
        session.lastFrom = -1;
        session.lastTo = cellIndex;
        session.inCheck = false;

        if (checkGomokuWin(tile.getChessData(), x, y, (byte) stone)) {
            session.status = session.firstPlayerTurn ? BoardGameStatus.FIRST_WIN : BoardGameStatus.SECOND_WIN;
            tile.setStatue(Statue.WIN);
        } else if (isGomokuBoardFull(tile.getChessData())) {
            session.status = BoardGameStatus.DRAW;
            tile.setStatue(Statue.DRAW);
        } else {
            session.firstPlayerTurn = !session.firstPlayerTurn;
            tile.setPlayerTurn(session.firstPlayerTurn);
            tile.setStatue(Statue.IN_PROGRESS);
        }

        tile.refresh();
        return true;
    }

    private static boolean checkGomokuWin(byte[][] board, int x, int y, byte stone) {
        int[][] dirs = {{1, 0}, {0, 1}, {1, 1}, {1, -1}};
        for (int[] d : dirs) {
            int count = 1;
            count += countDir(board, x, y, d[0], d[1], stone);
            count += countDir(board, x, y, -d[0], -d[1], stone);
            if (count >= 5) {
                return true;
            }
        }
        return false;
    }

    private static int countDir(byte[][] board, int x, int y, int dx, int dy, byte stone) {
        int count = 0;
        int cx = x + dx;
        int cy = y + dy;
        while (cx >= 0 && cx < 15 && cy >= 0 && cy < 15 && board[cx][cy] == stone) {
            count++;
            cx += dx;
            cy += dy;
        }
        return count;
    }

    private static boolean isGomokuBoardFull(byte[][] board) {
        for (int x = 0; x < 15; x++) {
            for (int y = 0; y < 15; y++) {
                if (board[x][y] == Point.EMPTY) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean applyCChessMove(ServerLevel level, GameSession session, int srcSq, int dstSq) {
        BlockEntity be = level.getBlockEntity(session.key.centerPos());
        if (!(be instanceof TileEntityCChess tile)) {
            return false;
        }

        com.github.tartaricacid.touhoulittlemaid.api.game.xqwlight.Position pos = tile.getChessData();
        int expectedSide = session.firstPlayerTurn ? 0 : 1;
        if (pos.sdPlayer != expectedSide) {
            return false;
        }

        int mv = com.github.tartaricacid.touhoulittlemaid.api.game.xqwlight.Position.MOVE(srcSq, dstSq);
        if (!pos.legalMove(mv) || !pos.makeMove(mv)) {
            return false;
        }

        session.lastFrom = srcSq;
        session.lastTo = dstSq;
        tile.addChessCounter();
        tile.setSelectChessPoint(dstSq);

        boolean mate = pos.isMate();
        boolean inCheck = pos.inCheck();
        session.inCheck = inCheck;
        tile.setCheckmate(mate);

        if (mate) {
            // In Chinese Chess, having no legal moves (checkmate or stalemate) is a loss for the side to move
            session.status = session.firstPlayerTurn ? BoardGameStatus.FIRST_WIN : BoardGameStatus.SECOND_WIN;
        } else {
            session.firstPlayerTurn = (pos.sdPlayer == 0);
        }

        tile.refresh();
        return true;
    }

    private static boolean applyWChessMove(ServerLevel level, GameSession session, int srcSq, int dstSq) {
        BlockEntity be = level.getBlockEntity(session.key.centerPos());
        if (!(be instanceof TileEntityWChess tile)) {
            return false;
        }

        com.github.tartaricacid.touhoulittlemaid.api.game.chess.Position pos = tile.getChessData();
        int expectedSide = session.firstPlayerTurn ? 0 : 1;
        if (pos.sdPlayer != expectedSide) {
            return false;
        }

        int mv = com.github.tartaricacid.touhoulittlemaid.api.game.chess.Position.MOVE(srcSq, dstSq);
        if (!pos.legalMove(mv) || !pos.makeMove(mv)) {
            return false;
        }

        session.lastFrom = srcSq;
        session.lastTo = dstSq;
        tile.addChessCounter();
        tile.setSelectChessPoint(dstSq);

        boolean mate = pos.isMate();
        boolean inCheck = pos.inCheck();
        session.inCheck = inCheck;
        tile.setCheckmate(mate);

        if (mate) {
            if (inCheck) {
                session.status = session.firstPlayerTurn ? BoardGameStatus.FIRST_WIN : BoardGameStatus.SECOND_WIN;
            } else {
                session.status = BoardGameStatus.DRAW;
            }
        } else {
            session.firstPlayerTurn = (pos.sdPlayer == 0);
        }

        tile.refresh();
        return true;
    }

    private static boolean resetBoardTile(ServerLevel level, BlockPos centerPos, BoardGameType type) {
        BlockEntity be = level.getBlockEntity(centerPos);
        if (type == BoardGameType.GOMOKU && be instanceof TileEntityGomoku tile) {
            tile.reset();
            tile.refresh();
            return true;
        }
        if (type == BoardGameType.CCHESS && be instanceof TileEntityCChess tile) {
            tile.reset();
            tile.refresh();
            return true;
        }
        if (type == BoardGameType.WCHESS && be instanceof TileEntityWChess tile) {
            tile.reset();
            tile.refresh();
            return true;
        }
        return false;
    }

    private static String serializeBoardState(ServerLevel level, GameSession session) {
        BlockEntity be = level.getBlockEntity(session.key.centerPos());
        if (session.type == BoardGameType.GOMOKU && be instanceof TileEntityGomoku tile) {
            byte[][] board = tile.getChessData();
            StringBuilder sb = new StringBuilder(225);
            for (int y = 0; y < 15; y++) {
                for (int x = 0; x < 15; x++) {
                    sb.append((char) ('0' + board[x][y]));
                }
            }
            return sb.toString();
        }
        if (session.type == BoardGameType.CCHESS && be instanceof TileEntityCChess tile) {
            return tile.getChessData().toFen();
        }
        if (session.type == BoardGameType.WCHESS && be instanceof TileEntityWChess tile) {
            return tile.getChessData().toFen();
        }
        return "";
    }

    private static void broadcastSync(MinecraftServer server, ServerLevel level, GameSession session, boolean openScreen) {
        SyncBoardGamePayload payload = buildPayload(level, session, openScreen);
        ServerPlayer first = server.getPlayerList().getPlayer(session.firstPlayerUuid);
        ServerPlayer second = server.getPlayerList().getPlayer(session.secondPlayerUuid);
        if (first != null) {
            PacketDistributor.sendToPlayer(first, payload);
        }
        if (second != null) {
            PacketDistributor.sendToPlayer(second, payload);
        }
    }

    private static void sendSyncToPlayer(ServerPlayer target, ServerLevel level, GameSession session, boolean openScreen) {
        PacketDistributor.sendToPlayer(target, buildPayload(level, session, openScreen));
    }

    private static SyncBoardGamePayload buildPayload(ServerLevel level, GameSession session, boolean openScreen) {
        return new SyncBoardGamePayload(
                session.key.dimension(),
                session.key.centerPos(),
                session.type,
                session.firstPlayerUuid,
                session.firstPlayerName,
                session.secondPlayerUuid,
                session.secondPlayerName,
                session.firstPlayerTurn,
                session.status,
                session.inCheck,
                session.lastFrom,
                session.lastTo,
                serializeBoardState(level, session),
                openScreen
        );
    }

    public static void clearForPlayer(UUID playerUuid) {
        PENDING_INVITES.remove(playerUuid);
        PENDING_INVITES.values().removeIf(inv -> inv.hostUuid().equals(playerUuid));
    }

    public static void clearAll() {
        SESSIONS.clear();
        PENDING_INVITES.clear();
    }
}
