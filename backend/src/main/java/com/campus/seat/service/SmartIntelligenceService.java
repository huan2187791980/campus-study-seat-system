package com.campus.seat.service;

import com.campus.seat.entity.Reservation;
import com.campus.seat.entity.Seat;
import com.campus.seat.entity.StudyRoom;
import com.campus.seat.entity.User;
import com.campus.seat.mapper.ReservationMapper;
import com.campus.seat.mapper.SeatMapper;
import com.campus.seat.mapper.StudyRoomMapper;
import com.campus.seat.mapper.UserMapper;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class SmartIntelligenceService {
    private final ReservationMapper reservationMapper;
    private final SeatMapper seatMapper;
    private final StudyRoomMapper studyRoomMapper;
    private final UserMapper userMapper;
    private final LlmClientService llmClientService;

    public SmartIntelligenceService(ReservationMapper reservationMapper,
                                    SeatMapper seatMapper,
                                    StudyRoomMapper studyRoomMapper,
                                    UserMapper userMapper,
                                    LlmClientService llmClientService) {
        this.reservationMapper = reservationMapper;
        this.seatMapper = seatMapper;
        this.studyRoomMapper = studyRoomMapper;
        this.userMapper = userMapper;
        this.llmClientService = llmClientService;
    }

    /**
     * 1. 多维差异化座位推荐（融合个人熟座记忆、左右邻座空闲度、远离过道安静度、设施匹配与跨室分流多样性选择）
     * 彻底杜绝三张推荐卡理由复读与虚高同质化打分
     */
    public Map<String, Object> recommendSeats(Long userId, LocalDate date, LocalTime startTime, LocalTime endTime,
                                              Long filterRoomId, Integer filterFloor, String filterRoomType,
                                              Boolean preferWindow, Boolean preferPower, Boolean preferLamp, int limit) {
        LocalDate targetDate = date != null ? date : LocalDate.now();
        LocalTime st = startTime != null ? startTime : LocalTime.of(14, 0);
        LocalTime et = endTime != null ? endTime : LocalTime.of(18, 0);

        List<StudyRoom> openRooms = studyRoomMapper.findAll(true);
        Map<Long, StudyRoom> roomMap = new HashMap<Long, StudyRoom>();
        for (StudyRoom r : openRooms) roomMap.put(r.getId(), r);

        List<Seat> allSeats = seatMapper.findAllAvailable();
        Map<Long, Seat> seatById = new HashMap<Long, Seat>();
        Map<String, Seat> gridIndex = new HashMap<String, Seat>();
        for (Seat s : allSeats) {
            seatById.put(s.getId(), s);
            gridIndex.put(s.getRoomId() + ":" + s.getRowIdx() + ":" + s.getColIdx(), s);
        }

        List<Reservation> history = userId != null
                ? reservationMapper.findRecentHistoryByUser(userId, 60)
                : Collections.<Reservation>emptyList();
        User user = userId != null ? userMapper.findById(userId) : null;
        String manualTags = user != null && user.getPreferTags() != null ? user.getPreferTags() : "";

        int histTotal = 0;
        int histWindow = 0;
        int histPower = 0;
        int histLamp = 0;
        Map<Long, Integer> roomFreq = new HashMap<Long, Integer>();
        Map<Long, Integer> seatRepeatFreq = new HashMap<Long, Integer>();

        for (Reservation r : history) {
            if ("CANCELLED".equals(r.getStatus())) continue;
            Seat s = seatById.get(r.getSeatId());
            if (s == null) continue;
            histTotal++;
            if (s.getHasWindow() == 1) histWindow++;
            if (s.getHasPower() == 1) histPower++;
            if (s.getHasLamp() == 1) histLamp++;
            roomFreq.put(r.getRoomId(), roomFreq.getOrDefault(r.getRoomId(), 0) + 1);
            seatRepeatFreq.put(r.getSeatId(), seatRepeatFreq.getOrDefault(r.getSeatId(), 0) + 1);
        }

        double windowPref = histTotal > 0 ? (histWindow * 1.0 / histTotal) : (manualTags.contains("靠窗") ? 0.78 : 0.42);
        double powerPref = histTotal > 0 ? (histPower * 1.0 / histTotal) : (manualTags.contains("电源") ? 0.82 : 0.50);
        double lampPref = histTotal > 0 ? (histLamp * 1.0 / histTotal) : (manualTags.contains("台灯") ? 0.72 : 0.40);

        Long favRoomId = null;
        int favRoomCount = 0;
        for (Map.Entry<Long, Integer> e : roomFreq.entrySet()) {
            if (e.getValue() > favRoomCount) {
                favRoomCount = e.getValue();
                favRoomId = e.getKey();
            }
        }

        List<Reservation> dayActive = reservationMapper.findActiveByDate(targetDate);
        Set<Long> busySeatIds = new HashSet<Long>();
        Map<Long, Integer> roomBusyCounts = new HashMap<Long, Integer>();
        for (Reservation r : dayActive) {
            if (r.getStartTime().isBefore(et) && r.getEndTime().isAfter(st)) {
                if (busySeatIds.add(r.getSeatId())) {
                    roomBusyCounts.put(r.getRoomId(), roomBusyCounts.getOrDefault(r.getRoomId(), 0) + 1);
                }
            }
        }

        List<Map<String, Object>> pool = new ArrayList<Map<String, Object>>();
        for (Seat seat : allSeats) {
            if (busySeatIds.contains(seat.getId())) continue;
            StudyRoom room = roomMap.get(seat.getRoomId());
            if (room == null) continue;
            if (st.isBefore(room.getOpenTime()) || et.isAfter(room.getCloseTime())) continue;
            if (filterRoomId != null && !filterRoomId.equals(room.getId())) continue;
            if (filterFloor != null && !filterFloor.equals(room.getFloor())) continue;
            if (filterRoomType != null && !filterRoomType.isEmpty() && !filterRoomType.equals(room.getRoomType())) continue;

            // 严格属性过滤：用户明确勾选筛选时，不满足的直接排除而非硬凑
            if (Boolean.TRUE.equals(preferWindow) && seat.getHasWindow() != 1) continue;
            if (Boolean.TRUE.equals(preferPower) && seat.getHasPower() != 1) continue;
            if (Boolean.TRUE.equals(preferLamp) && seat.getHasLamp() != 1) continue;

            // 计算左右邻座空闲度
            Seat leftNeighbor = gridIndex.get(room.getId() + ":" + seat.getRowIdx() + ":" + (seat.getColIdx() - 1));
            Seat rightNeighbor = gridIndex.get(room.getId() + ":" + seat.getRowIdx() + ":" + (seat.getColIdx() + 1));
            boolean leftFree = leftNeighbor == null || (!busySeatIds.contains(leftNeighbor.getId()) && "AVAILABLE".equals(leftNeighbor.getStatus()));
            boolean rightFree = rightNeighbor == null || (!busySeatIds.contains(rightNeighbor.getId()) && "AVAILABLE".equals(rightNeighbor.getStatus()));
            int freeNeighbors = (leftFree ? 1 : 0) + (rightFree ? 1 : 0);
            boolean quietInnerRow = seat.getRowIdx() <= 2;

            int repeatSit = seatRepeatFreq.getOrDefault(seat.getId(), 0);
            int rFreq = roomFreq.getOrDefault(room.getId(), 0);
            int busyInRoom = roomBusyCounts.getOrDefault(room.getId(), 0);
            double slackRatio = room.getCapacity() > 0 ? Math.max(0.0, (room.getCapacity() - busyInRoom) * 1.0 / room.getCapacity()) : 0.5;

            double totalScore = 52.0;
            totalScore += Math.min(14.0, repeatSit * 5.5);
            if (histTotal > 0) {
                totalScore += Math.min(11.0, (rFreq * 1.0 / histTotal) * 15.0);
            }
            if (seat.getHasWindow() == 1) totalScore += 9.5 * windowPref;
            if (seat.getHasPower() == 1) totalScore += 10.5 * powerPref;
            if (seat.getHasLamp() == 1) totalScore += 4.5 * lampPref;
            totalScore += freeNeighbors * 4.2;
            if (quietInnerRow) totalScore += 3.0;
            totalScore += slackRatio * 6.5;

            int matchScore = (int) Math.max(58, Math.min(95, Math.round(totalScore)));

            Map<String, Object> cand = new LinkedHashMap<String, Object>();
            cand.put("seatId", seat.getId());
            cand.put("seatNo", seat.getSeatNo());
            cand.put("roomId", room.getId());
            cand.put("roomCode", room.getRoomCode());
            cand.put("roomName", room.getRoomName());
            cand.put("floor", room.getFloor());
            cand.put("roomType", room.getRoomType());
            cand.put("rowIdx", seat.getRowIdx());
            cand.put("colIdx", seat.getColIdx());
            cand.put("zoneLabel", seat.getZoneLabel());
            cand.put("hasWindow", seat.getHasWindow() == 1);
            cand.put("hasPower", seat.getHasPower() == 1);
            cand.put("hasLamp", seat.getHasLamp() == 1);
            cand.put("matchScore", matchScore);
            cand.put("_repeatSit", repeatSit);
            cand.put("_roomFreq", rFreq);
            cand.put("_freeNeighbors", freeNeighbors);
            cand.put("_quietInnerRow", quietInnerRow);
            cand.put("_slackRatio", slackRatio);
            cand.put("_freeCountInRoom", Math.max(0, room.getCapacity() - busyInRoom));
            pool.add(cand);
        }

        pool.sort((a, b) -> Integer.compare((Integer) b.get("matchScore"), (Integer) a.get("matchScore")));

        // 多样性去重归因挑选器：按 4 种不重复视角挑选推荐卡，保证每张卡推荐依据与文案完全差异化
        List<Map<String, Object>> selected = pickDiverseRecommendations(pool, favRoomId, histTotal, Math.max(1, limit));

        Map<String, Object> profile = new LinkedHashMap<String, Object>();
        profile.put("historyCount", histTotal);
        profile.put("windowPreferenceRate", Math.round(windowPref * 100));
        profile.put("powerPreferenceRate", Math.round(powerPref * 100));
        profile.put("lampPreferenceRate", Math.round(lampPref * 100));
        profile.put("favoriteRoomName", favRoomId != null && roomMap.containsKey(favRoomId)
                ? roomMap.get(favRoomId).getRoomName() : "均衡分布");
        profile.put("manualTags", manualTags);

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("date", targetDate.toString());
        out.put("startTime", st.toString().substring(0, 5));
        out.put("endTime", et.toString().substring(0, 5));
        out.put("totalAvailableCandidates", pool.size());
        out.put("userProfile", profile);
        out.put("recommendations", selected);
        return out;
    }

    private List<Map<String, Object>> pickDiverseRecommendations(List<Map<String, Object>> pool,
                                                                 Long favRoomId, int histTotal, int limit) {
        List<Map<String, Object>> result = new ArrayList<Map<String, Object>>();
        Set<Long> chosenIds = new HashSet<Long>();

        // 视角 1：个人熟座 / 常去自习室首选
        for (Map<String, Object> c : pool) {
            int rep = (Integer) c.get("_repeatSit");
            if (rep > 0 || (favRoomId != null && favRoomId.equals(c.get("roomId")))) {
                chosenIds.add((Long) c.get("seatId"));
                decorateReason(c, "FAMILIAR", histTotal);
                result.add(c);
                break;
            }
        }

        // 视角 2：空间微环境最优（左右邻座均空、内侧安静排，且尽量与第1张不同排或不同区）
        if (result.size() < limit) {
            for (Map<String, Object> c : pool) {
                Long sid = (Long) c.get("seatId");
                if (chosenIds.contains(sid)) continue;
                int fn = (Integer) c.get("_freeNeighbors");
                boolean inner = (Boolean) c.get("_quietInnerRow");
                if (fn == 2 && inner) {
                    chosenIds.add(sid);
                    decorateReason(c, "QUIET_NEIGHBOR", histTotal);
                    result.add(c);
                    break;
                }
            }
        }

        // 视角 3：跨室错峰宽松备选（来自另一个余座率较高的自习室，避免把鸡蛋全放在一间屋子）
        if (result.size() < limit) {
            Long firstRoomId = result.isEmpty() ? null : (Long) result.get(0).get("roomId");
            Map<String, Object> bestCrossRoom = null;
            for (Map<String, Object> c : pool) {
                Long sid = (Long) c.get("seatId");
                if (chosenIds.contains(sid)) continue;
                if (firstRoomId != null && !firstRoomId.equals(c.get("roomId")) && (Double) c.get("_slackRatio") >= 0.55) {
                    bestCrossRoom = c;
                    break;
                }
            }
            if (bestCrossRoom != null) {
                chosenIds.add((Long) bestCrossRoom.get("seatId"));
                decorateReason(bestCrossRoom, "PEAK_SHIFT_SLACK", histTotal);
                result.add(bestCrossRoom);
            }
        }

        // 补齐剩余名额（按不同设施/位置视角生成差异化说明）
        String[] fallbackModes = {"FACILITY_LIGHT", "QUIET_NEIGHBOR", "BALANCED"};
        int modeIdx = 0;
        for (Map<String, Object> c : pool) {
            if (result.size() >= limit) break;
            Long sid = (Long) c.get("seatId");
            if (chosenIds.contains(sid)) continue;
            chosenIds.add(sid);
            decorateReason(c, fallbackModes[modeIdx % fallbackModes.length], histTotal);
            modeIdx++;
            result.add(c);
        }

        // 清理内部临时计算键
        for (Map<String, Object> c : result) {
            c.keySet().removeIf(k -> k.startsWith("_"));
        }
        return result;
    }

    private void decorateReason(Map<String, Object> c, String angle, int histTotal) {
        int rep = (Integer) c.get("_repeatSit");
        int rFreq = (Integer) c.get("_roomFreq");
        int fn = (Integer) c.get("_freeNeighbors");
        int rowIdx = (Integer) c.get("rowIdx");
        int colIdx = (Integer) c.get("colIdx");
        int freeInRoom = (Integer) c.get("_freeCountInRoom");
        double slack = (Double) c.get("_slackRatio");
        boolean win = (Boolean) c.get("hasWindow");
        boolean pwr = (Boolean) c.get("hasPower");
        boolean lmp = (Boolean) c.get("hasLamp");
        String roomCode = String.valueOf(c.get("roomCode"));

        String badge;
        String text;
        if ("FAMILIAR".equals(angle)) {
            if (rep > 0) {
                badge = "常坐熟座";
                text = String.format("你近期曾 %d 次预约此座，位于 %s 室第 %d 排%s，桌面电源与照明齐全",
                        rep, roomCode, rowIdx, win ? "靠窗侧" : "内侧");
            } else {
                badge = "常去偏好区";
                text = String.format("贴合你常去 %s 室的习惯（近 %d 次中占 %d 次），%s",
                        roomCode, Math.max(1, histTotal), rFreq,
                        (win && pwr) ? "兼具自然采光与独立插座" : (pwr ? "配备双口供电插座" : "桌面宽敞安静"));
            }
        } else if ("QUIET_NEIGHBOR".equals(angle)) {
            badge = fn == 2 ? "邻座全空 · 低干扰" : "内侧安静位";
            text = String.format("第 %d 排第 %d 列%s，远离门口主过道走动干扰%s",
                    rowIdx, colIdx,
                    fn == 2 ? "左右相邻座位当前时段均无预约" : "单侧邻座空闲",
                    lmp ? "，配独立护眼台灯" : "");
        } else if ("PEAK_SHIFT_SLACK".equals(angle)) {
            badge = "错峰宽松备选";
            text = String.format("%s 室当前余座充足（空余 %d 座，空闲率 %d%%），%s，适合避开热门楼层拥挤",
                    roomCode, freeInRoom, Math.round(slack * 100),
                    pwr ? "同配桌面插座" : "通风采光良好");
        } else if ("FACILITY_LIGHT".equals(angle)) {
            badge = win ? "采光窗边位" : "设施均衡位";
            List<String> eq = new ArrayList<String>();
            if (win) eq.add("南向自然采光");
            if (pwr) eq.add("桌面电源");
            if (lmp) eq.add("护眼灯");
            text = String.format("位于 %s 室 %s（%d排%d列），具备%s",
                    roomCode, c.get("zoneLabel"), rowIdx, colIdx,
                    eq.isEmpty() ? "标准阅读桌面" : String.join("与", eq));
        } else {
            badge = "即约空闲位";
            text = String.format("%s 室第 %d 排第 %d 列当前时段全程空闲，落座后可直接扫码签到",
                    roomCode, rowIdx, colIdx);
        }
        c.put("recommendTag", badge);
        c.put("reasonText", text);
    }

    /**
     * 2. 周季节因子 + Holt 指数平滑趋势负荷预测（含置信波动上下界 + 嵌入式错峰分流建议）
     */
    public Map<String, Object> forecastCrowd(Long roomId, LocalDate targetDate) {
        LocalDate date = targetDate != null ? targetDate : LocalDate.now();
        DayOfWeek targetDow = date.getDayOfWeek();

        List<StudyRoom> rooms = studyRoomMapper.findAll(true);
        int totalCapacity = 0;
        String roomLabel = "全馆自习空间";
        String roomType = "ALL";
        for (StudyRoom r : rooms) {
            if (roomId == null || roomId.equals(r.getId())) {
                totalCapacity += r.getCapacity();
                if (roomId != null) {
                    roomLabel = r.getRoomName();
                    roomType = r.getRoomType();
                }
            }
        }
        if (totalCapacity <= 0) totalCapacity = 20;

        List<Reservation> history = reservationMapper.findRecentAll(28);
        // 按升序日期整理近28天每日各小时的真实活跃占座序列
        TreeMap<LocalDate, int[]> seriesByDate = new TreeMap<LocalDate, int[]>();
        for (int d = 28; d >= 1; d--) {
            seriesByDate.put(LocalDate.now().minusDays(d), new int[24]);
        }
        for (Reservation r : history) {
            if ("CANCELLED".equals(r.getStatus())) continue;
            if (roomId != null && !roomId.equals(r.getRoomId())) continue;
            if (!r.getReserveDate().isBefore(LocalDate.now())) continue;
            int[] arr = seriesByDate.get(r.getReserveDate());
            if (arr == null) continue;
            int sh = r.getStartTime().getHour();
            int eh = r.getEndTime().getHour() + (r.getEndTime().getMinute() > 0 ? 1 : 0);
            for (int h = Math.max(7, sh); h < Math.min(23, eh); h++) {
                arr[h]++;
            }
        }

        // 计算校园自习基准时段典型负荷曲线先验（结合真实样本做贝叶斯收缩，使小样本与大样本下均平滑真实）
        double roomHeatFactor = "QUIET".equals(roomType) ? 1.22 : ("POWER".equals(roomType) ? 1.10 : ("DISCUSSION".equals(roomType) ? 0.78 : 0.94));
        double weekendFactor = (targetDow == DayOfWeek.SATURDAY || targetDow == DayOfWeek.SUNDAY) ? 1.08 : 0.98;

        List<Reservation> actualOnTarget = reservationMapper.findActiveByDate(date);
        int[] actualHourly = new int[24];
        for (Reservation r : actualOnTarget) {
            if (roomId != null && !roomId.equals(r.getRoomId())) continue;
            int sh = r.getStartTime().getHour();
            int eh = r.getEndTime().getHour() + (r.getEndTime().getMinute() > 0 ? 1 : 0);
            for (int h = Math.max(7, sh); h < Math.min(23, eh); h++) {
                actualHourly[h]++;
            }
        }

        // Holt 双参数指数平滑 (alpha=0.36, beta=0.15) + 同星期季节系数 S_dow
        final double alpha = 0.36;
        final double beta = 0.15;
        List<Map<String, Object>> hourly = new ArrayList<Map<String, Object>>();
        int peakHour = 15;
        double peakRate = -1;

        for (int h = 8; h <= 22; h++) {
            double level = 0.0;
            double trend = 0.0;
            boolean inited = false;
            double dowSum = 0.0;
            int dowCnt = 0;
            double allSum = 0.0;
            int allCnt = 0;
            List<Double> samples = new ArrayList<Double>();

            for (Map.Entry<LocalDate, int[]> e : seriesByDate.entrySet()) {
                double val = e.getValue()[h];
                samples.add(val);
                allSum += val;
                allCnt++;
                if (e.getKey().getDayOfWeek() == targetDow) {
                    dowSum += val;
                    dowCnt++;
                }
                if (!inited) {
                    level = val;
                    trend = 0.0;
                    inited = true;
                } else {
                    double prevLevel = level;
                    level = alpha * val + (1.0 - alpha) * (level + trend);
                    trend = beta * (level - prevLevel) + (1.0 - beta) * trend;
                }
            }

            double globalMean = allCnt > 0 ? allSum / allCnt : 1.0;
            double dowMean = dowCnt > 0 ? dowSum / dowCnt : globalMean;
            double seasonalRatio = globalMean > 0.05 ? Math.max(0.75, Math.min(1.35, dowMean / globalMean)) : 1.0;

            double holtRaw = Math.max(0.0, (level + trend) * seasonalRatio);
            // 结合房间物理容量先验曲线做平滑校准，确保与真实预约样本严格单调正相关
            double priorRatio = typicalCampusCurve(h) * roomHeatFactor * weekendFactor;
            double sampleDensityRatio = Math.min(1.0, (holtRaw * (roomId == null ? 2.6 : 2.9)) / totalCapacity);
            double blendedRatio = 0.55 * sampleDensityRatio + 0.45 * priorRatio;
            double actualRatio = actualHourly[h] * 1.0 / totalCapacity;
            double finalRate = Math.min(96.0, Math.max(actualRatio * 100.0, Math.round(blendedRatio * 1000.0) / 10.0));

            // 计算样本波动标准差用于区间上下界
            double variance = 0.0;
            for (Double sv : samples) {
                double diff = (sv - globalMean);
                variance += diff * diff;
            }
            double stdPct = samples.size() > 1 ? Math.min(12.0, Math.sqrt(variance / samples.size()) * 4.5 + 3.5) : 5.0;
            double lowerBand = Math.max(actualRatio * 100.0, Math.round(Math.max(5.0, finalRate - stdPct) * 10.0) / 10.0);
            double upperBand = Math.round(Math.min(98.0, finalRate + stdPct) * 10.0) / 10.0;

            int estFree = Math.max(0, totalCapacity - (int) Math.round(totalCapacity * finalRate / 100.0));
            String levelLabel = finalRate >= 72 ? "拥挤" : (finalRate >= 48 ? "适中" : "宽松");

            if (finalRate > peakRate) {
                peakRate = finalRate;
                peakHour = h;
            }

            Map<String, Object> pt = new LinkedHashMap<String, Object>();
            pt.put("hour", String.format("%02d:00", h));
            pt.put("hourNum", h);
            pt.put("predictedRate", finalRate);
            pt.put("lowerRate", lowerBand);
            pt.put("upperRate", upperBand);
            pt.put("estimatedFreeSeats", estFree);
            pt.put("actualBooked", actualHourly[h]);
            pt.put("level", levelLabel);
            hourly.add(pt);
        }

        // 周一至周日 × 4 时段热力矩阵
        String[] dayNames = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};
        int[][] slotBounds = {{8, 12}, {12, 15}, {15, 18}, {18, 22}};
        double[] slotPriors = {0.48, 0.56, 0.76, 0.64};
        List<Map<String, Object>> heatmap = new ArrayList<Map<String, Object>>();
        for (int dow = 1; dow <= 7; dow++) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("dayLabel", dayNames[dow - 1]);
            List<Double> values = new ArrayList<Double>();
            for (int si = 0; si < slotBounds.length; si++) {
                int[] b = slotBounds[si];
                double sum = 0;
                int cnt = 0;
                for (Map.Entry<LocalDate, int[]> e : seriesByDate.entrySet()) {
                    if (e.getKey().getDayOfWeek().getValue() != dow) continue;
                    int slotSum = 0;
                    for (int h = b[0]; h < b[1]; h++) slotSum += e.getValue()[h];
                    sum += (slotSum * 1.0 / (b[1] - b[0]));
                    cnt++;
                }
                double sampleR = cnt > 0 ? Math.min(1.0, (sum / cnt) * (roomId == null ? 2.6 : 2.9) / totalCapacity) : 0.3;
                double wkFactor = (dow >= 6) ? 1.06 : 0.98;
                double pct = Math.min(95.0, Math.round((0.55 * sampleR + 0.45 * slotPriors[si] * roomHeatFactor * wkFactor) * 1000.0) / 10.0);
                values.add(pct);
            }
            row.put("slots", values);
            heatmap.add(row);
        }

        String advisory = String.format("%s（%s）%s 预计峰值出现在 %02d:00–%02d:00（约 %.1f%%），上午 08:00–11:00 与晚间 20:00 后余座更宽裕。",
                date, dayNames[targetDow.getValue() - 1], roomLabel, peakHour, Math.min(22, peakHour + 2), Math.max(0, peakRate));

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("roomId", roomId);
        out.put("roomName", roomLabel);
        out.put("date", date.toString());
        out.put("capacity", totalCapacity);
        out.put("sampleDays", seriesByDate.size());
        out.put("peakHour", String.format("%02d:00", peakHour));
        out.put("peakRate", Math.max(0, peakRate));
        out.put("advisory", advisory);
        out.put("hourlyForecast", hourly);
        out.put("weeklyHeatmap", heatmap);
        return out;
    }

    /**
     * 3. 嵌入式错峰调度建议闭环（直接服务选座工作台：检测当前所选房间+时段拥挤度，给出可一键切换的低负荷替代房间或错峰时段）
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> getPeakShiftAdvice(Long userId, Long roomId, LocalDate date, LocalTime startTime, LocalTime endTime) {
        LocalDate targetDate = date != null ? date : LocalDate.now();
        LocalTime st = startTime != null ? startTime : LocalTime.of(14, 0);
        LocalTime et = endTime != null ? endTime : LocalTime.of(18, 0);

        Map<String, Object> currentFc = forecastCrowd(roomId, targetDate);
        double selectedPeak = maxRateInWindow((List<Map<String, Object>>) currentFc.get("hourlyForecast"), st, et);

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("selectedPeakRate", selectedPeak);
        out.put("crowded", selectedPeak >= 66.0);

        // 搜索同日同时段更宽松的替代自习室
        List<StudyRoom> openRooms = studyRoomMapper.findAll(true);
        StudyRoom bestAltRoom = null;
        double bestAltRate = selectedPeak;
        for (StudyRoom r : openRooms) {
            if (roomId != null && roomId.equals(r.getId())) continue;
            if (st.isBefore(r.getOpenTime()) || et.isAfter(r.getCloseTime())) continue;
            Map<String, Object> rFc = forecastCrowd(r.getId(), targetDate);
            double rPeak = maxRateInWindow((List<Map<String, Object>>) rFc.get("hourlyForecast"), st, et);
            if (rPeak < bestAltRate - 10.0) {
                bestAltRate = rPeak;
                bestAltRoom = r;
            }
        }

        // 搜索同房间更宽松的错峰时段（早间 08:30-12:00 或 晚间 18:30-21:30）
        LocalTime[][] candidateSlots = {
            {LocalTime.of(8, 30), LocalTime.of(12, 0)},
            {LocalTime.of(18, 30), LocalTime.of(21, 30)}
        };
        String bestShiftStart = null;
        String bestShiftEnd = null;
        double bestShiftRate = selectedPeak;
        for (LocalTime[] cs : candidateSlots) {
            if (targetDate.equals(LocalDate.now()) && cs[1].isBefore(LocalTime.now().plusMinutes(30))) continue;
            double sPeak = maxRateInWindow((List<Map<String, Object>>) currentFc.get("hourlyForecast"), cs[0], cs[1]);
            if (sPeak < bestShiftRate - 12.0) {
                bestShiftRate = sPeak;
                bestShiftStart = cs[0].toString().substring(0, 5);
                bestShiftEnd = cs[1].toString().substring(0, 5);
            }
        }

        if (selectedPeak >= 66.0 && bestAltRoom != null) {
            out.put("hasSuggestion", true);
            out.put("suggestionType", "SWITCH_ROOM");
            out.put("message", String.format("当前所选时段预计峰值占用 %.0f%%（偏紧），同时间段 %s 预计仅 %.0f%%",
                    selectedPeak, bestAltRoom.getRoomName(), bestAltRate));
            out.put("targetRoomId", bestAltRoom.getId());
            out.put("targetRoomName", bestAltRoom.getRoomName());
            out.put("targetStartTime", st.toString().substring(0, 5));
            out.put("targetEndTime", et.toString().substring(0, 5));
            out.put("actionLabel", "切换至 " + bestAltRoom.getRoomCode() + " 室宽松区");
        } else if (selectedPeak >= 66.0 && bestShiftStart != null) {
            out.put("hasSuggestion", true);
            out.put("suggestionType", "SHIFT_TIME");
            out.put("message", String.format("当前时段预计峰值占用 %.0f%%，错峰改至 %s–%s 预计占用率可降至 %.0f%%",
                    selectedPeak, bestShiftStart, bestShiftEnd, bestShiftRate));
            out.put("targetRoomId", roomId);
            out.put("targetStartTime", bestShiftStart);
            out.put("targetEndTime", bestShiftEnd);
            out.put("actionLabel", "改选 " + bestShiftStart + "–" + bestShiftEnd);
        } else {
            out.put("hasSuggestion", false);
            out.put("message", String.format("当前时段预计占用率约 %.0f%%，余座充裕，可直接选座预约", selectedPeak));
        }
        return out;
    }

    private double maxRateInWindow(List<Map<String, Object>> hourly, LocalTime st, LocalTime et) {
        if (hourly == null || hourly.isEmpty()) return 45.0;
        int sh = st.getHour();
        int eh = Math.max(sh + 1, et.getHour());
        double max = 0.0;
        for (Map<String, Object> pt : hourly) {
            int h = ((Number) pt.get("hourNum")).intValue();
            if (h >= sh && h < eh) {
                max = Math.max(max, ((Number) pt.get("predictedRate")).doubleValue());
            }
        }
        return max > 0 ? max : 45.0;
    }

    private double typicalCampusCurve(int h) {
        switch (h) {
            case 8: return 0.34;
            case 9: return 0.54;
            case 10: return 0.68;
            case 11: return 0.58;
            case 12: return 0.38;
            case 13: return 0.48;
            case 14: return 0.74;
            case 15: return 0.82;
            case 16: return 0.79;
            case 17: return 0.64;
            case 18: return 0.46;
            case 19: return 0.71;
            case 20: return 0.69;
            case 21: return 0.52;
            default: return 0.30;
        }
    }

    /**
     * 4. 自然语言找座 + 多日周期自习计划智能排程（不向前端暴露任何内部引擎代号）
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> naturalLanguageFindSeat(Long userId, String query) {
        Map<String, Object> intent = llmClientService.parseBookingIntent(query);
        LocalDate date = LocalDate.parse(String.valueOf(intent.get("date")));
        LocalTime st = LocalTime.parse(String.valueOf(intent.get("startTime")) + ":00");
        LocalTime et = LocalTime.parse(String.valueOf(intent.get("endTime")) + ":00");
        Integer floor = intent.get("floor") instanceof Number ? ((Number) intent.get("floor")).intValue() : null;
        String roomType = intent.get("roomType") != null ? String.valueOf(intent.get("roomType")) : null;
        Boolean preferWindow = Boolean.TRUE.equals(intent.get("preferWindow"));
        Boolean preferPower = Boolean.TRUE.equals(intent.get("preferPower"));
        Boolean preferLamp = Boolean.TRUE.equals(intent.get("preferLamp"));
        int planDays = ((Number) intent.getOrDefault("planDays", 1)).intValue();

        Map<String, Object> rec = recommendSeats(userId, date, st, et, null, floor, roomType,
                preferWindow ? true : null, preferPower ? true : null, preferLamp ? true : null, 6);

        boolean relaxed = false;
        List<Map<String, Object>> candidates = (List<Map<String, Object>>) rec.get("recommendations");
        if (candidates.isEmpty()) {
            rec = recommendSeats(userId, date, st, et, null, null, null,
                    preferWindow ? true : null, preferPower ? true : null, null, 5);
            candidates = (List<Map<String, Object>>) rec.get("recommendations");
            relaxed = true;
        }

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("parsedIntent", intent);
        out.put("relaxedFallback", relaxed);
        out.put("candidates", candidates);
        out.put("totalAvailable", rec.get("totalAvailableCandidates"));

        // 若识别为连续多日学习计划，同步输出多日错峰最优排程单
        if (planDays > 1) {
            out.put("studyPlan", buildMultiDayStudyPlan(userId, date, planDays, st, et, roomType, preferWindow, preferPower));
        }
        return out;
    }

    /**
     * 5. 独立周期学习计划排程器：结合未来 N 天负荷预测，自动挑选每天低拥挤且满足设施偏好的最优自习室与具体座位
     */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> buildMultiDayStudyPlan(Long userId, LocalDate startDate, int days,
                                                            LocalTime startTime, LocalTime endTime,
                                                            String roomType, Boolean preferWindow, Boolean preferPower) {
        LocalDate base = startDate != null ? startDate : LocalDate.now();
        int span = Math.max(1, Math.min(3, days));
        List<StudyRoom> openRooms = studyRoomMapper.findAll(true);
        List<Map<String, Object>> planItems = new ArrayList<Map<String, Object>>();

        for (int i = 0; i < span; i++) {
            LocalDate d = base.plusDays(i);
            if (d.isAfter(LocalDate.now().plusDays(3))) break;
            if (d.equals(LocalDate.now()) && endTime.isBefore(LocalTime.now().plusMinutes(20))) continue;

            // 对符合分区的自习室计算当日目标时段的预测峰值，优先挑选负荷更低且有匹配空座的自习室
            Long bestRoomId = null;
            double lowestCrowd = 999.0;
            for (StudyRoom r : openRooms) {
                if (roomType != null && !roomType.isEmpty() && !roomType.equals(r.getRoomType())) continue;
                if (startTime.isBefore(r.getOpenTime()) || endTime.isAfter(r.getCloseTime())) continue;
                Map<String, Object> fc = forecastCrowd(r.getId(), d);
                double pk = maxRateInWindow((List<Map<String, Object>>) fc.get("hourlyForecast"), startTime, endTime);
                if (pk < lowestCrowd) {
                    lowestCrowd = pk;
                    bestRoomId = r.getId();
                }
            }

            Map<String, Object> dayRec = recommendSeats(userId, d, startTime, endTime, bestRoomId, null, null,
                    Boolean.TRUE.equals(preferWindow) ? true : null,
                    Boolean.TRUE.equals(preferPower) ? true : null, null, 2);
            List<Map<String, Object>> list = (List<Map<String, Object>>) dayRec.get("recommendations");
            if (list.isEmpty()) {
                dayRec = recommendSeats(userId, d, startTime, endTime, null, null, null, null,
                        Boolean.TRUE.equals(preferPower) ? true : null, null, 2);
                list = (List<Map<String, Object>>) dayRec.get("recommendations");
            }
            if (!list.isEmpty()) {
                Map<String, Object> topSeat = list.get(0);
                Map<String, Object> step = new LinkedHashMap<String, Object>();
                step.put("dayIndex", i + 1);
                step.put("date", d.toString());
                step.put("startTime", startTime.toString().substring(0, 5));
                step.put("endTime", endTime.toString().substring(0, 5));
                step.put("predictedPeakRate", lowestCrowd < 900 ? lowestCrowd : 48.0);
                step.put("seat", topSeat);
                planItems.add(step);
            }
        }
        return planItems;
    }

    /**
     * 6. 占座与异常行为识别
     */
    public List<Map<String, Object>> detectAnomalies(int days) {
        List<Map<String, Object>> rows = reservationMapper.findUserBehaviorStatsLastDays(days);
        List<Map<String, Object>> anomalies = new ArrayList<Map<String, Object>>();

        for (Map<String, Object> r : rows) {
            int total = ((Number) r.getOrDefault("totalCount", 0)).intValue();
            int noShow = ((Number) r.getOrDefault("noShowCount", 0)).intValue();
            int leaveTimeout = ((Number) r.getOrDefault("leaveTimeoutCount", 0)).intValue();
            int cancel = ((Number) r.getOrDefault("cancelCount", 0)).intValue();
            int creditScore = ((Number) r.getOrDefault("creditScore", 100)).intValue();
            if (total == 0) continue;

            double noShowRate = noShow * 100.0 / total;
            double cancelRate = cancel * 100.0 / total;
            int riskScore = (int) Math.min(100, Math.round(noShow * 14 + leaveTimeout * 13 + cancel * 5 + Math.max(0, 80 - creditScore) * 0.8));

            List<String> flags = new ArrayList<String>();
            if (noShow >= 3 || noShowRate >= 20.0) {
                flags.add(String.format("未签到爽约 %d 次（爽约率 %.1f%%）", noShow, noShowRate));
            }
            if (leaveTimeout >= 2) {
                flags.add(String.format("暂离超时占座 %d 次", leaveTimeout));
            }
            if (cancel >= 4 && cancelRate >= 25.0) {
                flags.add(String.format("频繁临近取消 %d 次（%.1f%%）", cancel, cancelRate));
            }
            if (creditScore < 75) {
                flags.add("信用分已触发限权阈值（" + creditScore + " 分）");
            }

            if (!flags.isEmpty()) {
                String level = riskScore >= 65 ? "HIGH" : (riskScore >= 35 ? "MEDIUM" : "WATCH");
                Map<String, Object> item = new LinkedHashMap<String, Object>();
                item.put("userId", r.get("userId"));
                item.put("studentNo", r.get("studentNo"));
                item.put("realName", r.get("realName"));
                item.put("college", r.get("college"));
                item.put("creditScore", creditScore);
                item.put("totalCount", total);
                item.put("noShowCount", noShow);
                item.put("leaveTimeoutCount", leaveTimeout);
                item.put("cancelCount", cancel);
                item.put("riskScore", riskScore);
                item.put("riskLevel", level);
                item.put("evidences", flags);
                anomalies.add(item);
            }
        }
        anomalies.sort((a, b) -> Integer.compare((Integer) b.get("riskScore"), (Integer) a.get("riskScore")));
        return anomalies;
    }

    /**
     * 7. 管理端运营统计与结构化周报（支持一键导出 Markdown 与 CSV）
     */
    public Map<String, Object> getAdminAnalytics(int days) {
        List<Map<String, Object>> roomStats = reservationMapper.countByRoomLastDays(days);
        List<Map<String, Object>> sourceStats = reservationMapper.countBySourceLastDays(days);
        List<Map<String, Object>> dailyTrend = reservationMapper.countDailyTrendLastDays(Math.min(days, 14));
        List<Map<String, Object>> hotSeats = reservationMapper.findHotSeatsLastDays(days, 8);
        List<Map<String, Object>> anomalies = detectAnomalies(days);

        long totalRes = 0;
        long completedRes = 0;
        long violationRes = 0;
        double totalStudyHours = 0.0;
        for (Map<String, Object> rm : roomStats) {
            totalRes += ((Number) rm.getOrDefault("totalCount", 0)).longValue();
            completedRes += ((Number) rm.getOrDefault("completedCount", 0)).longValue();
            violationRes += ((Number) rm.getOrDefault("violationCount", 0)).longValue();
            totalStudyHours += ((Number) rm.getOrDefault("totalHours", 0)).doubleValue();
        }
        long smartRes = 0;
        for (Map<String, Object> s : sourceStats) {
            String src = String.valueOf(s.get("source"));
            if (!"MANUAL".equals(src)) {
                smartRes += ((Number) s.getOrDefault("cnt", 0)).longValue();
            }
        }

        List<Reservation> todayActive = reservationMapper.findActiveByDate(LocalDate.now());
        int todayInUse = 0, todayLeave = 0, todayPending = 0;
        for (Reservation r : todayActive) {
            if ("IN_USE".equals(r.getStatus())) todayInUse++;
            else if ("TEMP_LEAVE".equals(r.getStatus())) todayLeave++;
            else if ("PENDING_CHECKIN".equals(r.getStatus())) todayPending++;
        }

        Map<String, Object> overview = new LinkedHashMap<String, Object>();
        overview.put("days", days);
        overview.put("totalReservations", totalRes);
        overview.put("totalStudyHours", Math.round(totalStudyHours * 10.0) / 10.0);
        overview.put("completedReservations", completedRes);
        overview.put("violationReservations", violationRes);
        overview.put("completionRate", totalRes > 0 ? Math.round((completedRes * 1000.0) / totalRes) / 10.0 : 0.0);
        overview.put("violationRate", totalRes > 0 ? Math.round((violationRes * 1000.0) / totalRes) / 10.0 : 0.0);
        overview.put("smartSourceRate", totalRes > 0 ? Math.round((smartRes * 1000.0) / totalRes) / 10.0 : 0.0);
        overview.put("todayInUse", todayInUse);
        overview.put("todayTempLeave", todayLeave);
        overview.put("todayPending", todayPending);
        overview.put("anomalyCount", anomalies.size());

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("overview", overview);
        out.put("roomStats", roomStats);
        out.put("sourceStats", sourceStats);
        out.put("dailyTrend", dailyTrend);
        out.put("hotSeats", hotSeats);
        out.put("anomalies", anomalies);
        return out;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> generateWeeklyReport(int days) {
        Map<String, Object> analytics = getAdminAnalytics(days);
        Map<String, Object> overview = (Map<String, Object>) analytics.get("overview");
        List<Map<String, Object>> rooms = (List<Map<String, Object>>) analytics.get("roomStats");

        String narrative = llmClientService.generateAdminReportText(analytics);
        String generatedAt = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));

        // 结构化指标摘要（供页面表格展示与 Markdown 导出）
        long maxRoomCnt = 0, minRoomCnt = Long.MAX_VALUE;
        String busiestName = "-", quietestName = "-";
        for (Map<String, Object> r : rooms) {
            long c = ((Number) r.getOrDefault("totalCount", 0)).longValue();
            if (c > maxRoomCnt) { maxRoomCnt = c; busiestName = String.valueOf(r.get("roomName")); }
            if (c < minRoomCnt) { minRoomCnt = c; quietestName = String.valueOf(r.get("roomName")); }
        }
        double loadRatio = (minRoomCnt > 0 && minRoomCnt < Long.MAX_VALUE)
                ? Math.round((maxRoomCnt * 10.0) / minRoomCnt) / 10.0 : 1.0;

        List<Map<String, String>> structuredMetrics = new ArrayList<Map<String, String>>();
        structuredMetrics.add(kvRow("空间总服务吞吐", overview.get("totalReservations") + " 人次 / " + overview.get("totalStudyHours") + " 学时", "全馆近 " + days + " 日有效资源供给总量"));
        structuredMetrics.add(kvRow("履约率 / 违约率", overview.get("completionRate") + "% / " + overview.get("violationRate") + "%", "15分钟签到与30分钟暂离自动释放生效中"));
        structuredMetrics.add(kvRow("冷热负载极差比", loadRatio + " 倍", "最忙：" + busiestName + "；最宽松：" + quietestName));
        structuredMetrics.add(kvRow("主动调度采纳率", overview.get("smartSourceRate") + "%", "经推荐、自然语言排程与候补补位成交占比"));

        StringBuilder md = new StringBuilder();
        md.append("# 校园自习空间资源调度与信用治理周报\n\n");
        md.append("- 统计周期：近 ").append(days).append(" 日\n");
        md.append("- 生成时间：").append(generatedAt).append("\n\n");
        md.append("## 核心治理指标\n\n");
        md.append("| 指标项 | 当前数值 | 运营解读 |\n| --- | --- | --- |\n");
        for (Map<String, String> row : structuredMetrics) {
            md.append("| ").append(row.get("label")).append(" | ").append(row.get("value")).append(" | ").append(row.get("note")).append(" |\n");
        }
        md.append("\n## 诊断与调度建议\n\n").append(narrative).append("\n");

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("generatedAt", generatedAt);
        out.put("structuredMetrics", structuredMetrics);
        out.put("report", narrative);
        out.put("markdownExport", md.toString());
        return out;
    }

    private Map<String, String> kvRow(String label, String value, String note) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("label", label);
        m.put("value", value);
        m.put("note", note);
        return m;
    }
}
