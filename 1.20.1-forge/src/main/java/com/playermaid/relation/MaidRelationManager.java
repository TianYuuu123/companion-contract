package com.playermaid.relation;

import com.github.tartaricacid.touhoulittlemaid.capability.MaidNumCapability;
import com.github.tartaricacid.touhoulittlemaid.capability.MaidNumCapabilityProvider;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.world.data.MaidInfo;
import com.github.tartaricacid.touhoulittlemaid.world.data.MaidWorldData;
import com.mojang.authlib.GameProfile;
import com.playermaid.capability.MaidBaubleData;
import com.playermaid.capability.MaidRangeMode;
import com.playermaid.capability.MaidRelationData;
import com.playermaid.capability.PlayerMaidCapability;
import com.playermaid.compat.maidspell.MaidSpellCompat;
import com.playermaid.compat.tacz.TaCZCompat;
import com.playermaid.config.CompanionCommonConfig;
import com.playermaid.data.PlayerMaidSavedData;
import com.playermaid.diary.DiaryManager;
import com.playermaid.event.PlayerMaidEvents;
import com.playermaid.favorability.FavorabilityManager;
import com.playermaid.item.MaidRosterItem;
import com.playermaid.item.ModItems;
import com.playermaid.menu.AbstractPlayerMaidMenu;
import com.playermaid.menu.PlayerMaidBaubleMenu;
import com.playermaid.menu.PlayerMaidMenu;
import com.playermaid.network.MaidRosterEntry;
import com.playermaid.network.ModNetwork;
import com.playermaid.network.OpenContractRequestPacket;
import com.playermaid.network.OpenMaidRosterPacket;
import com.playermaid.network.SwitchMaidTabPacket;
import com.playermaid.network.SyncMaidRelationPacket;
import com.playermaid.network.UpdateMaidRangePacket;
import com.playermaid.task.PlayerMaidTask;
import com.playermaid.voice.PlayerMaidVoiceManager;
import com.playermaid.wish.WishManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Server-side manager for player-maid relationships, multi-level hierarchy permissions (A -> B -> C),
 * Narcissus Water Mirror Self-Contract, pending cake contract requests, forced/release contracts,
 * roster indexing, and activity range enforcement.
 */
public final class MaidRelationManager {

    public static final int REQUEST_TIMEOUT_SECONDS = 30;
    public static final int MAX_HIERARCHY_DEPTH = 32;
    private static final long REQUEST_TIMEOUT_MS = REQUEST_TIMEOUT_SECONDS * 1000L;
    private static final long RANGE_TELEPORT_COOLDOWN_TICKS = 40L;

    /**
     * Client-registered lookup into the synced client relation cache (set by PlayerMaidClient).
     */
    @Nullable
    private static volatile Function<UUID, @Nullable MaidRelationData> clientRelationLookup;

    /**
     * Optional soft-dependency hooks (populated by MaidSpellCompat in Round 4).
     */
    private static volatile Predicate<Player> enderPocketChecker = player -> false;
    private static volatile BiPredicate<Player, Player> remoteInventoryChecker = (master, maid) -> false;

    /**
     * Keyed by target maid UUID -> active pending contract request.
     */
    private static final Map<UUID, PendingRequest> PENDING_REQUESTS = new ConcurrentHashMap<>();

    /**
     * Keyed by master UUID -> last block coordinate selected via sneak + right-click with Maid Roster.
     */
    private static final Map<UUID, MaidRosterItem.SelectedAnchor> LAST_SELECTED_ANCHOR = new ConcurrentHashMap<>();

    /**
     * Keyed by maid UUID -> server tick when the maid was last pulled back into range.
     */
    private static final Map<UUID, Long> LAST_TELEPORT_TICK = new ConcurrentHashMap<>();

    private MaidRelationManager() {
    }

    public record PendingRequest(UUID masterUuid, String masterName, UUID maidUuid, long expiresAtMs) {
        public boolean isExpired(long nowMs) {
            return nowMs > expiresAtMs;
        }
    }

    public record ManagedMaidInfo(
            UUID maidUuid,
            UUID directMasterUuid,
            String directMasterName,
            boolean direct,
            boolean selfContract
    ) {
    }

    public static void setClientRelationLookup(@Nullable Function<UUID, @Nullable MaidRelationData> lookup) {
        clientRelationLookup = lookup;
    }

    public static void setRemoteBackpackHooks(
            Predicate<Player> hasEnderPocket,
            BiPredicate<Player, Player> canRemoteOpen
    ) {
        enderPocketChecker = hasEnderPocket != null ? hasEnderPocket : player -> false;
        remoteInventoryChecker = canRemoteOpen != null ? canRemoteOpen : (master, maid) -> false;
    }

    public static boolean canRemoteOpenInventory(Player master, Player maid) {
        return remoteInventoryChecker.test(master, maid);
    }

    public static MaidRelationData getRelation(Player player) {
        return PlayerMaidCapability.getRelation(player);
    }

    /**
     * Returns true if {@code player} is currently in a Narcissus Water Mirror Self-Contract.
     */
    public static boolean isSelfContract(@Nullable Player player) {
        if (player == null) {
            return false;
        }
        if (getRelation(player).isSelfContract(player)) {
            return true;
        }
        if (player.level().isClientSide()) {
            Function<UUID, @Nullable MaidRelationData> lookup = clientRelationLookup;
            if (lookup != null) {
                MaidRelationData cached = lookup.apply(player.getUUID());
                return cached != null && cached.isSelfContract(player.getUUID());
            }
        }
        return false;
    }

    /**
     * Server-side check for whether {@code playerUuid} is currently in a Water Mirror Self-Contract.
     */
    public static boolean isSelfContract(@Nullable MinecraftServer server, @Nullable UUID playerUuid) {
        if (server == null || playerUuid == null) {
            return false;
        }
        UUID direct = getDirectMasterUuidServer(server, playerUuid);
        return playerUuid.equals(direct);
    }

    // ==================== MULTI-LEVEL HIERARCHY PERMISSION APIs ====================

    /**
     * Returns true ONLY if {@code candidateMaster} is the direct master of {@code maid}.
     */
    public static boolean isDirectMaster(@Nullable Player candidateMaster, @Nullable Player maid) {
        if (candidateMaster == null || maid == null || candidateMaster.getUUID().equals(maid.getUUID())) {
            return false;
        }
        return getRelation(maid).isMaster(candidateMaster);
    }

    /**
     * Returns true ONLY if {@code candidateMasterUuid} is the direct master of {@code maidUuid}
     * (reads live capability if online, otherwise falls back to {@link PlayerMaidSavedData}).
     */
    public static boolean isDirectMaster(
            @Nullable MinecraftServer server,
            @Nullable UUID candidateMasterUuid,
            @Nullable UUID maidUuid
    ) {
        if (server == null || candidateMasterUuid == null || maidUuid == null || candidateMasterUuid.equals(maidUuid)) {
            return false;
        }
        UUID direct = getDirectMasterUuidServer(server, maidUuid);
        return candidateMasterUuid.equals(direct);
    }

    /**
     * Returns true if {@code candidateMasterUuid} is the direct master OR any higher-level superior
     * master of {@code maidUuid} (cycle-safe, max depth {@link #MAX_HIERARCHY_DEPTH}).
     * Also returns true if {@code candidateMasterUuid.equals(maidUuid)} and the player holds a Self-Contract.
     */
    public static boolean isSuperiorMaster(
            @Nullable MinecraftServer server,
            @Nullable UUID candidateMasterUuid,
            @Nullable UUID maidUuid
    ) {
        if (server == null || candidateMasterUuid == null || maidUuid == null) {
            return false;
        }
        if (candidateMasterUuid.equals(maidUuid)) {
            return isSelfContract(server, maidUuid);
        }
        Set<UUID> visited = new HashSet<>();
        visited.add(maidUuid);
        UUID current = getDirectMasterUuidServer(server, maidUuid);
        int depth = 0;
        while (current != null && depth < MAX_HIERARCHY_DEPTH) {
            if (current.equals(candidateMasterUuid)) {
                return true;
            }
            if (!visited.add(current)) {
                break;
            }
            UUID next = getDirectMasterUuidServer(server, current);
            if (next == null || next.equals(current)) {
                break;
            }
            current = next;
            depth++;
        }
        return false;
    }

    /**
     * Dual-sided superior master check: delegates to the authoritative server chain on server,
     * and walks the synced client relation cache on client.
     * Also returns true for a self-contracted player managing themselves.
     */
    public static boolean isSuperiorMaster(@Nullable Player candidateMaster, @Nullable Player maid) {
        if (candidateMaster == null || maid == null) {
            return false;
        }
        if (candidateMaster.getUUID().equals(maid.getUUID())) {
            return isSelfContract(maid);
        }
        if (!maid.level().isClientSide() && maid.getServer() != null) {
            return isSuperiorMaster(maid.getServer(), candidateMaster.getUUID(), maid.getUUID());
        }
        UUID targetMasterUuid = candidateMaster.getUUID();
        Set<UUID> visited = new HashSet<>();
        visited.add(maid.getUUID());

        UUID current = getDirectMasterUuidClient(maid.level(), maid.getUUID(), maid);
        int depth = 0;
        while (current != null && depth < MAX_HIERARCHY_DEPTH) {
            if (current.equals(targetMasterUuid)) {
                return true;
            }
            if (!visited.add(current)) {
                break;
            }
            UUID next = getDirectMasterUuidClient(maid.level(), current, null);
            if (next == null || next.equals(current)) {
                break;
            }
            current = next;
            depth++;
        }
        return false;
    }

    /**
     * Returns the top-most root master UUID of {@code playerUuid}'s hierarchy tree (or {@code playerUuid}
     * itself if they have no master or are self-contracted). Two entities sharing the same root belong to the same maid tree.
     */
    public static UUID getRootMasterUuid(@Nullable MinecraftServer server, UUID playerUuid, @Nullable Level fallbackLevel) {
        Set<UUID> visited = new HashSet<>();
        UUID current = playerUuid;
        visited.add(current);
        int depth = 0;
        while (depth < MAX_HIERARCHY_DEPTH) {
            UUID parent = server != null
                    ? getDirectMasterUuidServer(server, current)
                    : (fallbackLevel != null ? getDirectMasterUuidClient(fallbackLevel, current, null) : null);
            if (parent == null || parent.equals(current) || !visited.add(parent)) {
                break;
            }
            current = parent;
            depth++;
        }
        return current;
    }

    public static UUID getRootMasterUuid(Player player) {
        if (!player.level().isClientSide() && player.getServer() != null) {
            return getRootMasterUuid(player.getServer(), player.getUUID(), player.level());
        }
        Set<UUID> visited = new HashSet<>();
        UUID current = player.getUUID();
        visited.add(current);
        UUID parent = getDirectMasterUuidClient(player.level(), current, player);
        int depth = 0;
        while (parent != null && !parent.equals(current) && depth < MAX_HIERARCHY_DEPTH && visited.add(parent)) {
            current = parent;
            parent = getDirectMasterUuidClient(player.level(), current, null);
            depth++;
        }
        return current;
    }

    public static boolean areInSameMaidTree(@Nullable Player a, @Nullable Player b) {
        if (a == null || b == null) {
            return false;
        }
        if (a.getUUID().equals(b.getUUID())) {
            return true;
        }
        return getRootMasterUuid(a).equals(getRootMasterUuid(b));
    }

    /**
     * Friendly-entity check covering the maid herself, direct/superior masters, players in the same maid tree,
     * and owned EntityMaids / tameable pets belonging to anyone in the same maid tree.
     */
    public static boolean isFriendlyEntity(Player maid, @Nullable UUID masterUuid, Entity entity) {
        if (entity == maid) {
            return true;
        }
        if (masterUuid != null && entity.getUUID().equals(masterUuid)) {
            return true;
        }
        UUID maidRoot = getRootMasterUuid(maid);
        if (entity instanceof Player otherPlayer) {
            return maidRoot.equals(getRootMasterUuid(otherPlayer));
        }
        if (entity instanceof EntityMaid tlmMaid) {
            UUID owner = tlmMaid.getOwnerUUID();
            if (owner == null) {
                return false;
            }
            return owner.equals(masterUuid)
                    || owner.equals(maid.getUUID())
                    || maidRoot.equals(getRootMasterUuid(maid.getServer(), owner, maid.level()));
        }
        if (entity instanceof OwnableEntity ownable) {
            UUID owner = ownable.getOwnerUUID();
            if (owner == null) {
                return false;
            }
            return owner.equals(masterUuid)
                    || owner.equals(maid.getUUID())
                    || maidRoot.equals(getRootMasterUuid(maid.getServer(), owner, maid.level()));
        }
        return false;
    }

    /**
     * Returns true if {@code a} and {@code b} are distinct players in a direct or superior master-maid relationship.
     */
    public static boolean isMasterMaidPair(@Nullable Player a, @Nullable Player b) {
        if (a == null || b == null || a.getUUID().equals(b.getUUID())) {
            return false;
        }
        return isSuperiorMaster(a, b) || isSuperiorMaster(b, a);
    }

    /**
     * Returns true when bidirectional master-maid friendly fire protection should cancel damage between
     * {@code attacker} and {@code victim} (based on the subordinate maid's {@code friendlyFireProtected} toggle).
     */
    public static boolean isMasterMaidFriendlyFireProtected(@Nullable Player attacker, @Nullable Player victim) {
        if (attacker == null || victim == null || attacker.getUUID().equals(victim.getUUID())) {
            return false;
        }
        if (isSuperiorMaster(attacker, victim)) {
            MaidRelationData maidRel = getRelation(victim);
            return maidRel.hasMaster() && !maidRel.isSelfContract(victim) && maidRel.friendlyFireProtected();
        }
        if (isSuperiorMaster(victim, attacker)) {
            MaidRelationData maidRel = getRelation(attacker);
            return maidRel.hasMaster() && !maidRel.isSelfContract(attacker) && maidRel.friendlyFireProtected();
        }
        return false;
    }

    @Nullable
    public static UUID getDirectMasterUuid(MinecraftServer server, UUID playerUuid) {
        return getDirectMasterUuidServer(server, playerUuid);
    }

    @Nullable
    private static UUID getDirectMasterUuidServer(MinecraftServer server, UUID playerUuid) {
        ServerPlayer online = server.getPlayerList().getPlayer(playerUuid);
        if (online != null) {
            return getRelation(online).masterUuid().orElse(null);
        }
        PlayerMaidSavedData.MaidEntry saved = PlayerMaidSavedData.get(server).getMaid(playerUuid);
        return saved != null ? saved.masterUuid() : null;
    }

    @Nullable
    private static UUID getDirectMasterUuidClient(Level level, UUID playerUuid, @Nullable Player knownEntity) {
        if (knownEntity != null) {
            Optional<UUID> fromEntity = getRelation(knownEntity).masterUuid();
            if (fromEntity.isPresent()) {
                return fromEntity.get();
            }
        }
        Function<UUID, @Nullable MaidRelationData> lookup = clientRelationLookup;
        if (lookup != null) {
            MaidRelationData cached = lookup.apply(playerUuid);
            if (cached != null) {
                return cached.masterUuid().orElse(null);
            }
        }
        if (knownEntity == null) {
            Player inLevel = level.getPlayerByUUID(playerUuid);
            if (inLevel != null) {
                return getRelation(inLevel).masterUuid().orElse(null);
            }
        }
        return null;
    }

    /**
     * Collects ALL direct and multi-level subordinate player maids managed by {@code masterUuid} via BFS.
     */
    public static List<ManagedMaidInfo> collectManagedMaids(MinecraftServer server, UUID masterUuid) {
        PlayerMaidSavedData savedData = PlayerMaidSavedData.get(server);
        Map<UUID, UUID> maidToDirectMaster = new LinkedHashMap<>();

        // 1. Seed from saved world index (covers offline maids)
        for (PlayerMaidSavedData.MaidEntry entry : savedData.getAllEntries().values()) {
            ServerPlayer online = server.getPlayerList().getPlayer(entry.maidUuid());
            if (online != null) {
                MaidRelationData live = getRelation(online);
                if (live.hasMaster()) {
                    maidToDirectMaster.put(entry.maidUuid(), live.masterUuid().get());
                } else {
                    savedData.removeMaid(entry.maidUuid());
                }
            } else {
                maidToDirectMaster.put(entry.maidUuid(), entry.masterUuid());
            }
        }

        // 2. Merge live capabilities of all online players (authoritative)
        for (ServerPlayer online : server.getPlayerList().getPlayers()) {
            MaidRelationData live = getRelation(online);
            if (live.hasMaster()) {
                UUID directMaster = live.masterUuid().get();
                maidToDirectMaster.put(online.getUUID(), directMaster);
                if (savedData.getMaid(online.getUUID()) == null) {
                    savedData.putMaid(
                            online.getUUID(),
                            directMaster,
                            online.getGameProfile().getName(),
                            live.rangeMode(),
                            live.rangeRadius(),
                            live.anchorPos(),
                            live.anchorDimension(),
                            false,
                            live.chatSuffix(),
                            live.favorability(),
                            live.voiceEnabled(),
                            live.soundPackId()
                    );
                }
            } else {
                maidToDirectMaster.remove(online.getUUID());
            }
        }

        // 3. Build parent -> children adjacency (skip self-contract loops to prevent cycles)
        Map<UUID, List<UUID>> childrenByMaster = new HashMap<>();
        for (Map.Entry<UUID, UUID> e : maidToDirectMaster.entrySet()) {
            if (e.getKey().equals(e.getValue())) {
                continue;
            }
            childrenByMaster.computeIfAbsent(e.getValue(), k -> new ArrayList<>()).add(e.getKey());
        }

        // 4. BFS starting from masterUuid with cycle & depth protection
        List<ManagedMaidInfo> result = new ArrayList<>();
        if (masterUuid.equals(maidToDirectMaster.get(masterUuid))) {
            result.add(new ManagedMaidInfo(masterUuid, masterUuid, "", true, true));
        }
        Set<UUID> visited = new HashSet<>();
        visited.add(masterUuid);

        record QueueNode(UUID uuid, int depth) {
        }
        Deque<QueueNode> queue = new ArrayDeque<>();
        queue.add(new QueueNode(masterUuid, 0));

        while (!queue.isEmpty()) {
            QueueNode node = queue.poll();
            if (node.depth() >= MAX_HIERARCHY_DEPTH) {
                continue;
            }
            List<UUID> children = childrenByMaster.get(node.uuid());
            if (children == null) {
                continue;
            }
            for (UUID childUuid : children) {
                if (!visited.add(childUuid)) {
                    continue;
                }
                boolean isDirect = node.depth() == 0;
                String directMasterName = isDirect
                        ? ""
                        : resolvePlayerName(server, savedData, node.uuid(), childUuid);
                result.add(new ManagedMaidInfo(childUuid, node.uuid(), directMasterName, isDirect, false));
                queue.add(new QueueNode(childUuid, node.depth() + 1));
            }
        }
        return result;
    }

    public static String resolvePlayerName(
            MinecraftServer server,
            PlayerMaidSavedData savedData,
            UUID playerUuid,
            @Nullable UUID childMaidUuid
    ) {
        ServerPlayer online = server.getPlayerList().getPlayer(playerUuid);
        if (online != null) {
            return online.getGameProfile().getName();
        }
        if (childMaidUuid != null) {
            ServerPlayer onlineChild = server.getPlayerList().getPlayer(childMaidUuid);
            if (onlineChild != null) {
                MaidRelationData childRel = getRelation(onlineChild);
                if (childRel.isMaster(playerUuid) && !childRel.masterName().isEmpty()) {
                    return childRel.masterName();
                }
            }
        }
        PlayerMaidSavedData.MaidEntry saved = savedData.getMaid(playerUuid);
        if (saved != null && !saved.maidName().isEmpty()) {
            return saved.maidName();
        }
        if (server.getProfileCache() != null) {
            Optional<GameProfile> profile = server.getProfileCache().get(playerUuid);
            if (profile.isPresent() && profile.get().getName() != null && !profile.get().getName().isBlank()) {
                return profile.get().getName();
            }
        }
        return playerUuid.toString().substring(0, 8);
    }

    /**
     * Assigns {@code master} as the master of {@code maid}, resetting activity range to NONE
     * and updating the world-level index.
     */
    public static void setMaster(ServerPlayer maid, ServerPlayer master) {
        int preservedFav = CompanionCommonConfig.isKeepFavorabilityOnRelease()
                ? getRelation(maid).favorability()
                : MaidRelationData.MIN_FAVORABILITY;
        MaidRelationData relation = MaidRelationData.of(master.getUUID(), master.getGameProfile().getName(), preservedFav);
        PlayerMaidCapability.setRelation(maid, relation);
        LAST_TELEPORT_TICK.remove(maid.getUUID());

        MinecraftServer server = maid.getServer();
        if (server != null) {
            PlayerMaidSavedData.get(server).putMaid(
                    maid.getUUID(),
                    master.getUUID(),
                    maid.getGameProfile().getName(),
                    relation.rangeMode(),
                    relation.rangeRadius(),
                    relation.anchorPos(),
                    relation.anchorDimension(),
                    false,
                    relation.chatSuffix(),
                    relation.favorability(),
                    relation.voiceEnabled(),
                    relation.soundPackId()
            );
        }
        FavorabilityManager.applyAttributes(maid);
        syncToClients(maid);
        PlayerMaidEvents.syncMasterStatusForMaid(maid);
        DiaryManager.onContractCreated(maid);
    }

    /**
     * Establishes a Narcissus Water Mirror Self-Contract for {@code player}
     * (sets their own UUID and username as master).
     */
    public static void setSelfContract(ServerPlayer player) {
        PENDING_REQUESTS.remove(player.getUUID());
        int preservedFav = CompanionCommonConfig.isKeepFavorabilityOnRelease()
                ? getRelation(player).favorability()
                : MaidRelationData.MIN_FAVORABILITY;
        MaidRelationData relation = MaidRelationData.of(player.getUUID(), player.getGameProfile().getName(), preservedFav);
        PlayerMaidCapability.setRelation(player, relation);
        LAST_TELEPORT_TICK.remove(player.getUUID());

        MinecraftServer server = player.getServer();
        if (server != null) {
            PlayerMaidSavedData.get(server).putMaid(
                    player.getUUID(),
                    player.getUUID(),
                    player.getGameProfile().getName(),
                    relation.rangeMode(),
                    relation.rangeRadius(),
                    relation.anchorPos(),
                    relation.anchorDimension(),
                    false,
                    relation.chatSuffix(),
                    relation.favorability(),
                    relation.voiceEnabled(),
                    relation.soundPackId()
            );
        }
        FavorabilityManager.applyAttributes(player);
        syncToClients(player);
        PlayerMaidEvents.syncMasterStatusForMaid(player);
        DiaryManager.onSelfContractCreated(player);
    }

    /**
     * Clears {@code maid}'s master relation, resets activity range to NONE,
     * and removes them from the world index.
     */
    public static void clearMaster(ServerPlayer maid) {
        TaCZCompat.stopAiming(maid);
        int preservedFav = CompanionCommonConfig.isKeepFavorabilityOnRelease()
                ? getRelation(maid).favorability()
                : MaidRelationData.MIN_FAVORABILITY;
        PlayerMaidCapability.setRelation(maid, MaidRelationData.EMPTY.withFavorability(preservedFav));
        LAST_TELEPORT_TICK.remove(maid.getUUID());
        PlayerMaidEvents.clearRecentDeaths(maid.getUUID());

        MinecraftServer server = maid.getServer();
        if (server != null) {
            PlayerMaidSavedData.get(server).removeMaid(maid.getUUID());
        }
        FavorabilityManager.applyAttributes(maid);
        MaidSpellCompat.onRelationCleared(maid);
        syncToClients(maid);
    }

    /**
     * Extracts all non-empty baubles from {@code onlineMaid} and returns them to {@code oldMasterUuid}
     * (into inventory or dropped at their feet if online; queued in {@link PlayerMaidSavedData} if offline).
     */
    public static void returnBaublesToMaster(MinecraftServer server, UUID oldMasterUuid, ServerPlayer onlineMaid) {
        MaidBaubleData baubles = PlayerMaidCapability.getBaubles(onlineMaid);
        if (baubles.isEmpty()) {
            return;
        }

        List<ItemStack> extracted = new ArrayList<>();
        for (int i = 0; i < baubles.getSlotCount(); i++) {
            ItemStack stack = baubles.getStack(i);
            if (!stack.isEmpty()) {
                extracted.add(stack.copy());
                baubles.setStack(i, ItemStack.EMPTY);
            }
        }
        if (extracted.isEmpty()) {
            return;
        }

        ServerPlayer oldMaster = server.getPlayerList().getPlayer(oldMasterUuid);
        if (oldMaster != null) {
            giveOrDropItems(oldMaster, extracted);
            if (oldMasterUuid.equals(onlineMaid.getUUID())) {
                oldMaster.sendSystemMessage(Component.translatable(
                        "message.companion_contract.bauble.returned_to_self",
                        extracted.size()
                ).withStyle(ChatFormatting.AQUA));
            } else {
                oldMaster.sendSystemMessage(Component.translatable(
                        "message.companion_contract.bauble.returned_to_master",
                        onlineMaid.getDisplayName(),
                        extracted.size()
                ).withStyle(ChatFormatting.AQUA));
            }
        } else {
            PlayerMaidSavedData.get(server).queueReturnItems(oldMasterUuid, extracted);
        }
    }

    private static void giveOrDropItems(ServerPlayer receiver, List<ItemStack> items) {
        for (ItemStack stack : items) {
            if (stack.isEmpty()) {
                continue;
            }
            ItemStack toGive = stack.copy();
            boolean added = receiver.getInventory().add(toGive);
            if (!added || !toGive.isEmpty()) {
                receiver.drop(toGive, false);
            }
        }
        receiver.getInventory().setChanged();
        receiver.inventoryMenu.broadcastChanges();
    }

    /**
     * Handles opening a player maid's own bauble screen via hotkey (default C).
     */
    public static void handleOpenSelfBaubles(ServerPlayer player) {
        if (!getRelation(player).hasMaster()) {
            player.displayClientMessage(
                    Component.translatable("message.companion_contract.bauble.self_not_maid").withStyle(ChatFormatting.YELLOW),
                    true
            );
            return;
        }
        syncToViewer(player, player);
        NetworkHooks.openScreen(
                player,
                new SimpleMenuProvider(
                        (containerId, inv, p) -> new PlayerMaidBaubleMenu(containerId, inv, player),
                        Component.translatable("gui.companion_contract.maid_baubles.title", player.getDisplayName())
                ),
                buf -> AbstractPlayerMaidMenu.writeExtraData(buf, player)
        );
    }

    /**
     * Handles a master releasing an owned player maid or regular Touhou Little Maid from the Maid Roster book.
     */
    public static void handleMasterReleaseMaid(ServerPlayer master, UUID maidUuid, boolean isPlayerMaid) {
        MinecraftServer server = master.getServer();
        if (server == null) {
            return;
        }

        if (!isPlayerMaid) {
            releaseRegularTlmMaid(server, master, maidUuid);
            openMaidRoster(master, findHeldRoster(master));
            return;
        }

        PlayerMaidSavedData savedData = PlayerMaidSavedData.get(server);
        ServerPlayer onlineMaid = server.getPlayerList().getPlayer(maidUuid);

        if (onlineMaid != null) {
            MaidRelationData relation = getRelation(onlineMaid);
            if (!relation.isMaster(master)) {
                if (isSuperiorMaster(server, master.getUUID(), maidUuid)) {
                    String directMasterName = relation.masterName().isEmpty()
                            ? resolvePlayerName(server, savedData, relation.masterUuid().orElse(master.getUUID()), maidUuid)
                            : relation.masterName();
                    master.sendSystemMessage(Component.translatable(
                            "message.companion_contract.roster.cannot_release_subordinate",
                            onlineMaid.getDisplayName(),
                            directMasterName
                    ).withStyle(ChatFormatting.RED));
                } else {
                    master.sendSystemMessage(Component.translatable("message.companion_contract.roster.not_your_maid")
                            .withStyle(ChatFormatting.RED));
                }
                return;
            }

            returnBaublesToMaster(server, master.getUUID(), onlineMaid);
            clearMaster(onlineMaid);

            if (onlineMaid.getUUID().equals(master.getUUID())) {
                master.sendSystemMessage(Component.translatable(
                        "message.companion_contract.roster.released_self_contract"
                ).withStyle(ChatFormatting.AQUA));
            } else {
                master.sendSystemMessage(Component.translatable(
                        "message.companion_contract.roster.released_master",
                        onlineMaid.getDisplayName()
                ).withStyle(ChatFormatting.YELLOW));
                onlineMaid.sendSystemMessage(Component.translatable(
                        "message.companion_contract.roster.released_maid",
                        master.getDisplayName()
                ).withStyle(ChatFormatting.AQUA));
            }
        } else {
            PlayerMaidSavedData.MaidEntry saved = savedData.getMaid(maidUuid);
            if (saved == null) {
                master.sendSystemMessage(Component.translatable("message.companion_contract.roster.not_your_maid")
                        .withStyle(ChatFormatting.RED));
                return;
            }
            if (!saved.masterUuid().equals(master.getUUID())) {
                if (isSuperiorMaster(server, master.getUUID(), maidUuid)) {
                    String directMasterName = resolvePlayerName(server, savedData, saved.masterUuid(), maidUuid);
                    master.sendSystemMessage(Component.translatable(
                            "message.companion_contract.roster.cannot_release_subordinate",
                            saved.maidName(),
                            directMasterName
                    ).withStyle(ChatFormatting.RED));
                } else {
                    master.sendSystemMessage(Component.translatable("message.companion_contract.roster.not_your_maid")
                            .withStyle(ChatFormatting.RED));
                }
                return;
            }

            savedData.removeMaid(maidUuid);
            savedData.markOfflineRelease(maidUuid, master.getUUID());
            ModNetwork.sendToAllPlayers(new SyncMaidRelationPacket(-1, maidUuid, MaidRelationData.EMPTY));
            master.sendSystemMessage(Component.translatable(
                    "message.companion_contract.roster.released_offline_master",
                    saved.maidName()
            ).withStyle(ChatFormatting.YELLOW));
        }

        openMaidRoster(master, findHeldRoster(master));
    }

    private static void releaseRegularTlmMaid(MinecraftServer server, ServerPlayer master, UUID maidUuid) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(maidUuid);
            if (entity instanceof EntityMaid maid && maid.isAlive()) {
                if (!maid.isOwnedBy(master)) {
                    master.sendSystemMessage(Component.translatable("message.companion_contract.roster.not_your_maid")
                            .withStyle(ChatFormatting.RED));
                    return;
                }
                Component maidName = maid.getDisplayName().copy();
                maid.setTame(false);
                maid.setOwnerUUID(null);

                MaidWorldData worldData = MaidWorldData.get(server.overworld());
                if (worldData != null) {
                    worldData.removeInfo(maid);
                }
                master.getCapability(MaidNumCapabilityProvider.MAID_NUM_CAP).ifPresent(cap -> cap.min(1));

                master.sendSystemMessage(Component.translatable(
                        "message.companion_contract.roster.released_tlm_maid",
                        maidName
                ).withStyle(ChatFormatting.YELLOW));
                return;
            }
        }

        master.sendSystemMessage(Component.translatable("message.companion_contract.roster.tlm_maid_unloaded")
                .withStyle(ChatFormatting.RED));
    }

    /**
     * Opens an online player maid's inventory remotely when they wear MaidSpell's Ender Pocket bauble.
     */
    public static void handleOpenRemoteMaidInventory(ServerPlayer master, UUID maidUuid) {
        MinecraftServer server = master.getServer();
        if (server == null || master.getUUID().equals(maidUuid)) {
            return;
        }
        ServerPlayer maid = server.getPlayerList().getPlayer(maidUuid);
        if (maid == null || !maid.isAlive()) {
            master.displayClientMessage(
                    Component.translatable("message.companion_contract.ender_pocket.maid_offline").withStyle(ChatFormatting.RED),
                    true
            );
            return;
        }
        if (!isSuperiorMaster(master, maid)) {
            master.displayClientMessage(
                    Component.translatable("message.companion_contract.roster.not_your_maid").withStyle(ChatFormatting.RED),
                    true
            );
            return;
        }
        if (!canRemoteOpenInventory(master, maid)) {
            master.displayClientMessage(
                    Component.translatable("message.companion_contract.ender_pocket.not_equipped").withStyle(ChatFormatting.YELLOW),
                    true
            );
            return;
        }

        syncToViewer(maid, master);
        NetworkHooks.openScreen(
                master,
                new SimpleMenuProvider(
                        (containerId, masterInv, player) -> new PlayerMaidMenu(containerId, masterInv, maid),
                        Component.translatable("gui.companion_contract.maid_inventory.title", maid.getDisplayName())
                ),
                buf -> AbstractPlayerMaidMenu.writeExtraData(buf, maid)
        );
    }

    /**
     * Resolves an online {@link ServerPlayer} by entity ID, searching the master's level first
     * and falling back to all online players across dimensions.
     */
    @Nullable
    public static ServerPlayer resolveOnlineMaidByEntityId(ServerPlayer master, int maidEntityId) {
        Entity entity = master.level().getEntity(maidEntityId);
        if (entity instanceof ServerPlayer maid) {
            return maid;
        }
        MinecraftServer server = master.getServer();
        if (server != null) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (player.getId() == maidEntityId) {
                    return player;
                }
            }
        }
        return null;
    }

    /**
     * Validates ownership and switches an owned player maid's assigned task
     * (allowed for both superior masters and self-contracted players).
     */
    public static void handleSetMaidTask(ServerPlayer master, int maidEntityId, PlayerMaidTask task) {
        ServerPlayer maid = resolveOnlineMaidByEntityId(master, maidEntityId);
        if (maid == null || !maid.isAlive()) {
            return;
        }
        MaidRelationData current = getRelation(maid);
        if (!isSuperiorMaster(master, maid)) {
            return;
        }
        PlayerMaidTask targetTask = task == null ? PlayerMaidTask.IDLE : task;
        if (!targetTask.isAvailable()) {
            return;
        }
        if (current.task() == targetTask) {
            return;
        }

        PlayerMaidCapability.setRelation(maid, current.withTask(targetTask));
        if (targetTask != PlayerMaidTask.GUN_ATTACK) {
            TaCZCompat.stopAiming(maid);
        }
        syncToClients(maid);

        Component taskName = Component.translatable(targetTask.getTranslationKey());
        if (master.getUUID().equals(maid.getUUID())) {
            master.displayClientMessage(
                    Component.translatable("message.companion_contract.task.changed_self", taskName)
                            .withStyle(ChatFormatting.AQUA),
                    true
            );
        } else {
            master.displayClientMessage(
                    Component.translatable("message.companion_contract.task.changed_master", maid.getDisplayName(), taskName)
                            .withStyle(ChatFormatting.GREEN),
                    true
            );
            maid.displayClientMessage(
                    Component.translatable("message.companion_contract.task.changed_maid", master.getDisplayName(), taskName)
                            .withStyle(ChatFormatting.AQUA),
                    true
            );
        }
    }

    /**
     * Handles switching between the Main Backpack tab (0) and Baubles tab (1) for an owned player maid.
     */
    public static void handleSwitchMaidTab(ServerPlayer master, int maidEntityId, int tabIndex) {
        ServerPlayer maid = resolveOnlineMaidByEntityId(master, maidEntityId);
        if (maid == null || !maid.isAlive()) {
            return;
        }
        if (!isSuperiorMaster(master, maid)) {
            return;
        }
        if (master.getUUID().equals(maid.getUUID()) && tabIndex != SwitchMaidTabPacket.TAB_BAUBLES) {
            return;
        }
        boolean remoteAllowed = canRemoteOpenInventory(master, maid);
        if (!remoteAllowed && (maid.level() != master.level()
                || master.distanceToSqr(maid) > AbstractPlayerMaidMenu.MAX_INTERACT_DISTANCE_SQR)) {
            return;
        }

        syncToViewer(maid, master);

        if (tabIndex == SwitchMaidTabPacket.TAB_BAUBLES) {
            NetworkHooks.openScreen(
                    master,
                    new SimpleMenuProvider(
                            (containerId, masterInv, player) -> new PlayerMaidBaubleMenu(containerId, masterInv, maid),
                            Component.translatable("gui.companion_contract.maid_baubles.title", maid.getDisplayName())
                    ),
                    buf -> AbstractPlayerMaidMenu.writeExtraData(buf, maid)
            );
        } else {
            NetworkHooks.openScreen(
                    master,
                    new SimpleMenuProvider(
                            (containerId, masterInv, player) -> new PlayerMaidMenu(containerId, masterInv, maid),
                            Component.translatable("gui.companion_contract.maid_inventory.title", maid.getDisplayName())
                    ),
                    buf -> AbstractPlayerMaidMenu.writeExtraData(buf, maid)
            );
        }
    }

    /**
     * Synchronizes a logging-in player's capability with {@link PlayerMaidSavedData},
     * applying any pending offline activity range updates, queued bauble returns, and offline releases.
     */
    public static void syncIndexOnLogin(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            syncToClients(player);
            return;
        }

        PlayerMaidSavedData savedData = PlayerMaidSavedData.get(server);

        // 1. Deliver any baubles queued for this player while they were offline as a former master
        List<ItemStack> queuedReturns = savedData.pollReturnItems(player.getUUID());
        if (!queuedReturns.isEmpty()) {
            giveOrDropItems(player, queuedReturns);
            player.sendSystemMessage(Component.translatable(
                    "message.companion_contract.bauble.returned_on_login",
                    queuedReturns.size()
            ).withStyle(ChatFormatting.AQUA));
        }

        // 2. Process any pending offline release initiated by this player's former master
        UUID releasedByMaster = savedData.pollOfflineRelease(player.getUUID());
        MaidRelationData relation = getRelation(player);
        if (releasedByMaster != null && relation.isMaster(releasedByMaster)) {
            String formerMasterName = relation.masterName();
            returnBaublesToMaster(server, releasedByMaster, player);
            int preservedFav = CompanionCommonConfig.isKeepFavorabilityOnRelease()
                    ? relation.favorability()
                    : MaidRelationData.MIN_FAVORABILITY;
            PlayerMaidCapability.setRelation(player, MaidRelationData.EMPTY.withFavorability(preservedFav));
            savedData.removeMaid(player.getUUID());
            TaCZCompat.stopAiming(player);
            FavorabilityManager.applyAttributes(player);
            MaidSpellCompat.onRelationCleared(player);
            player.sendSystemMessage(Component.translatable(
                    "message.companion_contract.roster.released_maid",
                    formerMasterName
            ).withStyle(ChatFormatting.AQUA));
            syncAllRelationsToViewer(server, player);
            syncToClients(player);
            return;
        }

        PlayerMaidSavedData.MaidEntry saved = savedData.getMaid(player.getUUID());

        if (relation.hasMaster()) {
            UUID masterUuid = relation.masterUuid().get();
            if (saved != null && saved.pendingRangeUpdate() && saved.masterUuid().equals(masterUuid)) {
                relation = relation.withRangeAndSuffix(
                        saved.rangeMode(),
                        saved.rangeRadius(),
                        saved.anchorPos(),
                        saved.anchorDimension(),
                        saved.chatSuffix()
                ).withVoiceSettings(saved.voiceEnabled(), saved.soundPackId())
                        .withFriendlyFireProtected(saved.friendlyFireProtected());
                PlayerMaidCapability.setRelation(player, relation);
            }
            savedData.putMaid(
                    player.getUUID(),
                    masterUuid,
                    player.getGameProfile().getName(),
                    relation.rangeMode(),
                    relation.rangeRadius(),
                    relation.anchorPos(),
                    relation.anchorDimension(),
                    false,
                    relation.chatSuffix(),
                    relation.favorability(),
                    relation.voiceEnabled(),
                    relation.soundPackId(),
                    relation.friendlyFireProtected()
            );
        } else if (saved != null) {
            savedData.removeMaid(player.getUUID());
        }

        FavorabilityManager.applyAttributes(player);
        syncAllRelationsToViewer(server, player);
        syncToClients(player);
    }

    /**
     * Pushes the full hierarchy snapshot (offline entries from SavedData + all online players)
     * to a newly logged-in player so client-side multi-level superior checks work immediately.
     */
    private static void syncAllRelationsToViewer(MinecraftServer server, ServerPlayer viewer) {
        PlayerMaidSavedData savedData = PlayerMaidSavedData.get(server);
        for (PlayerMaidSavedData.MaidEntry saved : savedData.getAllEntries().values()) {
            if (server.getPlayerList().getPlayer(saved.maidUuid()) != null) {
                continue;
            }
            String masterName = resolvePlayerName(server, savedData, saved.masterUuid(), saved.maidUuid());
            MaidRelationData offlineRel = MaidRelationData.of(saved.masterUuid(), masterName)
                    .withRange(saved.rangeMode(), saved.rangeRadius(), saved.anchorPos(), saved.anchorDimension())
                    .withVoiceSettings(saved.voiceEnabled(), saved.soundPackId())
                    .withFriendlyFireProtected(saved.friendlyFireProtected());
            ModNetwork.sendToPlayer(viewer, new SyncMaidRelationPacket(-1, saved.maidUuid(), offlineRel));
        }
        for (ServerPlayer online : server.getPlayerList().getPlayers()) {
            if (online == viewer) {
                continue;
            }
            ModNetwork.sendToPlayer(
                    viewer,
                    new SyncMaidRelationPacket(online.getId(), online.getUUID(), getRelation(online))
            );
        }
    }

    public static void syncToClients(ServerPlayer target) {
        MaidRelationData relation = getRelation(target);
        ModNetwork.sendToAllPlayers(
                new SyncMaidRelationPacket(target.getId(), target.getUUID(), relation)
        );
        MaidSpellCompat.syncStateForPlayer(target);
    }

    public static void syncToViewer(ServerPlayer target, ServerPlayer viewer) {
        MaidRelationData relation = getRelation(target);
        ModNetwork.sendToPlayer(
                viewer,
                new SyncMaidRelationPacket(target.getId(), target.getUUID(), relation)
        );
        MaidSpellCompat.syncStateToViewer(target, viewer);
    }

    public static void setSelectedAnchor(ServerPlayer player, BlockPos pos, ResourceLocation dimension) {
        LAST_SELECTED_ANCHOR.put(player.getUUID(), new MaidRosterItem.SelectedAnchor(pos.immutable(), dimension));
    }

    /**
     * Collects ALL owned maids (player maids online/offline + regular Touhou Little Maid entities loaded/unloaded)
     * with live basic stats, and sends {@link OpenMaidRosterPacket} to the master's client.
     */
    public static void openMaidRoster(ServerPlayer master, @Nullable ItemStack rosterStack) {
        MinecraftServer server = master.getServer();
        if (server == null) {
            return;
        }

        PlayerMaidSavedData savedData = PlayerMaidSavedData.get(server);
        Map<UUID, MaidRosterEntry> playerEntryMap = new LinkedHashMap<>();

        // 1. Collect all direct + multi-level subordinate player maids via BFS (plus self if self-contracted)
        List<ManagedMaidInfo> managedMaids = collectManagedMaids(server, master.getUUID());
        for (ManagedMaidInfo info : managedMaids) {
            ServerPlayer onlineMaid = server.getPlayerList().getPlayer(info.maidUuid());
            if (onlineMaid != null) {
                MaidRelationData live = getRelation(onlineMaid);
                boolean isSelf = info.selfContract();
                double dist = isSelf ? 0.0D : (onlineMaid.level() == master.level()
                        ? master.distanceTo(onlineMaid)
                        : MaidRosterEntry.DISTANCE_OTHER_DIMENSION);
                playerEntryMap.put(info.maidUuid(), new MaidRosterEntry(
                        true,
                        isSelf,
                        onlineMaid.getUUID(),
                        onlineMaid.getGameProfile().getName(),
                        true,
                        !isSelf && enderPocketChecker.test(onlineMaid),
                        info.direct(),
                        info.direct() ? "" : info.directMasterName(),
                        onlineMaid.getHealth(),
                        onlineMaid.getMaxHealth(),
                        onlineMaid.getFoodData().getFoodLevel(),
                        dist,
                        live.rangeMode(),
                        live.rangeRadius(),
                        live.anchorPos(),
                        live.anchorDimension(),
                        live.chatSuffix(),
                        live.favorability(),
                        live.voiceEnabled(),
                        live.soundPackId(),
                        WishManager.getPendingWishCount(server, info.maidUuid()),
                        live.friendlyFireProtected()
                ));
            } else {
                PlayerMaidSavedData.MaidEntry saved = savedData.getMaid(info.maidUuid());
                if (saved != null) {
                    playerEntryMap.put(info.maidUuid(), new MaidRosterEntry(
                            true,
                            info.selfContract(),
                            saved.maidUuid(),
                            saved.maidName(),
                            false,
                            false,
                            info.direct(),
                            info.direct() ? "" : info.directMasterName(),
                            -1.0F,
                            -1.0F,
                            -1,
                            MaidRosterEntry.DISTANCE_UNKNOWN,
                            saved.rangeMode(),
                            saved.rangeRadius(),
                            saved.anchorPos(),
                            saved.anchorDimension(),
                            saved.chatSuffix(),
                            saved.favorability(),
                            saved.voiceEnabled(),
                            saved.soundPackId(),
                            WishManager.getPendingWishCount(server, saved.maidUuid()),
                            saved.friendlyFireProtected()
                    ));
                }
            }
        }

        // 2. Regular Touhou Little Maid entities: loaded across all dimensions + unloaded from MaidWorldData
        Map<UUID, MaidRosterEntry> tlmEntryMap = new LinkedHashMap<>();
        String masterDimStr = master.level().dimension().location().toString();

        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof EntityMaid maid && maid.isAlive() && maid.isOwnedBy(master)) {
                    String name = maid.getDisplayName().getString();
                    if (name == null || name.isBlank()) {
                        name = "Maid";
                    }
                    double dist = maid.level() == master.level()
                            ? master.distanceTo(maid)
                            : MaidRosterEntry.DISTANCE_OTHER_DIMENSION;
                    tlmEntryMap.put(maid.getUUID(), new MaidRosterEntry(
                            false,
                            false,
                            maid.getUUID(),
                            name,
                            true,
                            false,
                            true,
                            "",
                            maid.getHealth(),
                            maid.getMaxHealth(),
                            -1,
                            dist,
                            MaidRangeMode.NONE,
                            MaidRelationData.DEFAULT_RANGE_RADIUS,
                            MaidRelationData.DEFAULT_ANCHOR_POS,
                            MaidRelationData.DEFAULT_ANCHOR_DIMENSION,
                            "",
                            maid.getFavorability(),
                            true,
                            "",
                            0,
                            true
                    ));
                }
            }
        }

        MaidWorldData worldData = MaidWorldData.get(server.overworld());
        if (worldData != null) {
            List<MaidInfo> infos = worldData.getPlayerMaidInfos(master);
            if (infos != null) {
                for (MaidInfo info : infos) {
                    if (info == null || info.getEntityId() == null || tlmEntryMap.containsKey(info.getEntityId())) {
                        continue;
                    }
                    String name = (info.getName() != null && !info.getName().getString().isBlank())
                            ? info.getName().getString()
                            : "Maid";
                    double dist = MaidRosterEntry.DISTANCE_UNKNOWN;
                    if (info.getDimension() != null) {
                        if (info.getDimension().equals(masterDimStr)) {
                            if (info.getChunkPos() != null) {
                                dist = Math.sqrt(master.blockPosition().distSqr(info.getChunkPos()));
                            }
                        } else {
                            dist = MaidRosterEntry.DISTANCE_OTHER_DIMENSION;
                        }
                    }
                    tlmEntryMap.put(info.getEntityId(), new MaidRosterEntry(
                            false,
                            false,
                            info.getEntityId(),
                            name,
                            false,
                            false,
                            true,
                            "",
                            -1.0F,
                            -1.0F,
                            -1,
                            dist,
                            MaidRangeMode.NONE,
                            MaidRelationData.DEFAULT_RANGE_RADIUS,
                            MaidRelationData.DEFAULT_ANCHOR_POS,
                            MaidRelationData.DEFAULT_ANCHOR_DIMENSION,
                            "",
                            0,
                            true,
                            "",
                            0,
                            true
                    ));
                }
            }
        }

        int capTlmCount = master.getCapability(MaidNumCapabilityProvider.MAID_NUM_CAP)
                .map(MaidNumCapability::get)
                .orElse(0);
        int tlmMaidCount = Math.max(tlmEntryMap.size(), capTlmCount);

        // 3. Combine & sort: Self-contract first, then player maids (online first, direct before subordinate), then TLM maids (loaded first), then by name
        List<MaidRosterEntry> allEntries = new ArrayList<>(playerEntryMap.size() + tlmEntryMap.size());
        allEntries.addAll(playerEntryMap.values());
        allEntries.addAll(tlmEntryMap.values());
        allEntries.sort(Comparator
                .comparing(MaidRosterEntry::isSelfContract, Comparator.reverseOrder())
                .thenComparing(MaidRosterEntry::isPlayerMaid, Comparator.reverseOrder())
                .thenComparing(MaidRosterEntry::online, Comparator.reverseOrder())
                .thenComparing(MaidRosterEntry::canRelease, Comparator.reverseOrder())
                .thenComparing(MaidRosterEntry::maidName, String.CASE_INSENSITIVE_ORDER));

        MaidRosterItem.SelectedAnchor selected = rosterStack != null
                ? MaidRosterItem.readSelectedAnchor(rosterStack)
                : null;
        if (selected == null) {
            selected = LAST_SELECTED_ANCHOR.get(master.getUUID());
        }

        boolean hasSelectedPos = selected != null;
        BlockPos selectedPos = hasSelectedPos ? selected.pos() : master.blockPosition();
        ResourceLocation selectedDim = hasSelectedPos
                ? selected.dimension()
                : master.level().dimension().location();

        ModNetwork.sendToPlayer(
                master,
                new OpenMaidRosterPacket(
                        tlmMaidCount,
                        allEntries,
                        hasSelectedPos,
                        selectedPos,
                        selectedDim,
                        PlayerMaidVoiceManager.hasAvailableTtsSite()
                )
        );
    }

    /**
     * Validates and applies a range configuration update sent from {@link com.playermaid.client.gui.MaidRosterScreen}.
     */
    public static void handleUpdateMaidRange(ServerPlayer master, UpdateMaidRangePacket packet) {
        MinecraftServer server = master.getServer();
        if (server == null) {
            return;
        }

        UUID maidUuid = packet.maidUuid();
        MaidRangeMode mode = packet.rangeMode() == null ? MaidRangeMode.NONE : packet.rangeMode();
        int radius = MaidRelationData.clampRadius(packet.rangeRadius());
        BlockPos anchorPos = packet.anchorPos() == null
                ? MaidRelationData.DEFAULT_ANCHOR_POS
                : packet.anchorPos().immutable();
        ResourceLocation anchorDim = packet.anchorDimension() == null
                ? MaidRelationData.DEFAULT_ANCHOR_DIMENSION
                : packet.anchorDimension();
        String chatSuffix = MaidRelationData.sanitizeChatSuffix(packet.chatSuffix() == null ? "" : packet.chatSuffix());

        PlayerMaidSavedData savedData = PlayerMaidSavedData.get(server);
        ServerPlayer onlineMaid = server.getPlayerList().getPlayer(maidUuid);

        if (onlineMaid != null) {
            MaidRelationData current = getRelation(onlineMaid);
            if (!isSuperiorMaster(server, master.getUUID(), maidUuid) || !current.hasMaster()) {
                master.sendSystemMessage(Component.translatable("message.companion_contract.roster.not_your_maid")
                        .withStyle(ChatFormatting.RED));
                return;
            }

            MaidRelationData updated = current.withRangeAndSuffix(mode, radius, anchorPos, anchorDim, chatSuffix);
            PlayerMaidCapability.setRelation(onlineMaid, updated);
            LAST_TELEPORT_TICK.remove(onlineMaid.getUUID());
            syncToClients(onlineMaid);

            // Preserve the maid's actual direct master UUID (do NOT overwrite with superior master UUID)
            savedData.putMaid(
                    onlineMaid.getUUID(),
                    current.masterUuid().orElseThrow(),
                    onlineMaid.getGameProfile().getName(),
                    mode,
                    radius,
                    anchorPos,
                    anchorDim,
                    false,
                    chatSuffix,
                    updated.favorability(),
                    updated.voiceEnabled(),
                    updated.soundPackId(),
                    updated.friendlyFireProtected()
            );

            master.sendSystemMessage(Component.translatable(
                    "message.companion_contract.roster.range_updated",
                    onlineMaid.getDisplayName(),
                    Component.translatable(mode.getTranslationKey())
            ).withStyle(ChatFormatting.GREEN));
        } else {
            PlayerMaidSavedData.MaidEntry saved = savedData.getMaid(maidUuid);
            if (saved == null || !isSuperiorMaster(server, master.getUUID(), maidUuid)) {
                master.sendSystemMessage(Component.translatable("message.companion_contract.roster.not_your_maid")
                        .withStyle(ChatFormatting.RED));
                return;
            }

            savedData.putEntry(saved.withRange(mode, radius, anchorPos, anchorDim, chatSuffix, true));
            master.sendSystemMessage(Component.translatable(
                    "message.companion_contract.roster.range_updated_offline",
                    saved.maidName(),
                    Component.translatable(mode.getTranslationKey())
            ).withStyle(ChatFormatting.GREEN));
        }

        // Refresh the open roster UI with updated values
        openMaidRoster(master, findHeldRoster(master));
    }

    /**
     * Updates a player maid's voice toggle and selected Touhou Little Maid sound pack.
     * Permitted for direct/superior masters (including offline maids via SavedData) and Water Mirror self-contracted players.
     */
    public static void updateVoiceSettings(
            MinecraftServer server,
            ServerPlayer operator,
            UUID maidUuid,
            boolean voiceEnabled,
            String rawSoundPackId
    ) {
        if (server == null || operator == null || maidUuid == null) {
            return;
        }
        String soundPackId = MaidRelationData.sanitizeSoundPackId(rawSoundPackId);
        if (!isSuperiorMaster(server, operator.getUUID(), maidUuid)) {
            return;
        }

        PlayerMaidSavedData savedData = PlayerMaidSavedData.get(server);
        ServerPlayer onlineMaid = server.getPlayerList().getPlayer(maidUuid);

        if (onlineMaid != null) {
            MaidRelationData current = getRelation(onlineMaid);
            if (!current.hasMaster()) {
                return;
            }
            MaidRelationData updated = current.withVoiceSettings(voiceEnabled, soundPackId);
            PlayerMaidCapability.setRelation(onlineMaid, updated);
            savedData.putMaid(
                    onlineMaid.getUUID(),
                    current.masterUuid().orElseThrow(),
                    onlineMaid.getGameProfile().getName(),
                    updated.rangeMode(),
                    updated.rangeRadius(),
                    updated.anchorPos(),
                    updated.anchorDimension(),
                    false,
                    updated.chatSuffix(),
                    updated.favorability(),
                    updated.voiceEnabled(),
                    updated.soundPackId(),
                    updated.friendlyFireProtected()
            );
            syncToClients(onlineMaid);
        } else {
            PlayerMaidSavedData.MaidEntry saved = savedData.getMaid(maidUuid);
            if (saved == null) {
                return;
            }
            savedData.updateVoiceSettings(maidUuid, voiceEnabled, soundPackId, true);
        }
    }

    /**
     * Toggles bidirectional master-maid friendly fire protection for a player maid (excluding self-contract).
     * Persists to both online capability and {@link PlayerMaidSavedData}, syncs clients, and refreshes the roster.
     */
    public static void handleUpdateMaidFriendlyFire(
            ServerPlayer master,
            UUID maidUuid,
            boolean friendlyFireProtected
    ) {
        MinecraftServer server = master.getServer();
        if (server == null || maidUuid == null) {
            return;
        }
        if (maidUuid.equals(master.getUUID()) || !isSuperiorMaster(server, master.getUUID(), maidUuid)) {
            master.sendSystemMessage(Component.translatable("message.companion_contract.roster.not_your_maid")
                    .withStyle(ChatFormatting.RED));
            return;
        }

        PlayerMaidSavedData savedData = PlayerMaidSavedData.get(server);
        ServerPlayer onlineMaid = server.getPlayerList().getPlayer(maidUuid);
        if (onlineMaid != null) {
            MaidRelationData current = getRelation(onlineMaid);
            if (!current.hasMaster() || current.isSelfContract(onlineMaid)) {
                master.sendSystemMessage(Component.translatable("message.companion_contract.roster.not_your_maid")
                        .withStyle(ChatFormatting.RED));
                return;
            }
            MaidRelationData updated = current.withFriendlyFireProtected(friendlyFireProtected);
            PlayerMaidCapability.setRelation(onlineMaid, updated);
            savedData.putMaid(
                    onlineMaid.getUUID(),
                    current.masterUuid().orElseThrow(),
                    onlineMaid.getGameProfile().getName(),
                    updated.rangeMode(),
                    updated.rangeRadius(),
                    updated.anchorPos(),
                    updated.anchorDimension(),
                    false,
                    updated.chatSuffix(),
                    updated.favorability(),
                    updated.voiceEnabled(),
                    updated.soundPackId(),
                    updated.friendlyFireProtected()
            );
            syncToClients(onlineMaid);
        } else {
            PlayerMaidSavedData.MaidEntry saved = savedData.getMaid(maidUuid);
            if (saved == null || saved.maidUuid().equals(saved.masterUuid())) {
                master.sendSystemMessage(Component.translatable("message.companion_contract.roster.not_your_maid")
                        .withStyle(ChatFormatting.RED));
                return;
            }
            savedData.updateFriendlyFireProtected(maidUuid, friendlyFireProtected, true);
        }

        openMaidRoster(master, findHeldRoster(master));
    }

    @Nullable
    public static ItemStack findHeldRoster(ServerPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (main.is(ModItems.MAID_ROSTER.get())) {
            return main;
        }
        ItemStack off = player.getOffhandItem();
        if (off.is(ModItems.MAID_ROSTER.get())) {
            return off;
        }
        return null;
    }

    /**
     * Periodically checks online player maids and pulls back any maid exceeding their configured activity range.
     */
    public static void enforceActivityRanges(MinecraftServer server) {
        long currentTick = server.getTickCount();
        for (ServerPlayer maid : server.getPlayerList().getPlayers()) {
            if (!maid.isAlive() || maid.isSpectator()) {
                continue;
            }

            MaidRelationData relation = getRelation(maid);
            if (!relation.hasMaster() || relation.rangeMode() == MaidRangeMode.NONE) {
                continue;
            }

            Long lastTick = LAST_TELEPORT_TICK.get(maid.getUUID());
            if (lastTick != null && currentTick - lastTick < RANGE_TELEPORT_COOLDOWN_TICKS) {
                continue;
            }

            int radius = MaidRelationData.clampRadius(relation.rangeRadius());
            double maxDistSqr = (double) radius * (double) radius;

            if (relation.rangeMode() == MaidRangeMode.FOLLOW_MASTER) {
                if (relation.isSelfContract(maid)) {
                    continue;
                }
                UUID masterUuid = relation.masterUuid().orElse(null);
                if (masterUuid == null) {
                    continue;
                }
                ServerPlayer master = server.getPlayerList().getPlayer(masterUuid);
                if (master == null || !master.isAlive()) {
                    continue;
                }

                ServerLevel masterLevel = master.serverLevel();
                boolean outOfRange = maid.level() != masterLevel || maid.distanceToSqr(master) > maxDistSqr;
                if (outOfRange) {
                    maid.stopRiding();
                    maid.teleportTo(
                            masterLevel,
                            master.getX(),
                            master.getY(),
                            master.getZ(),
                            maid.getYRot(),
                            maid.getXRot()
                    );
                    maid.fallDistance = 0.0F;
                    LAST_TELEPORT_TICK.put(maid.getUUID(), currentTick);
                    maid.displayClientMessage(
                            Component.translatable("message.companion_contract.range.teleported_master")
                                    .withStyle(ChatFormatting.YELLOW),
                            true
                    );
                }
            } else if (relation.rangeMode() == MaidRangeMode.FIXED_POS) {
                ResourceKey<Level> targetKey = ResourceKey.create(Registries.DIMENSION, relation.anchorDimension());
                ServerLevel targetLevel = server.getLevel(targetKey);
                if (targetLevel == null) {
                    continue;
                }

                BlockPos anchor = relation.anchorPos();
                double centerX = anchor.getX() + 0.5D;
                double centerY = anchor.getY() + 0.5D;
                double centerZ = anchor.getZ() + 0.5D;

                boolean outOfRange = maid.level() != targetLevel
                        || maid.distanceToSqr(centerX, centerY, centerZ) > maxDistSqr;
                if (outOfRange) {
                    maid.stopRiding();
                    maid.teleportTo(
                            targetLevel,
                            anchor.getX() + 0.5D,
                            anchor.getY() + 1.0D,
                            anchor.getZ() + 0.5D,
                            maid.getYRot(),
                            maid.getXRot()
                    );
                    maid.fallDistance = 0.0F;
                    LAST_TELEPORT_TICK.put(maid.getUUID(), currentTick);
                    maid.displayClientMessage(
                            Component.translatable("message.companion_contract.range.teleported_fixed")
                                    .withStyle(ChatFormatting.YELLOW),
                            true
                    );
                }
            }
        }
    }

    /**
     * Returns true if making {@code candidateMaid} a maid of {@code candidateMaster}
     * would create a cycle (e.g. A is B's maid and B tries to become A's maid, or a longer chain).
     */
    public static boolean wouldCreateCycle(ServerPlayer candidateMaster, ServerPlayer candidateMaid) {
        UUID maidUuid = candidateMaid.getUUID();
        if (candidateMaster.getUUID().equals(maidUuid)) {
            return true;
        }

        MinecraftServer server = candidateMaster.getServer();
        PlayerMaidSavedData savedData = server != null ? PlayerMaidSavedData.get(server) : null;
        Set<UUID> visited = new HashSet<>();
        visited.add(candidateMaster.getUUID());

        UUID currentNode = candidateMaster.getUUID();
        Optional<UUID> currentMasterUuid = getRelation(candidateMaster).masterUuid();
        while (currentMasterUuid.isPresent()) {
            UUID nextUuid = currentMasterUuid.get();
            if (nextUuid.equals(maidUuid)) {
                return true;
            }
            if (nextUuid.equals(currentNode) || !visited.add(nextUuid)) {
                break;
            }
            if (server == null) {
                break;
            }
            currentNode = nextUuid;
            ServerPlayer nextPlayer = server.getPlayerList().getPlayer(nextUuid);
            if (nextPlayer != null) {
                currentMasterUuid = getRelation(nextPlayer).masterUuid();
            } else if (savedData != null) {
                PlayerMaidSavedData.MaidEntry savedEntry = savedData.getMaid(nextUuid);
                currentMasterUuid = savedEntry != null ? Optional.of(savedEntry.masterUuid()) : Optional.empty();
            } else {
                break;
            }
        }
        return false;
    }

    /**
     * Handles initiating a cake contract request from {@code master} to {@code maid}.
     */
    public static void initiateCakeContract(ServerPlayer master, ServerPlayer maid) {
        if (master.getUUID().equals(maid.getUUID())) {
            master.sendSystemMessage(Component.translatable("message.companion_contract.error.self")
                    .withStyle(ChatFormatting.RED));
            return;
        }

        MaidRelationData existing = getRelation(maid);
        if (existing.isMaster(master)) {
            master.sendSystemMessage(Component.translatable("message.companion_contract.error.already_your_maid",
                    maid.getDisplayName()).withStyle(ChatFormatting.YELLOW));
            return;
        }
        if (existing.hasMaster()) {
            master.sendSystemMessage(Component.translatable("message.companion_contract.cake.already_has_master",
                    maid.getDisplayName(), existing.masterName()).withStyle(ChatFormatting.RED));
            return;
        }

        if (wouldCreateCycle(master, maid)) {
            master.sendSystemMessage(Component.translatable("message.companion_contract.error.cycle",
                    maid.getDisplayName()).withStyle(ChatFormatting.RED));
            return;
        }

        long now = System.currentTimeMillis();
        pruneExpired(now);

        PendingRequest active = PENDING_REQUESTS.get(maid.getUUID());
        if (active != null && !active.isExpired(now)) {
            if (active.masterUuid().equals(master.getUUID())) {
                master.sendSystemMessage(Component.translatable("message.companion_contract.cake.request_already_sent",
                        maid.getDisplayName()).withStyle(ChatFormatting.YELLOW));
            } else {
                master.sendSystemMessage(Component.translatable("message.companion_contract.cake.target_busy",
                        maid.getDisplayName()).withStyle(ChatFormatting.YELLOW));
            }
            return;
        }

        String masterName = master.getGameProfile().getName();
        PendingRequest request = new PendingRequest(
                master.getUUID(),
                masterName,
                maid.getUUID(),
                now + REQUEST_TIMEOUT_MS
        );
        PENDING_REQUESTS.put(maid.getUUID(), request);

        ModNetwork.sendToPlayer(
                maid,
                new OpenContractRequestPacket(master.getUUID(), masterName, REQUEST_TIMEOUT_SECONDS)
        );

        master.sendSystemMessage(Component.translatable("message.companion_contract.cake.request_sent",
                maid.getDisplayName()).withStyle(ChatFormatting.GREEN));
    }

    /**
     * Handles the target player's accept/decline response to a cake contract request.
     */
    public static void handleContractResponse(ServerPlayer maid, UUID masterUuid, boolean accepted) {
        long now = System.currentTimeMillis();
        PendingRequest request = PENDING_REQUESTS.get(maid.getUUID());

        if (request == null || !request.masterUuid().equals(masterUuid)) {
            if (accepted) {
                maid.sendSystemMessage(Component.translatable("message.companion_contract.cake.request_expired")
                        .withStyle(ChatFormatting.RED));
            }
            return;
        }

        PENDING_REQUESTS.remove(maid.getUUID());

        MinecraftServer server = maid.getServer();
        ServerPlayer master = server != null ? server.getPlayerList().getPlayer(masterUuid) : null;

        if (request.isExpired(now)) {
            if (accepted) {
                maid.sendSystemMessage(Component.translatable("message.companion_contract.cake.request_expired")
                        .withStyle(ChatFormatting.RED));
            }
            if (master != null) {
                master.sendSystemMessage(Component.translatable("message.companion_contract.cake.request_timed_out",
                        maid.getDisplayName()).withStyle(ChatFormatting.GRAY));
            }
            return;
        }

        if (!accepted) {
            maid.sendSystemMessage(Component.translatable("message.companion_contract.cake.declined_self",
                    request.masterName()).withStyle(ChatFormatting.YELLOW));
            if (master != null) {
                master.sendSystemMessage(Component.translatable("message.companion_contract.cake.declined_master",
                        maid.getDisplayName()).withStyle(ChatFormatting.RED));
            }
            return;
        }

        if (master == null) {
            maid.sendSystemMessage(Component.translatable("message.companion_contract.cake.master_offline",
                    request.masterName()).withStyle(ChatFormatting.RED));
            return;
        }

        // Re-validate state at acceptance time
        if (master.getUUID().equals(maid.getUUID())) {
            return;
        }
        MaidRelationData existing = getRelation(maid);
        if (existing.hasMaster()) {
            maid.sendSystemMessage(Component.translatable("message.companion_contract.cake.already_has_master_self")
                    .withStyle(ChatFormatting.RED));
            master.sendSystemMessage(Component.translatable("message.companion_contract.cake.already_has_master",
                    maid.getDisplayName(), existing.masterName()).withStyle(ChatFormatting.RED));
            return;
        }
        if (wouldCreateCycle(master, maid)) {
            maid.sendSystemMessage(Component.translatable("message.companion_contract.error.cycle_generic")
                    .withStyle(ChatFormatting.RED));
            master.sendSystemMessage(Component.translatable("message.companion_contract.error.cycle",
                    maid.getDisplayName()).withStyle(ChatFormatting.RED));
            return;
        }

        if (!master.isCreative() && !consumeOneCake(master)) {
            maid.sendSystemMessage(Component.translatable("message.companion_contract.cake.master_no_cake",
                    master.getDisplayName()).withStyle(ChatFormatting.RED));
            master.sendSystemMessage(Component.translatable("message.companion_contract.cake.no_cake_self")
                    .withStyle(ChatFormatting.RED));
            return;
        }

        setMaster(maid, master);

        master.sendSystemMessage(Component.translatable("message.companion_contract.cake.accepted_master",
                maid.getDisplayName()).withStyle(ChatFormatting.GREEN));
        maid.sendSystemMessage(Component.translatable("message.companion_contract.cake.accepted_maid",
                master.getDisplayName()).withStyle(ChatFormatting.GREEN));
    }

    /**
     * Handles forced contract usage by {@code master} on {@code maid}.
     */
    public static void applyForcedContract(ServerPlayer master, ServerPlayer maid, ItemStack contractStack) {
        if (master.getUUID().equals(maid.getUUID())) {
            master.sendSystemMessage(Component.translatable("message.companion_contract.error.self")
                    .withStyle(ChatFormatting.RED));
            return;
        }

        MaidRelationData previous = getRelation(maid);
        if (previous.isMaster(master)) {
            master.sendSystemMessage(Component.translatable("message.companion_contract.error.already_your_maid",
                    maid.getDisplayName()).withStyle(ChatFormatting.YELLOW));
            return;
        }

        if (wouldCreateCycle(master, maid)) {
            master.sendSystemMessage(Component.translatable("message.companion_contract.error.cycle",
                    maid.getDisplayName()).withStyle(ChatFormatting.RED));
            return;
        }

        // Cancel any pending cake request for this maid
        PENDING_REQUESTS.remove(maid.getUUID());

        Optional<UUID> oldMasterUuid = previous.masterUuid();

        if (!master.isCreative()) {
            contractStack.shrink(1);
        }

        // Return existing baubles to the previous direct master if stealing from someone else
        if (oldMasterUuid.isPresent() && !oldMasterUuid.get().equals(master.getUUID())) {
            MinecraftServer server = master.getServer();
            if (server != null) {
                returnBaublesToMaster(server, oldMasterUuid.get(), maid);
            }
        }

        setMaster(maid, master);

        // Notify previous master if online, different from new master, and not self-contract
        if (oldMasterUuid.isPresent()
                && !oldMasterUuid.get().equals(master.getUUID())
                && !oldMasterUuid.get().equals(maid.getUUID())) {
            MinecraftServer server = master.getServer();
            if (server != null) {
                ServerPlayer oldMaster = server.getPlayerList().getPlayer(oldMasterUuid.get());
                if (oldMaster != null) {
                    oldMaster.sendSystemMessage(Component.translatable("message.companion_contract.forced.stolen_old_master",
                            maid.getDisplayName(), master.getDisplayName()).withStyle(ChatFormatting.RED));
                }
            }
        }

        master.sendSystemMessage(Component.translatable("message.companion_contract.forced.success_master",
                maid.getDisplayName()).withStyle(ChatFormatting.LIGHT_PURPLE));
        maid.sendSystemMessage(Component.translatable("message.companion_contract.forced.success_maid",
                master.getDisplayName()).withStyle(ChatFormatting.LIGHT_PURPLE));
    }

    /**
     * Handles release contract usage by {@code maid}.
     * Returns true if a contract existed and was released.
     */
    public static boolean applyReleaseContract(ServerPlayer maid, ItemStack contractStack) {
        MaidRelationData relation = getRelation(maid);
        if (!relation.hasMaster()) {
            maid.sendSystemMessage(Component.translatable("message.companion_contract.release.not_a_maid")
                    .withStyle(ChatFormatting.YELLOW));
            return false;
        }

        UUID oldMasterUuid = relation.masterUuid().orElseThrow();
        String oldMasterName = relation.masterName();

        if (!maid.isCreative()) {
            contractStack.shrink(1);
        }

        MinecraftServer server = maid.getServer();
        if (server != null) {
            returnBaublesToMaster(server, oldMasterUuid, maid);
        }

        clearMaster(maid);

        if (oldMasterUuid.equals(maid.getUUID())) {
            maid.sendSystemMessage(Component.translatable("message.companion_contract.release.success_self_contract")
                    .withStyle(ChatFormatting.AQUA));
        } else {
            maid.sendSystemMessage(Component.translatable("message.companion_contract.release.success_maid",
                    oldMasterName).withStyle(ChatFormatting.AQUA));

            if (server != null) {
                ServerPlayer oldMaster = server.getPlayerList().getPlayer(oldMasterUuid);
                if (oldMaster != null) {
                    oldMaster.sendSystemMessage(Component.translatable("message.companion_contract.release.success_master",
                            maid.getDisplayName()).withStyle(ChatFormatting.YELLOW));
                }
            }
        }
        return true;
    }

    private static boolean consumeOneCake(ServerPlayer player) {
        ItemStack mainHand = player.getItemInHand(InteractionHand.MAIN_HAND);
        if (mainHand.is(Items.CAKE) && !mainHand.isEmpty()) {
            mainHand.shrink(1);
            return true;
        }
        ItemStack offHand = player.getItemInHand(InteractionHand.OFF_HAND);
        if (offHand.is(Items.CAKE) && !offHand.isEmpty()) {
            offHand.shrink(1);
            return true;
        }
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.is(Items.CAKE) && !stack.isEmpty()) {
                stack.shrink(1);
                inv.setChanged();
                return true;
            }
        }
        return false;
    }

    public static void clearStateForPlayer(UUID playerUuid) {
        PENDING_REQUESTS.remove(playerUuid);
        PENDING_REQUESTS.values().removeIf(req -> req.masterUuid().equals(playerUuid));
        LAST_TELEPORT_TICK.remove(playerUuid);
        LAST_SELECTED_ANCHOR.remove(playerUuid);
    }

    public static void clearAllRuntimeState() {
        PENDING_REQUESTS.clear();
        LAST_TELEPORT_TICK.clear();
        LAST_SELECTED_ANCHOR.clear();
    }

    private static void pruneExpired(long nowMs) {
        Iterator<Map.Entry<UUID, PendingRequest>> it = PENDING_REQUESTS.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue().isExpired(nowMs)) {
                it.remove();
            }
        }
    }
}
