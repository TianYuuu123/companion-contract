package com.playermaid.diary;

import com.github.tartaricacid.touhoulittlemaid.ai.manager.site.AvailableSites;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.LLMSite;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.openai.LLMOpenAISite;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.playermaid.PlayerMaidMod;
import com.playermaid.config.CompanionCommonConfig;
import com.playermaid.data.PlayerMaidDiarySavedData;
import com.playermaid.data.PlayerMaidDiarySavedData.DailyActivityLog;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.Nullable;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Reuses Touhou Little Maid 1.5.3's configured OpenAI-compatible LLM sites
 * ({@link AvailableSites#LLM_SITES} and {@link LLMSite#LLM_HTTP_CLIENT}) to asynchronously
 * compose Teatime Diary entries without blocking the server tick thread.
 */
public final class DiaryAiWriter {

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(25);
    private static final int MAX_CONTENT_CHARS = 450;
    private static final Pattern THINK_BLOCK = Pattern.compile("(?is)<think>.*?</think>");
    private static final Pattern CODE_FENCE = Pattern.compile("```[a-zA-Z]*");
    private static final Pattern MD_HEADING = Pattern.compile("(?m)^\\s*#{1,6}\\s*");

    private static final String DEFAULT_SYSTEM_PROMPT = """
            你是 Minecraft《车万女仆：同行契约》模组中一名已缔结契约的玩家女仆，正在每天清晨泡着红茶，在自己的《茶歇日记本》里补写“昨天发生了什么”的私密日记。

            【核心文风要求】
            1. 整体基调：轻松搞笑、带点社畜打工人的日常吐槽感，自然融入一两个贴合语境的中文网络热梗（如“包的、这河狸吗、汗流浃背、已老实、水灵灵地、松弛感、红温、草台班子、真香”等），但不要强行堆砌烂梗，保持读起来顺口鲜活。
            2. 严禁写成冰冷的数据清单或流水账！请从提供的昨日事件记录里挑出最有戏剧性、最值得聊的 2～3 件事串成自然连贯的一段日记，其余琐事可一笔带过或省略。
            3. 少用或不用颜文字，不要滥用感叹号和 emoji，靠文字节奏和吐槽反差制造趣味。
            4. 严格按照“好感度等级”调整对主人的态度：
               - Lv.0（初来乍到）：略带客气和打工人的疏离吐槽，公事公办、求按时管饭；
               - Lv.1（逐渐熟络）：开始敢小小吐槽主人，语气轻松活泼；
               - Lv.2（明显亲近）：嘴硬心软，一边吐槽干活累一边藏不住开心；
               - Lv.3（满级信赖）：死心塌地、嘴硬撒娇、宇宙第一偏爱主人；
               - 若为“水镜自契（单人模式）”：不要把主人当成另一个人，而是写“自己与水镜里的另一个自己”相伴冒险、自给自足的独特默契。
            5. 若给定了非空“自定义口癖”（例如“喵”），请在日记正文最后一句末尾自然带上这个口癖（不要每句都加）；若口癖为空则不要强加口癖。
            6. 可以有约 20% 概率在最后另起一行附一句简短的“（PS：……）”吐槽彩蛋（例如担心被主人从女仆名册里偷看日记，或滴了红茶渍）。

            【格式硬性约束】
            - 直接输出纯文本日记正文，控制在 90～180 个汉字之间（1～2 个自然段）。
            - 禁止输出标题、日期抬头（界面已单独展示第 X 天与天气/群系）、Markdown 符号（如 #、*、-、```）或任何“好的，以下是日记”之类的开场白。
            - 严格基于提供的昨日事实创作，不要凭空捏造记录里没有出现的 Boss、稀有道具或他人名字。""";

    private DiaryAiWriter() {
    }

    @Nullable
    private static LLMOpenAISite resolveSite() {
        try {
            Map<String, LLMSite> sites = AvailableSites.LLM_SITES;
            if (sites == null || sites.isEmpty()) {
                return null;
            }
            String preferredId = CompanionCommonConfig.getDiaryAiSiteId();
            if (!preferredId.isEmpty()) {
                LLMSite preferred = sites.get(preferredId);
                if (isUsableOpenAiSite(preferred)) {
                    return (LLMOpenAISite) preferred;
                }
            }
            for (LLMSite site : sites.values()) {
                if (isUsableOpenAiSite(site)) {
                    return (LLMOpenAISite) site;
                }
            }
        } catch (Throwable t) {
            PlayerMaidMod.LOGGER.warn("[TeatimeDiary] Failed to inspect TLM LLM sites: {}", t.getMessage());
        }
        return null;
    }

    private static boolean isUsableOpenAiSite(@Nullable LLMSite site) {
        return site instanceof LLMOpenAISite openAi
                && openAi.enabled()
                && openAi.url() != null && !openAi.url().isBlank()
                && openAi.secretKey() != null && !openAi.secretKey().isBlank()
                && openAi.models() != null && !openAi.models().isEmpty();
    }

    public static boolean hasAvailableTlmAiSite() {
        return resolveSite() != null;
    }

    private static String resolveModel(LLMOpenAISite site) {
        String configured = CompanionCommonConfig.getDiaryAiModel();
        if (!configured.isEmpty()) {
            return configured;
        }
        return site.models().keySet().iterator().next();
    }

    public static void requestAiDiaryAsync(
            MinecraftServer server,
            UUID maidUuid,
            long entryId,
            long displayDay,
            DailyActivityLog snapshot,
            String masterName,
            boolean selfContract,
            int favLevel,
            int favPoints,
            String chatSuffix
    ) {
        LLMOpenAISite site = resolveSite();
        if (site == null) {
            return;
        }
        String model = resolveModel(site);
        if (model == null || model.isBlank()) {
            return;
        }

        String systemPrompt = DEFAULT_SYSTEM_PROMPT;
        String extraStyle = CompanionCommonConfig.getDiaryAiStylePrompt();
        if (!extraStyle.isEmpty()) {
            systemPrompt = systemPrompt + "\n\n【额外人设/风格补充】\n" + extraStyle;
        }
        String userPrompt = buildUserPrompt(displayDay, snapshot, masterName, selfContract, favLevel, favPoints, chatSuffix);

        try {
            JsonObject body = new JsonObject();
            body.addProperty("model", model);
            body.addProperty("temperature", 0.85D);
            body.addProperty("max_tokens", 420);

            JsonArray messages = new JsonArray();
            JsonObject sysMsg = new JsonObject();
            sysMsg.addProperty("role", "system");
            sysMsg.addProperty("content", systemPrompt);
            messages.add(sysMsg);

            JsonObject usrMsg = new JsonObject();
            usrMsg.addProperty("role", "user");
            usrMsg.addProperty("content", userPrompt);
            messages.add(usrMsg);

            body.add("messages", messages);

            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(site.url().trim()))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + site.secretKey().trim());

            if (site.headers() != null) {
                for (Map.Entry<String, String> h : site.headers().entrySet()) {
                    String k = h.getKey();
                    String v = h.getValue();
                    if (k != null && !k.isBlank() && v != null
                            && !"authorization".equalsIgnoreCase(k)
                            && !"content-type".equalsIgnoreCase(k)) {
                        reqBuilder.header(k, v);
                    }
                }
            }

            HttpRequest request = reqBuilder
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                    .build();

            LLMSite.LLM_HTTP_CLIENT
                    .sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .whenComplete((response, throwable) -> {
                        if (throwable != null) {
                            PlayerMaidMod.LOGGER.warn("[TeatimeDiary] AI diary request failed: {}", throwable.getMessage());
                            return;
                        }
                        if (response == null || response.statusCode() != 200) {
                            int code = response != null ? response.statusCode() : -1;
                            PlayerMaidMod.LOGGER.warn("[TeatimeDiary] AI diary request returned HTTP {}", code);
                            return;
                        }
                        String rawContent = extractAssistantContent(response.body());
                        if (rawContent == null || rawContent.isBlank()) {
                            PlayerMaidMod.LOGGER.warn("[TeatimeDiary] AI diary response had empty content");
                            return;
                        }
                        String cleaned = sanitizeAiOutput(rawContent);
                        if (cleaned.isEmpty()) {
                            return;
                        }
                        String[] split = splitTrailingPeekLine(cleaned);
                        String mainText = split[0];
                        String peekLine = split[1];

                        server.execute(() -> {
                            PlayerMaidDiarySavedData.get(server)
                                    .replaceEntryWithAi(maidUuid, entryId, mainText, peekLine);
                        });
                    });
        } catch (Throwable t) {
            PlayerMaidMod.LOGGER.warn("[TeatimeDiary] Failed to dispatch AI diary request: {}", t.getMessage());
        }
    }

    @Nullable
    private static String extractAssistantContent(String responseBody) {
        try {
            JsonElement parsed = JsonParser.parseString(responseBody);
            if (!parsed.isJsonObject()) {
                return null;
            }
            JsonArray choices = parsed.getAsJsonObject().getAsJsonArray("choices");
            if (choices == null || choices.isEmpty()) {
                return null;
            }
            JsonObject first = choices.get(0).getAsJsonObject();
            JsonObject message = first.getAsJsonObject("message");
            if (message != null && message.has("content") && !message.get("content").isJsonNull()) {
                return message.get("content").getAsString();
            }
            if (first.has("text") && !first.get("text").isJsonNull()) {
                return first.get("text").getAsString();
            }
        } catch (Exception e) {
            PlayerMaidMod.LOGGER.warn("[TeatimeDiary] Failed to parse AI diary JSON: {}", e.getMessage());
        }
        return null;
    }

    private static String sanitizeAiOutput(String raw) {
        String s = THINK_BLOCK.matcher(raw).replaceAll("");
        s = CODE_FENCE.matcher(s).replaceAll("");
        s = MD_HEADING.matcher(s).replaceAll("");
        s = s.replace("**", "").replace("__", "").replace("`", "");
        s = s.replace("\r\n", "\n").replace('\r', '\n').trim();
        while (s.contains("\n\n\n")) {
            s = s.replace("\n\n\n", "\n\n");
        }
        if (s.length() > MAX_CONTENT_CHARS) {
            s = s.substring(0, MAX_CONTENT_CHARS).trim();
        }
        return s;
    }

    private static String[] splitTrailingPeekLine(String text) {
        int lastNl = text.lastIndexOf('\n');
        if (lastNl > 0 && lastNl < text.length() - 1) {
            String tail = text.substring(lastNl + 1).trim();
            if (tail.startsWith("（PS：") || tail.startsWith("(PS:") || tail.startsWith("(PS：") || tail.startsWith("PS：") || tail.startsWith("PS:")) {
                return new String[]{text.substring(0, lastNl).trim(), tail};
            }
        }
        return new String[]{text, ""};
    }

    private static String buildUserPrompt(
            long displayDay,
            DailyActivityLog log,
            String masterName,
            boolean selfContract,
            int favLevel,
            int favPoints,
            String chatSuffix
    ) {
        String contractStr = selfContract
                ? "水镜自契（单人模式）"
                : "普通主仆（主人：" + (masterName == null || masterName.isBlank() ? "主人" : masterName) + "）";
        String suffixStr = (chatSuffix == null || chatSuffix.isEmpty()) ? "无" : chatSuffix;

        String weatherName = switch (log.dominantWeatherKey()) {
            case "clear" -> "晴";
            case "rain" -> "雨";
            case "thunder" -> "雷暴";
            case "nether" -> "下界炙热";
            case "end" -> "末地虚空";
            default -> "平稳";
        };
        String dimName = switch (log.dominantDimension()) {
            case "minecraft:overworld" -> "主世界";
            case "minecraft:the_nether" -> "下界";
            case "minecraft:the_end" -> "末地";
            default -> log.dominantDimension();
        };
        String biomeStr = log.dominantBiome().isEmpty()
                ? "未知群系"
                : PlayerMaidDiarySavedData.decodePlainText(log.dominantBiome());

        List<String> majors = new ArrayList<>();
        if (log.firstSelfContractToday) majors.add("初次缔结水镜自契");
        if (log.firstContractToday) majors.add("初签女仆契约");
        if (log.favorabilityLevelUpTo > 0) majors.add("好感度升至 Lv." + log.favorabilityLevelUpTo);
        if (log.dreamCatReviveCount > 0) majors.add("梦云水晶救命 " + log.dreamCatReviveCount + " 次");
        if (log.deathCount > 0) {
            String cause = log.lastDeathCause.isEmpty() ? "意外" : PlayerMaidDiarySavedData.decodePlainText(log.lastDeathCause);
            majors.add("阵亡 " + log.deathCount + " 次（主要死因：" + cause + "）");
        }
        if (!log.bossesDefeated.isEmpty()) {
            majors.add("击败 Boss：" + PlayerMaidDiarySavedData.decodePlainText(log.bossesDefeated.get(0)));
        }
        String majorStr = majors.isEmpty() ? "无" : String.join("；", majors);

        String rareStr = "无";
        if (log.bestRareTier > 0 && !log.bestRareItemName.isEmpty()) {
            String tierLabel = switch (log.bestRareTier) {
                case DiaryRareItemHelper.TIER_EPIC -> "紫色史诗";
                case DiaryRareItemHelper.TIER_RARE -> "青色稀有";
                case DiaryRareItemHelper.TIER_UNCOMMON -> "黄色罕见";
                default -> "硬通货宝物";
            };
            rareStr = "最高稀有度物品：" + PlayerMaidDiarySavedData.decodePlainText(log.bestRareItemName)
                    + "×" + Math.max(1, log.bestRareItemCount)
                    + "（" + tierLabel + "），共获取稀有物 " + Math.max(1, log.rareCategoriesSeen.size()) + " 类";
        }

        List<String> works = new ArrayList<>();
        String topMob = topPlain(log.killedMobs, "怪物");
        if (log.taczKills > 0) works.add("TaCZ 枪械击杀 " + log.taczKills + " 只" + topMob);
        if (log.meleeKills > 0) works.add("近战击杀 " + log.meleeKills + " 只" + topMob);
        if (log.rangedKills > 0) works.add("远程击杀 " + log.rangedKills + " 只" + topMob);
        if (log.farmActions > 0) works.add("农场劳作 " + log.farmActions + " 次");
        if (log.fishActions > 0) works.add("钓鱼提竿 " + log.fishActions + " 次");
        if (log.ranchActions > 0) works.add("牧场畜牧 " + log.ranchActions + " 次");
        if (log.utilityActions > 0) works.add("杂活整理 " + log.utilityActions + " 次");
        if (log.feedMasterCount > 0) {
            works.add((selfContract ? "自动进食 " : "给主人喂食 ") + log.feedMasterCount + " 次" + topPlain(log.fedFoods, "食物"));
        }
        String workStr = works.isEmpty() ? "无（全天摸鱼发呆）" : String.join("；", works);

        String mineStr = "无";
        if (log.blocksMinedTotal > 0) {
            StringBuilder msb = new StringBuilder();
            msb.append("共挖掘 ").append(log.blocksMinedTotal).append(" 个方块，挖得最多：")
                    .append(topPlain(log.minedBlocks, "方块"));
            Map.Entry<String, Integer> topOre = DailyActivityLog.topMapEntry(log.preciousOresMined);
            if (topOre != null) {
                msb.append("；挖出珍贵矿石：")
                        .append(PlayerMaidDiarySavedData.decodePlainText(topOre.getKey()))
                        .append("×").append(topOre.getValue());
            }
            mineStr = msb.toString();
        }

        List<String> inters = new ArrayList<>();
        if (!selfContract && !log.masterFedFood.isEmpty()) {
            inters.add("被主人亲手投喂" + PlayerMaidDiarySavedData.decodePlainText(log.masterFedFood));
        }
        if (!selfContract && (log.boardWinCount + log.boardLoseCount + log.boardDrawCount) > 0) {
            String game = log.lastBoardGameName.isEmpty() ? "棋类" : PlayerMaidDiarySavedData.decodePlainText(log.lastBoardGameName);
            inters.add("下" + game + "（胜" + log.boardWinCount + "/负" + log.boardLoseCount + "/平" + log.boardDrawCount + "）");
        }
        if (log.rodeBroomToday) {
            inters.add(selfContract ? "独自与水镜倒影骑扫帚飞行" : "和主人同乘魔理沙扫帚");
        }
        if (log.wasMutedToday) {
            inters.add("佩戴禁言饰品并发送 " + log.emojiSentCount + " 个表情包");
        } else if (log.emojiSentCount >= 3) {
            inters.add("发送了 " + log.emojiSentCount + " 个车万女仆表情包");
        }
        if (log.sleptInMaidBed) {
            inters.add("晚上乖乖睡了女仆床");
        } else if ((log.clearSamples + log.rainSamples + log.thunderSamples) >= 4) {
            inters.add("熬夜通宵没睡");
        }
        if (!selfContract && log.wasLongAwayFromMaster()) {
            inters.add("长时间未与主人待在一起");
        }
        if (log.wishFulfilledCount > 0) {
            String wishDetail = (log.lastFulfilledWish != null && !log.lastFulfilledWish.isBlank())
                    ? "（如「" + log.lastFulfilledWish + "」）"
                    : "";
            inters.add((selfContract ? "靠自己实现了 " : "星愿绘马上的心愿被主人实现了 ") + log.wishFulfilledCount + " 个" + wishDetail);
        }
        if (log.wishExpiredCount > 0) {
            inters.add("有 " + log.wishExpiredCount + " 个星愿绘马心愿超过时限过期未完成");
        }
        String interStr = inters.isEmpty() ? "平静日常" : String.join("；", inters);

        return "请根据以下昨日冒险记录，以第一人称写一篇昨日茶歇日记：\n"
                + "- 游戏天数：第 " + displayDay + " 天\n"
                + "- 契约模式：" + contractStr + "\n"
                + "- 当前好感度：Lv." + favLevel + "（" + favPoints + "/384）\n"
                + "- 自定义口癖：" + suffixStr + "\n"
                + "- 昨日主要天气与足迹：" + weatherName + " / " + dimName + " / " + biomeStr + "\n"
                + "- 昨日大事件：" + majorStr + "\n"
                + "- 稀有物品收获：" + rareStr + "\n"
                + "- 战斗与工作：" + workStr + "\n"
                + "- 挖掘与下矿：" + mineStr + "\n"
                + "- 主仆互动与日常：" + interStr;
    }

    private static String topPlain(Map<String, Integer> map, String fallback) {
        Map.Entry<String, Integer> top = DailyActivityLog.topMapEntry(map);
        if (top == null || top.getKey().isEmpty()) {
            return fallback;
        }
        return PlayerMaidDiarySavedData.decodePlainText(top.getKey());
    }
}
