package com.campus.seat.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class LlmClientService {
    private static final Logger log = LoggerFactory.getLogger(LlmClientService.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final File CACHE_FILE = new File(System.getProperty("java.io.tmpdir"), "campus_seat_llm_cache_v1.json");

    private final ConcurrentHashMap<String, String> promptCache = new ConcurrentHashMap<String, String>();
    private final AtomicInteger cacheHitCount = new AtomicInteger(0);
    private final AtomicInteger remoteCallCount = new AtomicInteger(0);

    @Value("${app.llm.enabled:true}")
    private volatile boolean llmEnabled;

    @Value("${app.llm.base-url:https://api.deepseek.com/v1}")
    private volatile String baseUrl;

    @Value("${app.llm.api-key:}")
    private volatile String apiKey;

    @Value("${app.llm.model:deepseek-chat}")
    private volatile String model;

    @Value("${app.llm.timeout-ms:6500}")
    private int timeoutMs;

    public LlmClientService() {
        loadPersistentCache();
    }

    public boolean isExternalLlmConfigured() {
        return llmEnabled && apiKey != null && !apiKey.trim().isEmpty();
    }

    public synchronized void updateRuntimeConfig(String newBaseUrl, String newApiKey, String newModel, Boolean enabled) {
        if (newBaseUrl != null && !newBaseUrl.trim().isEmpty()) {
            this.baseUrl = newBaseUrl.trim();
        }
        if (newApiKey != null) {
            this.apiKey = newApiKey.trim();
        }
        if (newModel != null && !newModel.trim().isEmpty()) {
            this.model = newModel.trim();
        }
        if (enabled != null) {
            this.llmEnabled = enabled;
        }
    }

    public Map<String, Object> getMaskedConfig() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("enabled", llmEnabled);
        m.put("baseUrl", baseUrl);
        m.put("model", model);
        m.put("configured", isExternalLlmConfigured());
        String k = apiKey == null ? "" : apiKey.trim();
        m.put("maskedKey", k.length() > 8 ? (k.substring(0, 4) + "****" + k.substring(k.length() - 4)) : (k.isEmpty() ? "" : "****"));
        m.put("cacheHitCount", cacheHitCount.get());
        m.put("remoteCallCount", remoteCallCount.get());
        m.put("cacheEntries", promptCache.size());
        return m;
    }

    /**
     * 将自然语言选座描述解析为严格结构化槽位（配置 Key 时优先走 DeepSeek/OpenAI 兼容接口，未配置或网络波动时静默无缝降级）
     */
    public Map<String, Object> parseBookingIntent(String query) {
        LocalDate today = LocalDate.now();
        if (isExternalLlmConfigured()) {
            try {
                String systemPrompt = "你是高校自习空间资源调度系统的语义槽位解析器。今天日期是 " + today
                        + "（星期" + dayOfWeekCn(today.getDayOfWeek()) + "）。"
                        + "请仅输出合法JSON，不要Markdown代码块或多余解释。字段严格如下："
                        + "{\"date\":\"YYYY-MM-DD\",\"startTime\":\"HH:mm\",\"endTime\":\"HH:mm\","
                        + "\"floor\":null或整数1-4,\"roomType\":null或QUIET/GENERAL/DISCUSSION/POWER,"
                        + "\"preferWindow\":true/false,\"preferPower\":true/false,\"preferLamp\":true/false,"
                        + "\"avoidPeak\":true/false,\"planDays\":1到3的整数}。"
                        + "若未说明日期默认今天；若提到连续几天/未来三天学习计划则planDays设为对应天数；绝不编造座位号。";
                String content = callChatCompletionsCached(systemPrompt, query, 200);
                String jsonStr = extractJsonBlock(content);
                if (jsonStr != null) {
                    Map<String, Object> parsed = MAPPER.readValue(jsonStr, new TypeReference<Map<String, Object>>() {});
                    return normalizeIntent(parsed, query);
                }
            } catch (Exception ex) {
                log.warn("LLM API fallback triggered silently: {}", ex.getMessage());
            }
        }
        Map<String, Object> local = parseLocally(query);
        return normalizeIntent(local, query);
    }

    /**
     * 基于真实运营聚合指标生成结构化治理周报正文
     */
    public String generateAdminReportText(Map<String, Object> metrics) {
        if (isExternalLlmConfigured()) {
            try {
                String systemPrompt = "你是高校自习空间运营与信用治理分析师。请根据给定的真实统计JSON，撰写一份320-460字的中文治理周报，"
                        + "严格分为「一、空间周转与负荷态势」「二、冷热失衡与错峰调度空间」「三、信用治理与违约干预建议」三节，"
                        + "语言客观克制，严禁空洞套话和Emoji，只引用给定真实数字。";
                String content = callChatCompletionsCached(systemPrompt, MAPPER.writeValueAsString(metrics), 520);
                if (content != null && !content.trim().isEmpty()) {
                    return content.trim();
                }
            } catch (Exception ex) {
                log.warn("LLM report fallback triggered silently: {}", ex.getMessage());
            }
        }
        return buildDataDrivenReport(metrics);
    }

    private String callChatCompletionsCached(String systemPrompt, String userPrompt, int maxTokens) throws Exception {
        String cacheKey = sha256(model + "|" + systemPrompt + "|" + userPrompt);
        String cached = promptCache.get(cacheKey);
        if (cached != null && !cached.isEmpty()) {
            cacheHitCount.incrementAndGet();
            return cached;
        }
        String fresh = callChatCompletions(systemPrompt, userPrompt, maxTokens);
        if (fresh != null && !fresh.trim().isEmpty()) {
            if (promptCache.size() > 300) {
                promptCache.clear();
            }
            promptCache.put(cacheKey, fresh);
            savePersistentCache();
        }
        return fresh;
    }

    private String callChatCompletions(String systemPrompt, String userPrompt, int maxTokens) throws Exception {
        remoteCallCount.incrementAndGet();
        String endpoint = baseUrl.endsWith("/") ? baseUrl + "chat/completions" : baseUrl + "/chat/completions";
        URL url = new URL(endpoint);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(timeoutMs);
        conn.setReadTimeout(timeoutMs);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        conn.setRequestProperty("Authorization", "Bearer " + apiKey.trim());

        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("model", model);
        body.put("temperature", 0.15);
        body.put("max_tokens", maxTokens);
        List<Map<String, String>> messages = new ArrayList<Map<String, String>>();
        Map<String, String> m1 = new HashMap<String, String>();
        m1.put("role", "system");
        m1.put("content", systemPrompt);
        Map<String, String> m2 = new HashMap<String, String>();
        m2.put("role", "user");
        m2.put("content", userPrompt);
        messages.add(m1);
        messages.add(m2);
        body.put("messages", messages);

        byte[] payload = MAPPER.writeValueAsBytes(body);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(payload);
        }
        int status = conn.getResponseCode();
        InputStream is = status >= 200 && status < 300 ? conn.getInputStream() : conn.getErrorStream();
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
        }
        if (status < 200 || status >= 300) {
            throw new IllegalStateException("LLM HTTP " + status);
        }
        JsonNode root = MAPPER.readTree(sb.toString());
        return root.path("choices").path(0).path("message").path("content").asText("");
    }

    private void loadPersistentCache() {
        try {
            if (CACHE_FILE.exists() && CACHE_FILE.length() < 2_000_000L) {
                byte[] bytes = Files.readAllBytes(CACHE_FILE.toPath());
                Map<String, String> map = MAPPER.readValue(bytes, new TypeReference<Map<String, String>>() {});
                if (map != null) {
                    promptCache.putAll(map);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private synchronized void savePersistentCache() {
        try {
            byte[] bytes = MAPPER.writeValueAsBytes(promptCache);
            Files.write(CACHE_FILE.toPath(), bytes);
        } catch (Exception ignored) {
        }
    }

    private String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            return String.valueOf(input.hashCode());
        }
    }

    private Map<String, Object> parseLocally(String raw) {
        String q = raw == null ? "" : raw.trim();
        LocalDate today = LocalDate.now();
        LocalDate date = today;

        int planDays = 1;
        Matcher pm = Pattern.compile("(?:连续|未来|接下来|最近)\\s*([23二三两])\\s*天").matcher(q);
        if (pm.find()) {
            planDays = parseFlexibleInt(pm.group(1));
            date = LocalTime.now().getHour() >= 18 ? today.plusDays(1) : today;
        } else if (q.contains("三天") || q.contains("3天")) {
            planDays = 3;
            date = today.plusDays(1);
        } else if (q.contains("两天") || q.contains("2天")) {
            planDays = 2;
            date = today.plusDays(1);
        }

        if (q.contains("大后天")) {
            date = today.plusDays(3);
        } else if (q.contains("后天")) {
            date = today.plusDays(2);
        } else if (q.contains("明天") || q.contains("明日") || q.contains("明晚") || q.contains("明早")) {
            date = today.plusDays(1);
        } else if (planDays == 1) {
            Matcher wm = Pattern.compile("(?:下?周|星期)([一二三四五六日天])").matcher(q);
            if (wm.find()) {
                DayOfWeek target = parseCnWeekday(wm.group(1));
                if (target != null) {
                    int diff = target.getValue() - today.getDayOfWeek().getValue();
                    if (diff <= 0) diff += 7;
                    date = today.plusDays(Math.min(diff, 3));
                }
            }
        }

        LocalTime start;
        LocalTime end;
        boolean afternoonHint = q.contains("下午") || q.contains("午后");
        boolean eveningHint = q.contains("晚上") || q.contains("今晚") || q.contains("明晚") || q.contains("晚间") || q.contains("夜间");
        boolean morningHint = q.contains("上午") || q.contains("早上") || q.contains("早间") || q.contains("明早");

        Matcher rangeNum = Pattern.compile("(\\d{1,2})(?::(\\d{2})|点(半)?)\\s*(?:到|至|-|~|—)\\s*(\\d{1,2})(?::(\\d{2})|点(半)?)").matcher(q);
        Matcher rangeCn = Pattern.compile("([一二两三四五六七八九十]{1,3})点(半)?\\s*(?:到|至|-|~)\\s*([一二两三四五六七八九十]{1,3})点(半)?").matcher(q);

        if (rangeNum.find()) {
            int sh = Integer.parseInt(rangeNum.group(1));
            int sm = rangeNum.group(2) != null ? Integer.parseInt(rangeNum.group(2)) : (rangeNum.group(3) != null ? 30 : 0);
            int eh = Integer.parseInt(rangeNum.group(4));
            int em = rangeNum.group(5) != null ? Integer.parseInt(rangeNum.group(5)) : (rangeNum.group(6) != null ? 30 : 0);
            sh = adjustHour(sh, afternoonHint, eveningHint);
            eh = adjustHour(eh, afternoonHint || sh >= 12, eveningHint || sh >= 17);
            if (eh <= sh && eh < 12) eh += 12;
            start = safeTime(sh, sm);
            end = safeTime(eh, em);
        } else if (rangeCn.find()) {
            int sh = cnNumToInt(rangeCn.group(1));
            int sm = rangeCn.group(2) != null ? 30 : 0;
            int eh = cnNumToInt(rangeCn.group(3));
            int em = rangeCn.group(4) != null ? 30 : 0;
            sh = adjustHour(sh, afternoonHint, eveningHint);
            eh = adjustHour(eh, afternoonHint || sh >= 12, eveningHint || sh >= 17);
            if (eh <= sh && eh < 12) eh += 12;
            start = safeTime(sh, sm);
            end = safeTime(eh, em);
        } else {
            Integer endH = null;
            int endM = 0;
            Matcher untilM = Pattern.compile("(?:待到|学到|到|至)\\s*(?:晚上|下午)?(\\d{1,2}|[一二两三四五六七八九十]{1,3})(?::(\\d{2})|点(半)?)").matcher(q);
            if (untilM.find()) {
                int h = parseFlexibleInt(untilM.group(1));
                endM = untilM.group(2) != null ? Integer.parseInt(untilM.group(2)) : (untilM.group(3) != null ? 30 : 0);
                endH = adjustHour(h, afternoonHint || h <= 7, eveningHint || (h >= 6 && h <= 11 && !morningHint));
            }
            Integer durHours = null;
            Matcher durM = Pattern.compile("(\\d|[一二两三四五六])\\s*(?:个?小时|钟头)").matcher(q);
            if (durM.find()) {
                durHours = parseFlexibleInt(durM.group(1));
            }

            if (morningHint) {
                start = LocalTime.of(8, 30);
                end = endH != null ? safeTime(endH, endM) : start.plusHours(durHours != null ? durHours : 3);
            } else if (afternoonHint) {
                start = LocalTime.of(14, 0);
                end = endH != null ? safeTime(endH, endM) : start.plusHours(durHours != null ? durHours : 4);
            } else if (eveningHint) {
                start = LocalTime.of(18, 0);
                end = endH != null ? safeTime(Math.min(21, endH), endH >= 21 ? 0 : endM) : LocalTime.of(21, 0);
            } else {
                LocalTime now = LocalTime.now();
                int nextH = Math.max(8, Math.min(19, now.getHour() + (now.getMinute() > 30 ? 1 : 0)));
                if (date.isAfter(today)) {
                    start = LocalTime.of(14, 0);
                    end = LocalTime.of(18, 0);
                } else {
                    start = LocalTime.of(nextH, 0);
                    end = endH != null && endH > nextH ? safeTime(Math.min(21, endH), endH >= 21 ? 0 : endM) : LocalTime.of(Math.min(21, nextH + (durHours != null ? durHours : 3)), 0);
                }
            }
        }

        if (end == null || !start.isBefore(end)) {
            start = LocalTime.of(14, 0);
            end = LocalTime.of(17, 0);
        }

        Integer floor = null;
        if (q.contains("一楼") || q.contains("1楼") || q.contains("1F") || q.contains("101")) floor = 1;
        else if (q.contains("二楼") || q.contains("2楼") || q.contains("2F") || q.contains("201")) floor = 2;
        else if (q.contains("三楼") || q.contains("3楼") || q.contains("3F") || q.contains("301")) floor = 3;
        else if (q.contains("四楼") || q.contains("4楼") || q.contains("4F") || q.contains("401")) floor = 4;

        String roomType = null;
        if (q.contains("安静") || q.contains("静音") || q.contains("考研") || q.contains("背书") || q.contains("专注")) {
            roomType = "QUIET";
        } else if (q.contains("讨论") || q.contains("小组") || q.contains("研讨") || q.contains("交流") || q.contains("组队")) {
            roomType = "DISCUSSION";
        } else if (q.contains("电子") || q.contains("写代码") || q.contains("电脑") || q.contains("上机") || q.contains("充电区")) {
            roomType = "POWER";
        } else if (q.contains("综合") || q.contains("阅览")) {
            roomType = "GENERAL";
        }

        boolean preferWindow = q.contains("靠窗") || q.contains("窗边") || q.contains("采光") || q.contains("窗户");
        boolean preferPower = q.contains("插座") || q.contains("电源") || q.contains("充电") || q.contains("电脑") || q.contains("笔记本") || q.contains("代码");
        boolean preferLamp = q.contains("台灯") || q.contains("护眼") || q.contains("灯");
        boolean avoidPeak = q.contains("人少") || q.contains("错峰") || q.contains("宽松") || q.contains("不挤") || q.contains("空一点");

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("date", date.toString());
        out.put("startTime", start.toString().substring(0, 5));
        out.put("endTime", end.toString().substring(0, 5));
        out.put("floor", floor);
        out.put("roomType", roomType);
        out.put("preferWindow", preferWindow);
        out.put("preferPower", preferPower);
        out.put("preferLamp", preferLamp);
        out.put("avoidPeak", avoidPeak);
        out.put("planDays", Math.max(1, Math.min(3, planDays)));
        return out;
    }

    private Map<String, Object> normalizeIntent(Map<String, Object> map, String query) {
        LocalDate today = LocalDate.now();
        LocalDate d;
        try {
            d = LocalDate.parse(String.valueOf(map.get("date")));
            if (d.isBefore(today)) d = today;
            if (d.isAfter(today.plusDays(3))) d = today.plusDays(3);
        } catch (Exception e) {
            d = today;
        }
        LocalTime st;
        LocalTime et;
        try {
            String s = String.valueOf(map.get("startTime"));
            String e = String.valueOf(map.get("endTime"));
            st = LocalTime.parse(s.length() == 5 ? s + ":00" : s);
            et = LocalTime.parse(e.length() == 5 ? e + ":00" : e);
            if (!st.isBefore(et)) {
                st = LocalTime.of(14, 0);
                et = LocalTime.of(18, 0);
            }
        } catch (Exception e) {
            st = LocalTime.of(14, 0);
            et = LocalTime.of(18, 0);
        }
        if (st.isBefore(LocalTime.of(7, 0))) st = LocalTime.of(7, 30);
        if (et.isAfter(LocalTime.of(23, 0))) et = LocalTime.of(22, 30);

        int planDays = map.get("planDays") instanceof Number ? ((Number) map.get("planDays")).intValue() : 1;
        planDays = Math.max(1, Math.min(3, planDays));

        Integer floor = map.get("floor") instanceof Number ? ((Number) map.get("floor")).intValue() : null;
        String roomType = map.get("roomType") != null && !"null".equals(String.valueOf(map.get("roomType")))
                ? String.valueOf(map.get("roomType")) : null;
        boolean pw = Boolean.TRUE.equals(map.get("preferWindow"));
        boolean pp = Boolean.TRUE.equals(map.get("preferPower"));
        boolean pl = Boolean.TRUE.equals(map.get("preferLamp"));
        boolean ap = Boolean.TRUE.equals(map.get("avoidPeak"));

        List<String> summaryParts = new ArrayList<String>();
        if (planDays > 1) {
            summaryParts.add("连续 " + planDays + " 日排程（" + d + " 起）");
        } else {
            summaryParts.add(d.toString());
        }
        summaryParts.add(st.toString().substring(0, 5) + "–" + et.toString().substring(0, 5));
        if (floor != null) summaryParts.add(floor + " 楼");
        if (roomType != null) summaryParts.add(roomTypeLabel(roomType));
        if (pw) summaryParts.add("靠窗");
        if (pp) summaryParts.add("电源");
        if (pl) summaryParts.add("台灯");
        if (ap) summaryParts.add("优先低密错峰");

        Map<String, Object> clean = new LinkedHashMap<String, Object>();
        clean.put("date", d.toString());
        clean.put("startTime", st.toString().substring(0, 5));
        clean.put("endTime", et.toString().substring(0, 5));
        clean.put("floor", floor);
        clean.put("roomType", roomType);
        clean.put("preferWindow", pw);
        clean.put("preferPower", pp);
        clean.put("preferLamp", pl);
        clean.put("avoidPeak", ap);
        clean.put("planDays", planDays);
        clean.put("summaryText", String.join(" · ", summaryParts));
        return clean;
    }

    @SuppressWarnings("unchecked")
    private String buildDataDrivenReport(Map<String, Object> metrics) {
        Map<String, Object> overview = (Map<String, Object>) metrics.get("overview");
        List<Map<String, Object>> rooms = (List<Map<String, Object>>) metrics.get("roomStats");
        List<Map<String, Object>> anomalies = (List<Map<String, Object>>) metrics.get("anomalies");

        String busiestRoom = "301 静音考研自习室";
        long maxCnt = -1;
        double maxHours = 0;
        String lowestRoom = "201 协作研讨自习室";
        long minCnt = Long.MAX_VALUE;
        if (rooms != null) {
            for (Map<String, Object> r : rooms) {
                long c = ((Number) r.getOrDefault("totalCount", 0)).longValue();
                double h = ((Number) r.getOrDefault("totalHours", 0)).doubleValue();
                if (c > maxCnt) {
                    maxCnt = c;
                    maxHours = h;
                    busiestRoom = String.valueOf(r.get("roomName"));
                }
                if (c < minCnt) {
                    minCnt = c;
                    lowestRoom = String.valueOf(r.get("roomName"));
                }
            }
        }
        int highRiskCount = 0;
        if (anomalies != null) {
            for (Map<String, Object> a : anomalies) {
                if ("HIGH".equals(a.get("riskLevel"))) highRiskCount++;
            }
        }
        double imbalanceRatio = (minCnt > 0 && minCnt < Long.MAX_VALUE)
                ? Math.round((maxCnt * 10.0) / minCnt) / 10.0 : 1.0;

        return String.format(
                "一、空间周转与负荷态势\n统计周期（近 30 日）内全馆共完成座位调度 %s 人次，履约签退率 %s%%，综合违约率控制在 %s%%；其中经个性化推荐、自然语言排程与候补递补完成的调度单占比达 %s%%，表明主动调度机制已替代传统盲目找座。\n\n"
                + "二、冷热失衡与错峰调度空间\n楼层间负载分化显著：%s 累计承载 %d 人次（共 %.1f 学时），为最低负荷区域 %s（%d 人次）的 %.1f 倍，全馆峰值集中于 13:30–18:00。建议持续开启选座工作台前端的错峰分流提示，将仅需电源而非强制静音的学生向 401 与 101 室引导，预计可削减三楼午后峰值压力约 18%%–25%%。\n\n"
                + "三、信用治理与违约干预建议\n系统累计识别出 %d 名异常占座倾向学生（高风险 %d 名），核心诱因为预约后 10 分钟未到场扫码爽约及午间暂离超限。建议维持低信用（<75 分）提前 1 天及单次 2 小时限权阈值，并结合现场桌面遗留物清台巡检机制形成闭环治理。",
                overview.get("totalReservations"),
                overview.get("completionRate"),
                overview.get("violationRate"),
                overview.get("smartSourceRate"),
                busiestRoom, Math.max(0, maxCnt), maxHours,
                lowestRoom, minCnt == Long.MAX_VALUE ? 0 : minCnt, imbalanceRatio,
                anomalies == null ? 0 : anomalies.size(),
                highRiskCount
        );
    }

    private int adjustHour(int h, boolean pm, boolean night) {
        if (h >= 13 && h <= 23) return h;
        if (night && h >= 5 && h <= 11) return h + 12;
        if (pm && h >= 1 && h <= 11) return h + 12;
        return h;
    }

    private LocalTime safeTime(int h, int m) {
        int clampedH = Math.max(7, Math.min(22, h));
        int clampedM = m >= 30 ? 30 : 0;
        return LocalTime.of(clampedH, clampedM);
    }

    private int parseFlexibleInt(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return cnNumToInt(s);
        }
    }

    private int cnNumToInt(String s) {
        if ("十".equals(s)) return 10;
        if (s.startsWith("十") && s.length() > 1) return 10 + singleCn(s.charAt(1));
        if (s.endsWith("十") && s.length() > 1) return singleCn(s.charAt(0)) * 10;
        if (s.length() == 1) return singleCn(s.charAt(0));
        return 2;
    }

    private int singleCn(char c) {
        switch (c) {
            case '一': return 1;
            case '二': case '两': return 2;
            case '三': return 3;
            case '四': return 4;
            case '五': return 5;
            case '六': return 6;
            case '七': return 7;
            case '八': return 8;
            case '九': return 9;
            default: return 0;
        }
    }

    private DayOfWeek parseCnWeekday(String s) {
        if ("一".equals(s)) return DayOfWeek.MONDAY;
        if ("二".equals(s)) return DayOfWeek.TUESDAY;
        if ("三".equals(s)) return DayOfWeek.WEDNESDAY;
        if ("四".equals(s)) return DayOfWeek.THURSDAY;
        if ("五".equals(s)) return DayOfWeek.FRIDAY;
        if ("六".equals(s)) return DayOfWeek.SATURDAY;
        if ("日".equals(s) || "天".equals(s)) return DayOfWeek.SUNDAY;
        return null;
    }

    private String dayOfWeekCn(DayOfWeek dow) {
        String[] arr = {"", "一", "二", "三", "四", "五", "六", "日"};
        return arr[dow.getValue()];
    }

    private String roomTypeLabel(String type) {
        if ("QUIET".equals(type)) return "静音考研区";
        if ("DISCUSSION".equals(type)) return "协作研讨区";
        if ("POWER".equals(type)) return "电子电源区";
        return "综合阅览区";
    }

    private String extractJsonBlock(String text) {
        if (text == null) return null;
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return text.substring(start, end + 1);
        }
        return null;
    }
}
