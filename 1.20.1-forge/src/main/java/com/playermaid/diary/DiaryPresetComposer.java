package com.playermaid.diary;

import com.playermaid.data.PlayerMaidDiarySavedData;
import com.playermaid.data.PlayerMaidDiarySavedData.DailyActivityLog;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 5-layer comedic preset diary composer for the Teatime Diary.
 * Produces translatable {@link Component} trees serialized with {@link #COMPONENT_PREFIX}
 * so both Chinese and English clients render localized entries and support resource pack overrides.
 */
public final class DiaryPresetComposer {

    public static final String COMPONENT_PREFIX = "$COMP$";

    public record ComposedDiary(String content, String peekLine) {
    }

    private DiaryPresetComposer() {
    }

    public static String serializeComponent(Component component) {
        return COMPONENT_PREFIX + Component.Serializer.toJson(component);
    }

    public static Component deserializeComponent(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) {
            return Component.empty();
        }
        if (raw.startsWith(COMPONENT_PREFIX)) {
            try {
                Component parsed = Component.Serializer.fromJson(raw.substring(COMPONENT_PREFIX.length()));
                if (parsed != null) {
                    return parsed;
                }
            } catch (Exception ignored) {
                // Fall back to literal text
            }
        }
        return Component.literal(raw);
    }

    public static ComposedDiary compose(
            DailyActivityLog log,
            String masterName,
            boolean selfContract,
            int favLevel,
            String chatSuffix,
            long seed
    ) {
        Random rng = new Random(seed);
        String safeMaster = (masterName == null || masterName.isBlank()) ? "Master" : masterName;
        String safeSuffix = chatSuffix == null ? "" : chatSuffix;
        Component biomeComp = log.dominantBiome().isEmpty()
                ? Component.translatable("diary.companion_contract.biome.unknown")
                : PlayerMaidDiarySavedData.decodeComponent(log.dominantBiome());

        List<Component> sentences = new ArrayList<>();

        // Layer 1: Opening (environment / dimension)
        sentences.add(pickOpening(log.dominantWeatherKey(), biomeComp, rng));

        // Layer 2: Highest-priority major event
        boolean hasMajor = false;
        Component major = pickMajorEvent(log, safeMaster, selfContract, rng);
        if (major != null) {
            sentences.add(major);
            hasMajor = true;
        }

        // Layer 3: Dominant combat / work / mining (or full-day idle)
        boolean didNotableWork = false;
        boolean wasIdleDay = false;
        Component workComp = pickWorkOrMining(log, safeMaster, selfContract, rng);
        if (workComp != null) {
            sentences.add(workComp);
            didNotableWork = true;
        } else if (!hasMajor) {
            sentences.add(Component.translatable("diary.companion_contract.work.idle." + (1 + rng.nextInt(4))));
            wasIdleDay = true;
        }

        // Layer 4: Master-maid interaction / fun moment (at most 1)
        boolean stayedUp = !log.sleptInMaidBed && (log.clearSamples + log.rainSamples + log.thunderSamples + totalMapValues(log.dimensionSamples)) >= 4;
        Component interaction = pickInteraction(log, safeMaster, selfContract, stayedUp, rng);
        if (interaction != null) {
            sentences.add(interaction);
        }

        // Layer 5a: Cross-event comedic contrast transition (at most 1)
        Component contrast = pickContrast(log, didNotableWork, wasIdleDay, stayedUp, rng);
        if (contrast != null) {
            sentences.add(contrast);
        }

        // Layer 5b: Favorability-tiered (or self-contract) closing with custom chatSuffix
        sentences.add(pickClosing(safeMaster, selfContract, favLevel, safeSuffix, rng));

        // Join sentences cleanly (space-separated only when needed; translatable separator handles zh/en nicely)
        MutableComponent body = Component.empty();
        for (int i = 0; i < sentences.size(); i++) {
            if (i > 0) {
                body.append(Component.translatable("diary.companion_contract.sentence_sep"));
            }
            body.append(sentences.get(i));
        }

        // Layer 5c: ~20% chance peek easter egg
        String peekSerialized = "";
        if (rng.nextInt(5) == 0) {
            Component peekComp = pickPeekLine(safeMaster, selfContract, rng);
            peekSerialized = serializeComponent(peekComp);
        }

        return new ComposedDiary(serializeComponent(body), peekSerialized);
    }

    private static Component pickOpening(String weatherKey, Component biomeComp, Random rng) {
        return switch (weatherKey) {
            case "clear" -> Component.translatable("diary.companion_contract.open.clear." + (1 + rng.nextInt(5)), biomeComp);
            case "rain" -> Component.translatable("diary.companion_contract.open.rain." + (1 + rng.nextInt(5)), biomeComp);
            case "thunder" -> Component.translatable("diary.companion_contract.open.thunder." + (1 + rng.nextInt(4)), biomeComp);
            case "nether" -> Component.translatable("diary.companion_contract.open.nether." + (1 + rng.nextInt(4)), biomeComp);
            case "end" -> Component.translatable("diary.companion_contract.open.end." + (1 + rng.nextInt(3)), biomeComp);
            default -> Component.translatable("diary.companion_contract.open.other." + (1 + rng.nextInt(3)), biomeComp);
        };
    }

    @Nullable
    private static Component pickMajorEvent(DailyActivityLog log, String masterName, boolean selfContract, Random rng) {
        if (log.firstSelfContractToday) {
            return Component.translatable("diary.companion_contract.major.self_contract." + (1 + rng.nextInt(3)));
        }
        if (log.firstContractToday) {
            return Component.translatable("diary.companion_contract.major.contract." + (1 + rng.nextInt(3)), masterName);
        }
        if (!log.bossesDefeated.isEmpty()) {
            Component boss = PlayerMaidDiarySavedData.decodeComponent(log.bossesDefeated.get(0));
            return Component.translatable("diary.companion_contract.major.boss." + (1 + rng.nextInt(3)), boss);
        }
        if (log.favorabilityLevelUpTo > 0) {
            if (selfContract) {
                return Component.translatable("diary.companion_contract.major.fav_up.2", masterName, log.favorabilityLevelUpTo);
            }
            return Component.translatable(
                    "diary.companion_contract.major.fav_up." + (1 + rng.nextInt(4)),
                    masterName,
                    log.favorabilityLevelUpTo
            );
        }
        if (log.dreamCatReviveCount > 0) {
            int idx = log.dreamCatReviveCount > 1 ? (1 + rng.nextInt(4)) : pickFrom(rng, 1, 3, 4);
            return Component.translatable("diary.companion_contract.major.dream_cat." + idx, log.dreamCatReviveCount);
        }
        if (log.deathCount > 0) {
            Component cause = log.lastDeathCause.isEmpty()
                    ? Component.translatable("diary.companion_contract.death_cause.generic")
                    : PlayerMaidDiarySavedData.decodeComponent(log.lastDeathCause);
            int idx = selfContract ? pickFrom(rng, 1, 2, 3, 5) : (1 + rng.nextInt(5));
            return Component.translatable("diary.companion_contract.major.death." + idx, log.deathCount, cause, masterName);
        }
        if (log.bestRareTier > 0 && !log.bestRareItemName.isEmpty()) {
            Component itemComp = PlayerMaidDiarySavedData.decodeComponent(log.bestRareItemName);
            int count = Math.max(1, log.bestRareItemCount);
            if (log.bestRareTier >= DiaryRareItemHelper.TIER_RARE) {
                return Component.translatable("diary.companion_contract.major.rare_high." + (1 + rng.nextInt(4)), itemComp);
            }
            if (log.bestRareTier == DiaryRareItemHelper.TIER_UNCOMMON) {
                return Component.translatable("diary.companion_contract.major.rare_uncommon." + (1 + rng.nextInt(3)), itemComp);
            }
            if (selfContract) {
                return Component.translatable("diary.companion_contract.major.rare_currency_self.1", count, itemComp);
            }
            return Component.translatable("diary.companion_contract.major.rare_currency." + (1 + rng.nextInt(3)), count, itemComp, masterName);
        }
        return null;
    }

    @Nullable
    private static Component pickWorkOrMining(DailyActivityLog log, String masterName, boolean selfContract, Random rng) {
        // Compute weighted score for each work/combat/mining category and pick the highest
        int bestScore = 0;
        String bestCat = null;

        int taczScore = log.taczKills * 4;
        int meleeScore = log.meleeKills * 3;
        int rangedScore = log.rangedKills * 3;
        int feedScore = log.feedMasterCount * 6;
        int farmScore = log.farmActions * 2;
        int fishScore = log.fishActions * 5;
        int ranchScore = log.ranchActions * 4;
        int utilScore = log.utilityActions * 2;
        int oreTotal = totalMapValues(log.preciousOresMined);
        int mineOreScore = oreTotal > 0 ? (15 + oreTotal * 4 + log.blocksMinedTotal / 8) : 0;
        int mineNormalScore = log.blocksMinedTotal >= 12 ? (log.blocksMinedTotal / 3) : 0;

        if (taczScore > bestScore) { bestScore = taczScore; bestCat = "tacz"; }
        if (meleeScore > bestScore) { bestScore = meleeScore; bestCat = "melee"; }
        if (rangedScore > bestScore) { bestScore = rangedScore; bestCat = "ranged"; }
        if (feedScore > bestScore) { bestScore = feedScore; bestCat = "feed"; }
        if (mineOreScore > bestScore) { bestScore = mineOreScore; bestCat = "mine_ore"; }
        if (farmScore > bestScore) { bestScore = farmScore; bestCat = "farm"; }
        if (fishScore > bestScore) { bestScore = fishScore; bestCat = "fish"; }
        if (ranchScore > bestScore) { bestScore = ranchScore; bestCat = "ranch"; }
        if (utilScore > bestScore) { bestScore = utilScore; bestCat = "utility"; }
        if (mineNormalScore > bestScore) { bestScore = mineNormalScore; bestCat = "mine_normal"; }

        if (bestCat == null || bestScore <= 0) {
            return null;
        }

        Component topMob = resolveTopName(log.killedMobs, "diary.companion_contract.mob.generic");
        return switch (bestCat) {
            case "tacz" -> Component.translatable("diary.companion_contract.work.tacz." + (1 + rng.nextInt(4)), log.taczKills, topMob);
            case "melee" -> {
                int idx = selfContract ? (1 + rng.nextInt(2)) : (1 + rng.nextInt(3));
                yield Component.translatable("diary.companion_contract.work.melee." + idx, log.meleeKills, topMob, masterName);
            }
            case "ranged" -> Component.translatable("diary.companion_contract.work.ranged." + (1 + rng.nextInt(3)), log.rangedKills, topMob);
            case "farm" -> {
                int idx = selfContract ? pickFrom(rng, 1, 3, 4) : (1 + rng.nextInt(4));
                yield Component.translatable("diary.companion_contract.work.farm." + idx, log.farmActions);
            }
            case "fish" -> Component.translatable("diary.companion_contract.work.fish." + (1 + rng.nextInt(3)), log.fishActions);
            case "ranch" -> {
                int idx = selfContract ? (1 + rng.nextInt(2)) : (1 + rng.nextInt(3));
                yield Component.translatable("diary.companion_contract.work.ranch." + idx, log.ranchActions, masterName);
            }
            case "utility" -> Component.translatable("diary.companion_contract.work.utility." + (1 + rng.nextInt(3)), log.utilityActions);
            case "feed" -> {
                Component topFood = resolveTopName(log.fedFoods, "diary.companion_contract.food.generic");
                if (selfContract) {
                    yield Component.translatable("diary.companion_contract.work.feed_self.1", log.feedMasterCount, topFood);
                }
                yield Component.translatable("diary.companion_contract.work.feed." + (1 + rng.nextInt(3)), masterName, log.feedMasterCount, topFood);
            }
            case "mine_ore" -> {
                Component topOre = resolveTopName(log.preciousOresMined, "diary.companion_contract.block.generic");
                yield Component.translatable("diary.companion_contract.work.mine_ore." + (1 + rng.nextInt(3)), Math.max(1, log.blocksMinedTotal), topOre);
            }
            case "mine_normal" -> {
                Component topBlock = resolveTopName(log.minedBlocks, "diary.companion_contract.block.generic");
                yield Component.translatable("diary.companion_contract.work.mine_normal." + (1 + rng.nextInt(4)), log.blocksMinedTotal, topBlock);
            }
            default -> null;
        };
    }

    @Nullable
    private static Component pickInteraction(
            DailyActivityLog log,
            String masterName,
            boolean selfContract,
            boolean stayedUp,
            Random rng
    ) {
        List<Component> candidates = new ArrayList<>();

        if (log.wishFulfilledCount > 0) {
            if (selfContract) {
                candidates.add(Component.translatable("diary.companion_contract.inter.wish_fulfilled_self.1"));
            } else {
                candidates.add(Component.translatable("diary.companion_contract.inter.wish_fulfilled." + (1 + rng.nextInt(3))));
            }
        } else if (log.wishExpiredCount > 0) {
            candidates.add(Component.translatable("diary.companion_contract.inter.wish_expired." + (1 + rng.nextInt(2))));
        }

        if (!selfContract && !log.masterFedFood.isEmpty()) {
            Component food = PlayerMaidDiarySavedData.decodeComponent(log.masterFedFood);
            candidates.add(Component.translatable("diary.companion_contract.inter.master_fed." + (1 + rng.nextInt(3)), masterName, food));
        }

        int totalBoard = log.boardWinCount + log.boardLoseCount + log.boardDrawCount;
        if (!selfContract && totalBoard > 0) {
            Component game = log.lastBoardGameName.isEmpty()
                    ? Component.translatable("diary.companion_contract.board.generic")
                    : PlayerMaidDiarySavedData.decodeComponent(log.lastBoardGameName);
            if (log.boardWinCount >= log.boardLoseCount && log.boardWinCount > 0) {
                candidates.add(Component.translatable("diary.companion_contract.inter.board_win." + (1 + rng.nextInt(3)), game, masterName));
            } else if (log.boardLoseCount > 0) {
                candidates.add(Component.translatable("diary.companion_contract.inter.board_lose." + (1 + rng.nextInt(3)), game, masterName));
            } else {
                candidates.add(Component.translatable("diary.companion_contract.inter.board_draw." + (1 + rng.nextInt(2)), masterName, game));
            }
        }

        if (log.rodeBroomToday) {
            if (selfContract) {
                candidates.add(Component.translatable("diary.companion_contract.inter.broom_self.1"));
            } else {
                candidates.add(Component.translatable("diary.companion_contract.inter.broom." + (1 + rng.nextInt(2)), masterName));
            }
        }

        if (log.wasMutedToday) {
            int count = Math.max(1, log.emojiSentCount);
            int idx = selfContract ? pickFrom(rng, 1, 3) : (1 + rng.nextInt(3));
            candidates.add(Component.translatable("diary.companion_contract.inter.muted." + idx, count, masterName));
        } else if (log.emojiSentCount >= 3) {
            candidates.add(Component.translatable("diary.companion_contract.inter.emoji." + (1 + rng.nextInt(2)), log.emojiSentCount));
        }

        if (log.sleptInMaidBed) {
            candidates.add(Component.translatable("diary.companion_contract.inter.sleep_bed." + (1 + rng.nextInt(2))));
        } else if (stayedUp) {
            candidates.add(Component.translatable("diary.companion_contract.inter.stay_up." + (1 + rng.nextInt(2))));
        }

        if (!selfContract && log.wasLongAwayFromMaster()) {
            candidates.add(Component.translatable("diary.companion_contract.inter.away." + (1 + rng.nextInt(2)), masterName));
        }

        if (candidates.isEmpty()) {
            return null;
        }
        return candidates.get(rng.nextInt(candidates.size()));
    }

    @Nullable
    private static Component pickContrast(
            DailyActivityLog log,
            boolean didNotableWork,
            boolean wasIdleDay,
            boolean stayedUp,
            Random rng
    ) {
        List<String> keys = new ArrayList<>();
        if (log.deathCount > 0 && log.totalKills() >= 5) {
            keys.add("diary.companion_contract.contrast.death_and_kills");
        }
        if ((log.totalWorkActions() >= 10 || log.blocksMinedTotal >= 32) && stayedUp) {
            keys.add("diary.companion_contract.contrast.work_and_stay_up");
        }
        if (wasIdleDay && !log.masterFedFood.isEmpty()) {
            keys.add("diary.companion_contract.contrast.idle_and_fed");
        }
        if (log.dreamCatReviveCount > 0 && didNotableWork) {
            keys.add("diary.companion_contract.contrast.dream_cat_and_work");
        }
        if (log.blocksMinedTotal >= 30 && log.bestRareTier > 0) {
            keys.add("diary.companion_contract.contrast.mine_and_rare");
        }
        if (log.bestRareTier > 0 && log.deathCount > 0) {
            keys.add("diary.companion_contract.contrast.rare_and_death");
        }
        if (keys.isEmpty()) {
            return null;
        }
        // ~65% chance when conditions match so it adds spice without feeling repetitive
        if (rng.nextInt(100) >= 65) {
            return null;
        }
        return Component.translatable(keys.get(rng.nextInt(keys.size())));
    }

    private static Component pickClosing(
            String masterName,
            boolean selfContract,
            int favLevel,
            String chatSuffix,
            Random rng
    ) {
        int idx = 1 + rng.nextInt(4);
        if (selfContract) {
            return Component.translatable("diary.companion_contract.close.self." + idx, masterName, chatSuffix);
        }
        String tier = switch (Mth.clamp(favLevel, 0, 3)) {
            case 1 -> "lv1";
            case 2 -> "lv2";
            case 3 -> "lv3";
            default -> "lv0";
        };
        return Component.translatable("diary.companion_contract.close." + tier + "." + idx, masterName, chatSuffix);
    }

    private static Component pickPeekLine(String masterName, boolean selfContract, Random rng) {
        int idx = selfContract ? pickFrom(rng, 4, 5, 6) : (1 + rng.nextInt(6));
        return Component.translatable("diary.companion_contract.peek." + idx, masterName);
    }

    /**
     * Builds a live summary of today's collected events (without consuming AI quota).
     */
    public static String buildTodayDraftPreview(
            DailyActivityLog log,
            long currentGameDay,
            boolean wearingDiary
    ) {
        MutableComponent root = Component.empty();
        root.append(Component.translatable(
                "gui.companion_contract.diary.draft.header",
                currentGameDay + 1L
        ));

        if (!wearingDiary && !log.recordedActive) {
            root.append(Component.literal("\n\n"));
            root.append(Component.translatable("gui.companion_contract.diary.draft.not_equipped"));
            return serializeComponent(root);
        }

        List<Component> bullets = new ArrayList<>();
        String weatherKey = log.dominantWeatherKey();
        Component weatherComp = Component.translatable("gui.companion_contract.diary.weather." + weatherKey);
        Component biomeComp = log.dominantBiome().isEmpty()
                ? Component.translatable("diary.companion_contract.biome.unknown")
                : PlayerMaidDiarySavedData.decodeComponent(log.dominantBiome());
        bullets.add(Component.translatable("gui.companion_contract.diary.draft.env", weatherComp, biomeComp));

        if (log.firstSelfContractToday) {
            bullets.add(Component.translatable("gui.companion_contract.diary.draft.first_self_contract"));
        } else if (log.firstContractToday) {
            bullets.add(Component.translatable("gui.companion_contract.diary.draft.first_contract"));
        }
        if (!log.bossesDefeated.isEmpty()) {
            bullets.add(Component.translatable("gui.companion_contract.diary.draft.boss",
                    PlayerMaidDiarySavedData.decodeComponent(log.bossesDefeated.get(0))));
        }
        if (log.favorabilityLevelUpTo > 0) {
            bullets.add(Component.translatable("gui.companion_contract.diary.draft.fav_up", log.favorabilityLevelUpTo));
        }
        if (log.wishFulfilledCount > 0) {
            bullets.add(Component.translatable("gui.companion_contract.diary.draft.wish_fulfilled", log.wishFulfilledCount));
        }
        if (log.wishExpiredCount > 0) {
            bullets.add(Component.translatable("gui.companion_contract.diary.draft.wish_expired", log.wishExpiredCount));
        }
        if (log.dreamCatReviveCount > 0) {
            bullets.add(Component.translatable("gui.companion_contract.diary.draft.dream_cat", log.dreamCatReviveCount));
        }
        if (log.deathCount > 0) {
            bullets.add(Component.translatable("gui.companion_contract.diary.draft.deaths", log.deathCount));
        }
        if (log.bestRareTier > 0 && !log.bestRareItemName.isEmpty()) {
            bullets.add(Component.translatable("gui.companion_contract.diary.draft.rare",
                    PlayerMaidDiarySavedData.decodeComponent(log.bestRareItemName),
                    Math.max(1, log.bestRareItemCount)));
        }
        if (log.totalKills() > 0) {
            bullets.add(Component.translatable("gui.companion_contract.diary.draft.kills",
                    log.totalKills(),
                    resolveTopName(log.killedMobs, "diary.companion_contract.mob.generic")));
        }
        if (log.blocksMinedTotal > 0) {
            if (!log.preciousOresMined.isEmpty()) {
                bullets.add(Component.translatable("gui.companion_contract.diary.draft.mining_ore",
                        log.blocksMinedTotal,
                        resolveTopName(log.preciousOresMined, "diary.companion_contract.block.generic")));
            } else {
                bullets.add(Component.translatable("gui.companion_contract.diary.draft.mining",
                        log.blocksMinedTotal,
                        resolveTopName(log.minedBlocks, "diary.companion_contract.block.generic")));
            }
        }
        if (log.totalWorkActions() > 0) {
            bullets.add(Component.translatable("gui.companion_contract.diary.draft.work", log.totalWorkActions()));
        }
        if (!log.masterFedFood.isEmpty()) {
            bullets.add(Component.translatable("gui.companion_contract.diary.draft.master_fed",
                    PlayerMaidDiarySavedData.decodeComponent(log.masterFedFood)));
        }
        int boardTotal = log.boardWinCount + log.boardLoseCount + log.boardDrawCount;
        if (boardTotal > 0) {
            bullets.add(Component.translatable("gui.companion_contract.diary.draft.board",
                    log.boardWinCount, log.boardLoseCount, log.boardDrawCount));
        }
        if (log.rodeBroomToday) {
            bullets.add(Component.translatable("gui.companion_contract.diary.draft.broom"));
        }
        if (log.emojiSentCount > 0) {
            bullets.add(Component.translatable("gui.companion_contract.diary.draft.emoji", log.emojiSentCount));
        }
        if (log.sleptInMaidBed) {
            bullets.add(Component.translatable("gui.companion_contract.diary.draft.slept"));
        }

        if (bullets.size() <= 1) {
            bullets.add(Component.translatable("gui.companion_contract.diary.draft.nothing_yet"));
        }

        for (Component bullet : bullets) {
            root.append(Component.literal("\n• "));
            root.append(bullet);
        }
        root.append(Component.literal("\n\n"));
        root.append(Component.translatable("gui.companion_contract.diary.draft.footer"));
        return serializeComponent(root);
    }

    private static Component resolveTopName(Map<String, Integer> map, String fallbackKey) {
        Map.Entry<String, Integer> top = DailyActivityLog.topMapEntry(map);
        if (top == null || top.getKey().isEmpty()) {
            return Component.translatable(fallbackKey);
        }
        return PlayerMaidDiarySavedData.decodeComponent(top.getKey());
    }

    private static int totalMapValues(Map<String, Integer> map) {
        int sum = 0;
        for (int v : map.values()) {
            sum += v;
        }
        return sum;
    }

    private static int pickFrom(Random rng, int... choices) {
        return choices[rng.nextInt(choices.length)];
    }
}
