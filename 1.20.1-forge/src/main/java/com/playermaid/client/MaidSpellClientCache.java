package com.playermaid.client;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pure client-side cache for synced MaidSpell visual/movement bauble states.
 * Zero references to {@code com.github.yimeng261.maidspell.*}.
 */
public final class MaidSpellClientCache {

    /**
     * Halo style encoding shared via {@link com.playermaid.network.SyncMaidSpellStatePacket}:
     * {@code < 0} = none, {@code 0..2} = Transmog Necklace, {@code 100..102} = Dream Cat Crystal 3-layer halo.
     */
    public static final int DREAM_HALO_OFFSET = 100;

    public record State(int haloStyle, boolean waterWalk, boolean lavaWalk) {
        public static final State EMPTY = new State(-1, false, false);
    }

    private static final Map<Integer, State> STATES = new ConcurrentHashMap<>();

    private MaidSpellClientCache() {
    }

    public static boolean isDreamHalo(int haloStyle) {
        return haloStyle >= DREAM_HALO_OFFSET;
    }

    public static int getDreamHaloIndex(int haloStyle) {
        return Math.max(0, Math.min(2, haloStyle - DREAM_HALO_OFFSET));
    }

    public static void update(int entityId, int haloStyle, boolean waterWalk, boolean lavaWalk) {
        if (haloStyle < 0 && !waterWalk && !lavaWalk) {
            STATES.remove(entityId);
        } else {
            STATES.put(entityId, new State(haloStyle, waterWalk, lavaWalk));
        }
    }

    public static int getHaloStyle(int entityId) {
        State state = STATES.get(entityId);
        return state != null ? state.haloStyle() : -1;
    }

    public static boolean hasWaterWalk(int entityId) {
        State state = STATES.get(entityId);
        return state != null && state.waterWalk();
    }

    public static boolean hasLavaWalk(int entityId) {
        State state = STATES.get(entityId);
        return state != null && state.lavaWalk();
    }

    public static void clear() {
        STATES.clear();
    }
}
