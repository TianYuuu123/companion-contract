package com.playermaid.data;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Independent world-level SavedData for player maid Teatime Diaries.
 * Stored in overworld DimensionDataStorage under {@code companion_contract_diaries}
 * so it never bloats entity sync packets and remains readable even when a maid is offline.
 */
public class PlayerMaidDiarySavedData extends SavedData {

    private static final String DATA_NAME = "companion_contract_diaries";
    public static final int MAX_NON_STARRED_ENTRIES = 30;
    public static final int MAX_STARRED_ENTRIES = 30;
    private static final int MAX_MAP_KEYS = 32;
    private static final int MAX_BOSS_NAMES = 16;

    private final Map<UUID, DiaryProfile> profiles = new HashMap<>();
    private long nextEntryId = 1L;

    public static String encodeComponent(@Nullable Component comp) {
        if (comp == null) {
            return "";
        }
        if (comp.getContents() instanceof TranslatableContents tc
                && tc.getArgs().length == 0
                && comp.getSiblings().isEmpty()) {
            return "tk:" + tc.getKey();
        }
        return comp.getString();
    }

    public static Component decodeComponent(@Nullable String encoded) {
        if (encoded == null || encoded.isEmpty()) {
            return Component.empty();
        }
        if (encoded.startsWith("tk:")) {
            return Component.translatable(encoded.substring(3));
        }
        return Component.literal(encoded);
    }

    public static String decodePlainText(@Nullable String encoded) {
        return decodeComponent(encoded).getString();
    }

    public record DiaryEntry(
            long id,
            long gameDay,
            String weatherKey,
            String dimensionKey,
            String biomeName,
            int favLevel,
            boolean selfContract,
            boolean aiGenerated,
            boolean starred,
            String content,
            String peekLine
    ) {
        public DiaryEntry {
            weatherKey = weatherKey == null ? "other" : weatherKey;
            dimensionKey = dimensionKey == null ? "minecraft:overworld" : dimensionKey;
            biomeName = biomeName == null ? "" : biomeName;
            favLevel = Math.clamp(favLevel, 0, 3);
            content = content == null ? "" : content;
            peekLine = peekLine == null ? "" : peekLine;
        }

        public DiaryEntry withStarred(boolean newStarred) {
            return new DiaryEntry(id, gameDay, weatherKey, dimensionKey, biomeName, favLevel,
                    selfContract, aiGenerated, newStarred, content, peekLine);
        }

        public DiaryEntry withAiContent(String newContent, String newPeekLine) {
            return new DiaryEntry(id, gameDay, weatherKey, dimensionKey, biomeName, favLevel,
                    selfContract, true, starred, newContent, newPeekLine);
        }

        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putLong("Id", id);
            tag.putLong("GameDay", gameDay);
            tag.putString("WeatherKey", weatherKey);
            tag.putString("DimensionKey", dimensionKey);
            tag.putString("BiomeName", biomeName);
            tag.putInt("FavLevel", favLevel);
            tag.putBoolean("SelfContract", selfContract);
            tag.putBoolean("AiGenerated", aiGenerated);
            tag.putBoolean("Starred", starred);
            tag.putString("Content", content);
            tag.putString("PeekLine", peekLine);
            return tag;
        }

        public static DiaryEntry fromTag(CompoundTag tag) {
            return new DiaryEntry(
                    tag.getLong("Id"),
                    tag.getLong("GameDay"),
                    tag.getString("WeatherKey"),
                    tag.getString("DimensionKey"),
                    tag.getString("BiomeName"),
                    tag.getInt("FavLevel"),
                    tag.getBoolean("SelfContract"),
                    tag.getBoolean("AiGenerated"),
                    tag.getBoolean("Starred"),
                    tag.getString("Content"),
                    tag.getString("PeekLine")
            );
        }
    }

    public static final class DailyActivityLog {
        public long dayNumber = -1L;
        public boolean recordedActive = false;

        // Environment samples (every 200 ticks)
        public int clearSamples = 0;
        public int rainSamples = 0;
        public int thunderSamples = 0;
        public final Map<String, Integer> dimensionSamples = new LinkedHashMap<>();
        public final Map<String, Integer> biomeSamples = new LinkedHashMap<>();
        public int awayFromMasterSamples = 0;
        public int nearMasterSamples = 0;

        // Milestones & major events
        public boolean firstContractToday = false;
        public boolean firstSelfContractToday = false;
        public int favorabilityLevelUpTo = 0;
        public int dreamCatReviveCount = 0;
        public int deathCount = 0;
        public String lastDeathCause = "";
        public final List<String> bossesDefeated = new ArrayList<>();

        // Combat & work tasks
        public int meleeKills = 0;
        public int rangedKills = 0;
        public int taczKills = 0;
        public final Map<String, Integer> killedMobs = new LinkedHashMap<>();
        public int farmActions = 0;
        public int fishActions = 0;
        public int ranchActions = 0;
        public int utilityActions = 0;
        public int feedMasterCount = 0;
        public final Map<String, Integer> fedFoods = new LinkedHashMap<>();

        // Mining blocks & precious ores
        public int blocksMinedTotal = 0;
        public final Map<String, Integer> minedBlocks = new LinkedHashMap<>();
        public final Map<String, Integer> preciousOresMined = new LinkedHashMap<>();

        // Rare items obtained
        public int bestRareTier = 0;
        public String bestRareItemName = "";
        public int bestRareItemCount = 0;
        public final Set<String> rareCategoriesSeen = new LinkedHashSet<>();

        // Master-maid interactions & daily life
        public String masterFedFood = "";
        public int boardWinCount = 0;
        public int boardLoseCount = 0;
        public int boardDrawCount = 0;
        public String lastBoardGameName = "";
        public boolean rodeBroomToday = false;
        public boolean wasMutedToday = false;
        public int emojiSentCount = 0;
        public boolean sleptInMaidBed = false;
        public int wishFulfilledCount = 0;
        public String lastFulfilledWish = "";
        public int wishExpiredCount = 0;

        public void resetForDay(long newDay) {
            dayNumber = newDay;
            recordedActive = false;
            clearSamples = 0;
            rainSamples = 0;
            thunderSamples = 0;
            dimensionSamples.clear();
            biomeSamples.clear();
            awayFromMasterSamples = 0;
            nearMasterSamples = 0;
            firstContractToday = false;
            firstSelfContractToday = false;
            favorabilityLevelUpTo = 0;
            dreamCatReviveCount = 0;
            deathCount = 0;
            lastDeathCause = "";
            bossesDefeated.clear();
            meleeKills = 0;
            rangedKills = 0;
            taczKills = 0;
            killedMobs.clear();
            farmActions = 0;
            fishActions = 0;
            ranchActions = 0;
            utilityActions = 0;
            feedMasterCount = 0;
            fedFoods.clear();
            blocksMinedTotal = 0;
            minedBlocks.clear();
            preciousOresMined.clear();
            bestRareTier = 0;
            bestRareItemName = "";
            bestRareItemCount = 0;
            rareCategoriesSeen.clear();
            masterFedFood = "";
            boardWinCount = 0;
            boardLoseCount = 0;
            boardDrawCount = 0;
            lastBoardGameName = "";
            rodeBroomToday = false;
            wasMutedToday = false;
            emojiSentCount = 0;
            sleptInMaidBed = false;
            wishFulfilledCount = 0;
            lastFulfilledWish = "";
            wishExpiredCount = 0;
        }

        public DailyActivityLog copy() {
            return fromTag(this.toTag());
        }

        public static void incrementCapped(Map<String, Integer> map, String key, int delta) {
            if (key == null || key.isEmpty() || delta <= 0) {
                return;
            }
            if (map.containsKey(key)) {
                map.put(key, map.get(key) + delta);
            } else if (map.size() < MAX_MAP_KEYS) {
                map.put(key, delta);
            }
        }

        public void addBossDefeated(String bossName) {
            if (bossName != null && !bossName.isEmpty() && bossesDefeated.size() < MAX_BOSS_NAMES) {
                bossesDefeated.add(bossName);
            }
        }

        public void recordRareItem(int tier, String itemKey, String encodedName, int count) {
            if (tier <= 0 || count <= 0 || encodedName == null || encodedName.isEmpty()) {
                return;
            }
            if (rareCategoriesSeen.size() < MAX_MAP_KEYS) {
                rareCategoriesSeen.add(itemKey);
            }
            if (tier > bestRareTier) {
                bestRareTier = tier;
                bestRareItemName = encodedName;
                bestRareItemCount = count;
            } else if (tier == bestRareTier) {
                if (encodedName.equals(bestRareItemName)) {
                    bestRareItemCount += count;
                } else if (count > bestRareItemCount) {
                    bestRareItemName = encodedName;
                    bestRareItemCount = count;
                }
            }
        }

        public int totalKills() {
            return meleeKills + rangedKills + taczKills;
        }

        public int totalWorkActions() {
            return farmActions + fishActions + ranchActions + utilityActions + feedMasterCount;
        }

        public String dominantDimension() {
            return topMapKey(dimensionSamples, "minecraft:overworld");
        }

        public String dominantBiome() {
            return topMapKey(biomeSamples, "");
        }

        public String dominantWeatherKey() {
            String dim = dominantDimension();
            if ("minecraft:the_nether".equals(dim)) {
                return "nether";
            }
            if ("minecraft:the_end".equals(dim)) {
                return "end";
            }
            if (!"minecraft:overworld".equals(dim)) {
                return "other";
            }
            int total = clearSamples + rainSamples + thunderSamples;
            if (total == 0) {
                return "other";
            }
            if (thunderSamples >= 2 && thunderSamples * 4 >= total) {
                return "thunder";
            }
            if (rainSamples + thunderSamples >= clearSamples && (rainSamples + thunderSamples) > 0) {
                return thunderSamples > rainSamples ? "thunder" : "rain";
            }
            return "clear";
        }

        public boolean wasLongAwayFromMaster() {
            return awayFromMasterSamples >= 6 && awayFromMasterSamples > nearMasterSamples * 2;
        }

        @Nullable
        public static Map.Entry<String, Integer> topMapEntry(Map<String, Integer> map) {
            return map.entrySet().stream()
                    .max(Comparator.comparingInt(Map.Entry::getValue))
                    .orElse(null);
        }

        public static String topMapKey(Map<String, Integer> map, String fallback) {
            Map.Entry<String, Integer> top = topMapEntry(map);
            return top != null ? top.getKey() : fallback;
        }

        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putLong("DayNumber", dayNumber);
            tag.putBoolean("RecordedActive", recordedActive);
            tag.putInt("ClearSamples", clearSamples);
            tag.putInt("RainSamples", rainSamples);
            tag.putInt("ThunderSamples", thunderSamples);
            tag.put("DimensionSamples", writeIntMap(dimensionSamples));
            tag.put("BiomeSamples", writeIntMap(biomeSamples));
            tag.putInt("AwaySamples", awayFromMasterSamples);
            tag.putInt("NearSamples", nearMasterSamples);

            tag.putBoolean("FirstContract", firstContractToday);
            tag.putBoolean("FirstSelfContract", firstSelfContractToday);
            tag.putInt("FavLevelUpTo", favorabilityLevelUpTo);
            tag.putInt("DreamCatRevives", dreamCatReviveCount);
            tag.putInt("DeathCount", deathCount);
            tag.putString("LastDeathCause", lastDeathCause);
            tag.put("Bosses", writeStringList(bossesDefeated));

            tag.putInt("MeleeKills", meleeKills);
            tag.putInt("RangedKills", rangedKills);
            tag.putInt("TaczKills", taczKills);
            tag.put("KilledMobs", writeIntMap(killedMobs));
            tag.putInt("FarmActions", farmActions);
            tag.putInt("FishActions", fishActions);
            tag.putInt("RanchActions", ranchActions);
            tag.putInt("UtilityActions", utilityActions);
            tag.putInt("FeedMasterCount", feedMasterCount);
            tag.put("FedFoods", writeIntMap(fedFoods));

            tag.putInt("BlocksMinedTotal", blocksMinedTotal);
            tag.put("MinedBlocks", writeIntMap(minedBlocks));
            tag.put("PreciousOres", writeIntMap(preciousOresMined));

            tag.putInt("BestRareTier", bestRareTier);
            tag.putString("BestRareItemName", bestRareItemName);
            tag.putInt("BestRareItemCount", bestRareItemCount);
            tag.put("RareCategories", writeStringList(new ArrayList<>(rareCategoriesSeen)));

            tag.putString("MasterFedFood", masterFedFood);
            tag.putInt("BoardWins", boardWinCount);
            tag.putInt("BoardLoses", boardLoseCount);
            tag.putInt("BoardDraws", boardDrawCount);
            tag.putString("LastBoardGame", lastBoardGameName);
            tag.putBoolean("RodeBroom", rodeBroomToday);
            tag.putBoolean("WasMuted", wasMutedToday);
            tag.putInt("EmojiCount", emojiSentCount);
            tag.putBoolean("SleptInMaidBed", sleptInMaidBed);
            tag.putInt("WishFulfilledCount", wishFulfilledCount);
            tag.putString("LastFulfilledWish", lastFulfilledWish == null ? "" : lastFulfilledWish);
            tag.putInt("WishExpiredCount", wishExpiredCount);
            return tag;
        }

        public static DailyActivityLog fromTag(CompoundTag tag) {
            DailyActivityLog log = new DailyActivityLog();
            log.dayNumber = tag.contains("DayNumber", Tag.TAG_LONG) ? tag.getLong("DayNumber") : -1L;
            log.recordedActive = tag.getBoolean("RecordedActive");
            log.clearSamples = tag.getInt("ClearSamples");
            log.rainSamples = tag.getInt("RainSamples");
            log.thunderSamples = tag.getInt("ThunderSamples");
            readIntMap(tag.getCompound("DimensionSamples"), log.dimensionSamples);
            readIntMap(tag.getCompound("BiomeSamples"), log.biomeSamples);
            log.awayFromMasterSamples = tag.getInt("AwaySamples");
            log.nearMasterSamples = tag.getInt("NearSamples");

            log.firstContractToday = tag.getBoolean("FirstContract");
            log.firstSelfContractToday = tag.getBoolean("FirstSelfContract");
            log.favorabilityLevelUpTo = tag.getInt("FavLevelUpTo");
            log.dreamCatReviveCount = tag.getInt("DreamCatRevives");
            log.deathCount = tag.getInt("DeathCount");
            log.lastDeathCause = tag.getString("LastDeathCause");
            readStringList(tag.getList("Bosses", Tag.TAG_STRING), log.bossesDefeated);

            log.meleeKills = tag.getInt("MeleeKills");
            log.rangedKills = tag.getInt("RangedKills");
            log.taczKills = tag.getInt("TaczKills");
            readIntMap(tag.getCompound("KilledMobs"), log.killedMobs);
            log.farmActions = tag.getInt("FarmActions");
            log.fishActions = tag.getInt("FishActions");
            log.ranchActions = tag.getInt("RanchActions");
            log.utilityActions = tag.getInt("UtilityActions");
            log.feedMasterCount = tag.getInt("FeedMasterCount");
            readIntMap(tag.getCompound("FedFoods"), log.fedFoods);

            log.blocksMinedTotal = tag.getInt("BlocksMinedTotal");
            readIntMap(tag.getCompound("MinedBlocks"), log.minedBlocks);
            readIntMap(tag.getCompound("PreciousOres"), log.preciousOresMined);

            log.bestRareTier = tag.getInt("BestRareTier");
            log.bestRareItemName = tag.getString("BestRareItemName");
            log.bestRareItemCount = tag.getInt("BestRareItemCount");
            List<String> cats = new ArrayList<>();
            readStringList(tag.getList("RareCategories", Tag.TAG_STRING), cats);
            log.rareCategoriesSeen.addAll(cats);

            log.masterFedFood = tag.getString("MasterFedFood");
            log.boardWinCount = tag.getInt("BoardWins");
            log.boardLoseCount = tag.getInt("BoardLoses");
            log.boardDrawCount = tag.getInt("BoardDraws");
            log.lastBoardGameName = tag.getString("LastBoardGame");
            log.rodeBroomToday = tag.getBoolean("RodeBroom");
            log.wasMutedToday = tag.getBoolean("WasMuted");
            log.emojiSentCount = tag.getInt("EmojiCount");
            log.sleptInMaidBed = tag.getBoolean("SleptInMaidBed");
            log.wishFulfilledCount = tag.getInt("WishFulfilledCount");
            log.lastFulfilledWish = tag.getString("LastFulfilledWish");
            log.wishExpiredCount = tag.getInt("WishExpiredCount");
            return log;
        }

        private static CompoundTag writeIntMap(Map<String, Integer> map) {
            CompoundTag t = new CompoundTag();
            for (Map.Entry<String, Integer> e : map.entrySet()) {
                t.putInt(e.getKey(), e.getValue());
            }
            return t;
        }

        private static void readIntMap(CompoundTag t, Map<String, Integer> out) {
            for (String key : t.getAllKeys()) {
                out.put(key, t.getInt(key));
            }
        }

        private static ListTag writeStringList(List<String> list) {
            ListTag lt = new ListTag();
            for (String s : list) {
                lt.add(StringTag.valueOf(s));
            }
            return lt;
        }

        private static void readStringList(ListTag lt, List<String> out) {
            for (int i = 0; i < lt.size(); i++) {
                out.add(lt.getString(i));
            }
        }
    }

    public static final class DiaryProfile {
        public boolean useAi;
        public long lastSettledDay = -1L;
        public long lastObservedDayTime = -1L;
        public long diaryDayCounter = 0L;
        public DailyActivityLog currentDayLog = new DailyActivityLog();
        public final List<DiaryEntry> entries = new ArrayList<>();

        public DiaryProfile(boolean defaultUseAi) {
            this.useAi = defaultUseAi;
        }

        public int countStarred() {
            int count = 0;
            for (DiaryEntry entry : entries) {
                if (entry.starred()) {
                    count++;
                }
            }
            return count;
        }

        public void addEntryAndPrune(DiaryEntry entry) {
            // Insert newest first
            entries.add(0, entry);
            int nonStarred = 0;
            for (int i = 0; i < entries.size(); i++) {
                if (!entries.get(i).starred()) {
                    nonStarred++;
                }
            }
            while (nonStarred > MAX_NON_STARRED_ENTRIES) {
                int removeIdx = -1;
                for (int i = entries.size() - 1; i >= 0; i--) {
                    if (!entries.get(i).starred()) {
                        removeIdx = i;
                        break;
                    }
                }
                if (removeIdx < 0) {
                    break;
                }
                entries.remove(removeIdx);
                nonStarred--;
            }
        }

        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putBoolean("UseAi", useAi);
            tag.putLong("LastSettledDay", lastSettledDay);
            tag.putLong("LastObservedDayTime", lastObservedDayTime);
            tag.putLong("DiaryDayCounter", diaryDayCounter);
            tag.put("CurrentDayLog", currentDayLog.toTag());
            ListTag list = new ListTag();
            for (DiaryEntry e : entries) {
                list.add(e.toTag());
            }
            tag.put("Entries", list);
            return tag;
        }

        public static DiaryProfile fromTag(CompoundTag tag) {
            DiaryProfile profile = new DiaryProfile(tag.getBoolean("UseAi"));
            profile.lastSettledDay = tag.contains("LastSettledDay", Tag.TAG_LONG)
                    ? tag.getLong("LastSettledDay") : -1L;
            profile.lastObservedDayTime = tag.contains("LastObservedDayTime", Tag.TAG_LONG)
                    ? tag.getLong("LastObservedDayTime") : -1L;
            if (tag.contains("CurrentDayLog", Tag.TAG_COMPOUND)) {
                profile.currentDayLog = DailyActivityLog.fromTag(tag.getCompound("CurrentDayLog"));
            }
            ListTag list = tag.getList("Entries", Tag.TAG_COMPOUND);
            long maxEntryDay = 0L;
            for (int i = 0; i < list.size(); i++) {
                DiaryEntry entry = DiaryEntry.fromTag(list.getCompound(i));
                profile.entries.add(entry);
                if (entry.gameDay() > maxEntryDay) {
                    maxEntryDay = entry.gameDay();
                }
            }
            profile.diaryDayCounter = tag.contains("DiaryDayCounter", Tag.TAG_LONG)
                    ? tag.getLong("DiaryDayCounter")
                    : maxEntryDay;
            return profile;
        }
    }

    public static SavedData.Factory<PlayerMaidDiarySavedData> factory() {
        return new SavedData.Factory<>(PlayerMaidDiarySavedData::new, PlayerMaidDiarySavedData::load);
    }

    public static PlayerMaidDiarySavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(factory(), DATA_NAME);
    }

    public static PlayerMaidDiarySavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        PlayerMaidDiarySavedData data = new PlayerMaidDiarySavedData();
        data.nextEntryId = Math.max(1L, tag.getLong("NextEntryId"));
        ListTag list = tag.getList("Profiles", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag pTag = list.getCompound(i);
            if (pTag.hasUUID("MaidUuid")) {
                UUID maidUuid = pTag.getUUID("MaidUuid");
                DiaryProfile profile = DiaryProfile.fromTag(pTag);
                data.profiles.put(maidUuid, profile);
                for (DiaryEntry entry : profile.entries) {
                    if (entry.id() >= data.nextEntryId) {
                        data.nextEntryId = entry.id() + 1L;
                    }
                }
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLong("NextEntryId", nextEntryId);
        ListTag list = new ListTag();
        for (Map.Entry<UUID, DiaryProfile> e : profiles.entrySet()) {
            CompoundTag pTag = e.getValue().toTag();
            pTag.putUUID("MaidUuid", e.getKey());
            list.add(pTag);
        }
        tag.put("Profiles", list);
        return tag;
    }

    public long allocateEntryId() {
        long id = this.nextEntryId++;
        this.setDirty();
        return id;
    }

    public DiaryProfile getOrCreateProfile(UUID maidUuid, boolean defaultUseAi) {
        return profiles.computeIfAbsent(maidUuid, k -> {
            this.setDirty();
            return new DiaryProfile(defaultUseAi);
        });
    }

    @Nullable
    public DiaryProfile getProfile(UUID maidUuid) {
        return profiles.get(maidUuid);
    }

    public boolean replaceEntryWithAi(UUID maidUuid, long entryId, String aiContent, String aiPeekLine) {
        DiaryProfile profile = profiles.get(maidUuid);
        if (profile == null) {
            return false;
        }
        for (int i = 0; i < profile.entries.size(); i++) {
            DiaryEntry existing = profile.entries.get(i);
            if (existing.id() == entryId) {
                profile.entries.set(i, existing.withAiContent(aiContent, aiPeekLine));
                this.setDirty();
                return true;
            }
        }
        return false;
    }

    public int toggleStar(UUID maidUuid, long entryId) {
        DiaryProfile profile = profiles.get(maidUuid);
        if (profile == null) {
            return 0;
        }
        for (int i = 0; i < profile.entries.size(); i++) {
            DiaryEntry existing = profile.entries.get(i);
            if (existing.id() == entryId) {
                if (!existing.starred() && profile.countStarred() >= MAX_STARRED_ENTRIES) {
                    return -1; // star cap reached
                }
                profile.entries.set(i, existing.withStarred(!existing.starred()));
                this.setDirty();
                return existing.starred() ? 2 : 1; // 1 = starred, 2 = unstarred
            }
        }
        return 0;
    }
}
