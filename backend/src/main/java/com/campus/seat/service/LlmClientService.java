package com.campus.seat.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class LlmClientService {
    private static final Logger log = LoggerFactory.getLogger(LlmClientService.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Value("${app.llm.enabled:true}")
    private boolean llmEnabled;

    @Value("${app.llm.base-url:https://api.deepseek.com/v1}")
    private String baseUrl;

    @Value("${app.llm.api-key:}")
    private String apiKey;

    @Value("${app.llm.model:deepseek-chat}")
    private String model;

    @Value("${app.llm.timeout-ms:12000}")
    private int timeoutMs;

    public boolean isExternalLlmConfigured() {
        return llmEnabled && apiKey != null && !apiKey.trim().isEmpty();
    }

    /**
     * 将自然语言预约需求解析为严格结构化参数（大模型 API 优先，未配置 Key 或超时自动降级至本地语义解析器）
     */
    public Map<String, Object> parseBookingIntent(String query) {
        LocalDate today = LocalDate.now();
        if (isExternalLlmConfigured()) {
            try {
                String systemPrompt = "你是校园自习座位预约系统的语义槽位抽取器。今天日期是 " + today
                        + "（星期" + dayOfWeekCn(today.getDayOfWeek()) + "）。"
                        + "请仅输出合法JSON，不要Markdown代码块或多余解释。字段严格如下："
                        + "{\"date\":\"YYYY-MM-DD\",\"startTime\":\"HH:mm\",\"endTime\":\"HH:mm\","
                        + "\"floor\":null或整数1-4,\"roomType\":null或QUIET/GENERAL/DISCUSSION/POWER,"
                        + "\"preferWindow\":true/false,\"preferPower\":true/false,\"preferLamp\":true/false,"
                        + "\"intentSummary\":\"简短中文意图总结\"}。"
                        + "若未说明日期默认今天；未说明时间默认合理最近2-4小时；绝不编造座位号。";
                String content = callChatCompletions(systemPrompt, query);
                String jsonStr = extractJsonBlock(content);
                if (jsonStr != null) {
                    Map<String, Object> parsed = MAPPER.readValue(jsonStr, new TypeReference<Map<String, Object>>() {});
                    parsed.put("engineMode", "LLM_API");
                    parsed.put("modelName", model);
                    return normalizeIntent(parsed, query);
                }
            } catch (Exception ex) {
                log.warn("External LLM parse failed, falling back to local semantic parser: {}", ex.getMessage());
            }
        }
        Map<String, Object> local = parseLocally(query);
        local.put("engineMode", "LOCAL_SEMANTIC_FALLBACK");
        local.put("modelName", "Local-CN-SlotParser-v1");
        return normalizeIntent(local, query);
    }

    /**
     * 根据真实运营数据生成管理周报与调度建议
     */
    public Map<String, Object> generateAdminReport(Map<String, Object> metrics) {
        if (isExternalLlmConfigured()) {
            try {
                String systemPrompt = "你是高校图书馆自习空间运营分析助手。请根据给定的真实统计JSON，输出一份300-450字的中文运营周报与调度建议，"
                        + "分为「整体运行态势」「空间与时段热点」「违约风控与改进建议」三段，语言平实专业，严禁使用营销套话和Emoji，只引用给定数据。";
                String content = callChatCompletions(systemPrompt, MAPPER.writeValueAsString(metrics));
                if (content != null && !content.trim().isEmpty()) {
                    Map<String, Object> out = new LinkedHashMap<String, Object>();
                    out.put("engineMode", "LLM_API");
                    out.put("modelName", model);
                    out.put("report", content.trim());
                    return out;
                }
            } catch (Exception ex) {
                log.warn("External LLM report failed, falling back to data-driven generator: {}", ex.getMessage());
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("engineMode", "DATA_DRIVEN_TEMPLATE");
        out.put("modelName", "Local-Analytics-Synthesizer");
        out.put("report", buildDataDrivenReport(metrics));
        return out;
    }

    private String callChatCompletions(String systemPrompt, String userPrompt) throws Exception {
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
        body.put("temperature", 0.2);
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
            throw new IllegalStateException("LLM HTTP " + status + ": " + sb);
        }
        JsonNode root = MAPPER.readTree(sb.toString());
        return root.path("choices").path(0).path("message").path("content").asText("");
    }

    private Map<String, Object> parseLocally(String raw) {
        String q = raw == null ? "" : raw.trim();
        LocalDate today = LocalDate.now();
        LocalDate date = today;

        // 1. 日期识别
        if (q.contains("后天")) {
            date = today.plusDays(2);
        } else if (q.contains("明天") || q.contains("明日")) {
            date = today.plusDays(1);
        } else if (q.contains("大后天")) {
            date = today.plusDays(3);
        } else {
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

        // 2. 时段识别
        LocalTime start = null;
        LocalTime end = null;
        boolean afternoonHint = q.contains("下午") || q.contains("午后");
        boolean eveningHint = q.contains("晚上") || q.contains("今晚") || q.contains("明晚") || q.contains("晚间") || q.contains("夜间");
        boolean morningHint = q.contains("上午") || q.contains("早上") || q.contains("早间");

        // 匹配 "14:00-18:00" 或 "两点到六点" 或 "14点到17点半"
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
            // 匹配 "待到六点" / "到18点" 或 "两点开始待3小时"
            Integer endH = null;
            Integer endM = 0;
            Matcher untilM = Pattern.compile("(?:待到|学到|到|至)\\s*(?:晚上|下午)?(\\d{1,2}|[一二两三四五六七八九十]{1,3})(?::(\\d{2})|点(半)?)").matcher(q);
            if (untilM.find()) {
                int h = parseFlexibleInt(untilM.group(1));
                endM = untilM.group(2) != null ? Integer.parseInt(untilM.group(2)) : (untilM.group(3) != null ? 30 : 0);
                endH = adjustHour(h, afternoonHint || h <= 7, eveningHint || h >= 6 && h <= 11 && !morningHint);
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
                start = LocalTime.of(18, 30);
                end = endH != null ? safeTime(endH, endM) : start.plusHours(durHours != null ? durHours : 3);
            } else {
                LocalTime now = LocalTime.now();
                int nextH = Math.max(8, Math.min(20, now.getHour() + (now.getMinute() > 30 ? 1 : 0)));
                if (date.isAfter(today)) {
                    start = LocalTime.of(14, 0);
                    end = LocalTime.of(18, 0);
                } else {
                    start = LocalTime.of(nextH, 0);
                    end = endH != null && endH > nextH ? safeTime(endH, endM) : LocalTime.of(Math.min(22, nextH + (durHours != null ? durHours : 3)), 0);
                }
            }
        }

        if (end == null || !start.isBefore(end)) {
            start = LocalTime.of(14, 0);
            end = LocalTime.of(17, 0);
        }

        // 3. 楼层与分区识别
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
        boolean preferPower = q.contains("插座") || q.contains("电源") || q.contains("充电") || q.contains("电脑") || q.contains("笔记本");
        boolean preferLamp = q.contains("台灯") || q.contains("护眼") || q.contains("灯");

        List<String> tags = new ArrayList<String>();
        tags.add(date.toString() + " " + start.toString().substring(0, 5) + "-" + end.toString().substring(0, 5));
        if (floor != null) tags.add(floor + "楼");
        if (roomType != null) tags.add(roomTypeLabel(roomType));
        if (preferWindow) tags.add("靠窗");
        if (preferPower) tags.add("有电源插座");
        if (preferLamp) tags.add("配护眼台灯");

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("date", date.toString());
        out.put("startTime", start.toString().substring(0, 5));
        out.put("endTime", end.toString().substring(0, 5));
        out.put("floor", floor);
        out.put("roomType", roomType);
        out.put("preferWindow", preferWindow);
        out.put("preferPower", preferPower);
        out.put("preferLamp", preferLamp);
        out.put("intentSummary", "已提取需求：" + String.join(" · ", tags));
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

        map.put("date", d.toString());
        map.put("startTime", st.toString().substring(0, 5));
        map.put("endTime", et.toString().substring(0, 5));
        map.put("originalQuery", query);
        return map;
    }

    @SuppressWarnings("unchecked")
    private String buildDataDrivenReport(Map<String, Object> metrics) {
        Map<String, Object> overview = (Map<String, Object>) metrics.get("overview");
        List<Map<String, Object>> rooms = (List<Map<String, Object>>) metrics.get("roomStats");
        List<Map<String, Object>> anomalies = (List<Map<String, Object>>) metrics.get("anomalies");

        String busiestRoom = "301 静音考研自习室";
        long maxCnt = -1;
        String lowestRoom = "201 协作研讨自习室";
        long minCnt = Long.MAX_VALUE;
        if (rooms != null) {
            for (Map<String, Object> r : rooms) {
                long c = ((Number) r.getOrDefault("totalCount", 0)).longValue();
                if (c > maxCnt) {
                    maxCnt = c;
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
        return String.format(
                "一、整体运行态势\n近 30 天系统累计处理有效预约 %s 人次，整体守约完成率 %s%%，违约率 %s%%；通过个性化推荐、自然语言预约与候补补位完成的智能预约占比达 %s%%，说明智能选座功能已在学生日常使用中形成稳定渗透。\n\n"
                + "二、空间与时段热点\n各楼层负荷呈现明显分化：%s 需求最为集中（累计 %d 人次），下午 13:30–18:00 为全馆高峰窗口；相对而言 %s 利用率偏低（累计 %d 人次）。建议在高峰时段通过前端拥挤度预警引导非静音需求学生分流至低负荷自习室，并优先保障 301/401 区域电源插座完好率。\n\n"
                + "三、违约风控与改进建议\n当前共识别出 %d 名异常占座风险学生（其中高风险 %d 名），主要集中在预约后超时未签到与暂离超时两类行为。建议保持 15 分钟未签到自动释放与 30 分钟暂离上限策略，对高风险账号落实低信用限权，并及时审核待处理申诉以维持规则公信力。",
                overview.get("totalReservations"),
                overview.get("completionRate"),
                overview.get("violationRate"),
                overview.get("smartSourceRate"),
                busiestRoom, Math.max(0, maxCnt),
                lowestRoom, minCnt == Long.MAX_VALUE ? 0 : minCnt,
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
        if (s.startsWith("十")) return 10 + singleCn(s.charAt(1));
        if (s.endsWith("十")) return singleCn(s.charAt(0)) * 10;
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
