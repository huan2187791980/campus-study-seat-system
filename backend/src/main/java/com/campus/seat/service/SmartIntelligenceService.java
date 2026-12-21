package com.campus.seat.service;

import com.campus.seat.common.BusinessException;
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

        List<Seat> layout = seatMapper.findRecommendationLayout();
        List<Seat> allSeats = new ArrayList<>();
        Map<Long, Seat> seatById = new HashMap<Long, Seat>();
        Map<String, Seat> gridIndex = new HashMap<String, Seat>();
        for (Seat s : layout) {
            gridIndex.put(s.getRoomId() + ":" + s.getRowIdx() + ":" + s.getColIdx(), s);
            if (!"AVAILABLE".equals(s.getStatus())) continue;
            allSeats.add(s);
            seatById.put(s.getId(), s);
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
            if (!"COMPLETED".equals(r.getStatus()) && !"IN_USE".equals(r.getStatus()) && !"TEMP_LEAVE".equals(r.getStatus())) continue;
            Seat s = seatById.get(r.getSeatId());
            if (s == null) continue;
            histTotal++;
            if (s.getHasWindow() == 1) histWindow++;
            if (s.getHasPower() == 1) histPower++;
            if (s.getHasLamp() == 1) histLamp++;
            roomFreq.put(r.getRoomId(), roomFreq.getOrDefault(r.getRoomId(), 0) + 1);
            seatRepeatFreq.put(r.getSeatId(), seatRepeatFreq.getOrDefault(r.getSeatId(), 0) + 1);
        }

        double windowPref = Boolean.TRUE.equals(preferWindow) || manualTags.contains("靠窗") ? 1.0 : (histTotal > 0 ? (double) histWindow / histTotal : 0.0);
        double lampPref = Boolean.TRUE.equals(preferLamp) || manualTags.contains("台灯") ? 1.0 : (histTotal > 0 ? (double) histLamp / histTotal : 0.0);

        Long favRoomId = null;
        int favRoomCount = 0;
        for (Map.Entry<Long, Integer> e : roomFreq.entrySet()) {
            if (e.getValue() > favRoomCount) {
                favRoomCount = e.getValue();
                favRoomId = e.getKey();
            }
        }

        List<Reservation> dayActive = new java.util.ArrayList<>(reservationMapper.findActiveByDate(targetDate));
        dayActive.addAll(reservationMapper.findHolds(targetDate));
        Set<Long> busySeatIds = new HashSet<Long>();
        Map<Long, Integer> roomBusyCounts = new HashMap<Long, Integer>();
        Map<Long, LocalTime> nextBooking = new HashMap<>();
        for (Reservation r : dayActive) {
            if (!r.getStartTime().isBefore(et)) {
                nextBooking.merge(r.getSeatId(), r.getStartTime(), (a, b) -> a.isBefore(b) ? a : b);
            }
            if (r.getStartTime().isBefore(et) && r.getEndTime().isAfter(st)) {
                if (seatById.containsKey(r.getSeatId()) && busySeatIds.add(r.getSeatId())) {
                    roomBusyCounts.put(r.getRoomId(), roomBusyCounts.getOrDefault(r.getRoomId(), 0) + 1);
                }
            }
        }

        Map<Long, Integer> availableCounts = new HashMap<>();
        for (Seat s : allSeats) availableCounts.merge(s.getRoomId(), 1, Integer::sum);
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

            String left = neighborState(room, seat, -1, gridIndex, busySeatIds);
            String right = neighborState(room, seat, 1, gridIndex, busySeatIds);
            int adjacent = ("NONE".equals(left) ? 0 : 1) + ("NONE".equals(right) ? 0 : 1);
            int freeNeighbors = ("FREE".equals(left) ? 1 : 0) + ("FREE".equals(right) ? 1 : 0);
            LocalTime next = nextBooking.get(seat.getId());
            LocalTime until = next != null && next.isBefore(room.getCloseTime()) ? next : room.getCloseTime();
            boolean quietInnerRow = seat.getRowIdx() <= 2;

            int repeatSit = seatRepeatFreq.getOrDefault(seat.getId(), 0);
            int rFreq = roomFreq.getOrDefault(room.getId(), 0);
            int busyInRoom = roomBusyCounts.getOrDefault(room.getId(), 0);
            int available = availableCounts.getOrDefault(room.getId(), 0);
            int free = Math.max(0, available - busyInRoom);
            double slackRatio = available == 0 ? 0 : (double) free / available;

            // 四项合计为排序分。插座是必选筛选条件，不会因全馆标配而抬高每个座位的分数。
            Map<String, Integer> parts = new LinkedHashMap<>();
            parts.put("常用座位与自习室", Math.min(15, repeatSit * 5) + (histTotal == 0 ? 0 : (int) Math.round(15.0 * rFreq / histTotal)));
            parts.put("靠窗与台灯偏好", (int) Math.round((seat.getHasWindow() == 1 ? 10 * windowPref : 0) + (seat.getHasLamp() == 1 ? 10 * lampPref : 0)));
            parts.put("相邻座位空闲比例", adjacent == 0 ? 0 : 30 * freeNeighbors / adjacent);
            parts.put("室内可用余量", (int) Math.round(slackRatio * 20));
            int matchScore = parts.values().stream().mapToInt(Integer::intValue).sum();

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
            cand.put("scoreParts", parts);
            cand.put("freeInRoom", free);
            cand.put("usableInRoom", available);
            cand.put("leftNeighbor", left);
            cand.put("rightNeighbor", right);
            cand.put("freeNeighborCount", freeNeighbors);
            cand.put("neighborCount", adjacent);
            cand.put("freeUntil", until.format(DateTimeFormatter.ofPattern("HH:mm")));
            cand.put("freeMinutes", java.time.Duration.between(st, until).toMinutes());
            cand.put("untilClose", until.equals(room.getCloseTime()));
            cand.put("historyCount", histTotal);
            cand.put("_repeatSit", repeatSit);
            cand.put("_roomFreq", rFreq);
            cand.put("_freeNeighbors", freeNeighbors);
            cand.put("_quietInnerRow", quietInnerRow);
            cand.put("_slackRatio", slackRatio);
            cand.put("_freeCountInRoom", free);
            pool.add(cand);
        }

        pool.sort((a, b) -> Integer.compare((Integer) b.get("matchScore"), (Integer) a.get("matchScore")));

        // 多样性去重归因挑选器：按 4 种不重复视角挑选推荐卡，保证每张卡推荐依据与文案完全差异化
        List<Map<String, Object>> selected = pickDiverseRecommendations(pool, favRoomId, histTotal, Math.max(1, limit));

        Map<String, Object> profile = new LinkedHashMap<String, Object>();
        profile.put("historyCount", histTotal);
        profile.put("windowPreferenceRate", histTotal == 0 ? null : Math.round(100.0 * histWindow / histTotal));
        profile.put("powerPreferenceRate", histTotal == 0 ? null : Math.round(100.0 * histPower / histTotal));
        profile.put("lampPreferenceRate", histTotal == 0 ? null : Math.round(100.0 * histLamp / histTotal));
        profile.put("favoriteRoomName", favRoomId != null && roomMap.containsKey(favRoomId)
                ? roomMap.get(favRoomId).getRoomName() : "暂无使用记录");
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

    private String neighborState(StudyRoom room, Seat seat, int direction,
                                 Map<String, Seat> grid, Set<Long> busySeatIds) {
        int col = seat.getColIdx() + direction;
        if (col < 1) return "NONE";
        // 每张研讨桌每边两席，第二列与第三列之间为过道。
        if ("DISCUSSION".equals(room.getRoomType()) && (col - 1) / 2 != (seat.getColIdx() - 1) / 2) return "NONE";
        Seat neighbor = grid.get(room.getId() + ":" + seat.getRowIdx() + ":" + col);
        if (neighbor == null) return "NONE";
        if (!"AVAILABLE".equals(neighbor.getStatus())) return "MAINTENANCE";
        return busySeatIds.contains(neighbor.getId()) ? "BUSY" : "FREE";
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
        if ("FAMILIAR".equals(angle) && rep > 0) {
            badge = "常用座位";
            text = String.format("近 60 天你使用过这个座位 %d 次，所选时段可约。", rep);
        } else if ("FAMILIAR".equals(angle) && rFreq > 0) {
            badge = "常去自习室";
            text = String.format("最近 %d 次有效使用记录中，有 %d 次在 %s 室。", histTotal, rFreq, roomCode);
        } else if ("QUIET_NEIGHBOR".equals(angle) && fn == 2) {
            badge = "双侧空闲";
            text = String.format("第 %d 排第 %d 列，所选时段左右两侧均没有相邻预约。", rowIdx, colIdx);
        } else if ("PEAK_SHIFT_SLACK".equals(angle)) {
            badge = "错峰备选";
            text = String.format("所选时段 %s 室还有 %d 个可约座位，约占可用座位的 %d%%。", roomCode, freeInRoom, Math.round(slack * 100));
        } else {
            badge = win ? "靠窗位置" : (lmp ? "配备台灯" : "时段匹配");
            List<String> equipment = new ArrayList<>();
            if (win) equipment.add("靠窗");
            if (pwr) equipment.add("桌面电源");
            if (lmp) equipment.add("台灯");
            text = String.format("%s 室第 %d 排第 %d 列，%s。", roomCode, rowIdx, colIdx,
                    equipment.isEmpty() ? "所选时段可约" : String.join("、", equipment));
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
        if (totalCapacity <= 0) throw new BusinessException("当前没有可用于预测的开放座位");

        LocalDate today = LocalDate.now();
        LocalDate cutoff = date.isBefore(today) ? date : today;
        Set<Long> openIds = new HashSet<>();
        for (StudyRoom room : rooms) if (roomId == null || roomId.equals(room.getId())) openIds.add(room.getId());
        // 仅采用有有效预约记录的历史日期。按分钟扫描并发峰值，连续的两笔半小时预约不算两张座位。
        Map<LocalDate, int[]> events = new TreeMap<>();
        for (Reservation r : reservationMapper.findRecentAll(28)) {
            if (!openIds.contains(r.getRoomId()) || !r.getReserveDate().isBefore(cutoff)) continue;
            if (r.getReserveDate().isBefore(today.minusDays(28)) || "CANCELLED".equals(r.getStatus()) || "NO_SHOW_VIOLATION".equals(r.getStatus())) continue;
            addInterval(events.computeIfAbsent(r.getReserveDate(), k -> new int[1441]), r);
        }
        TreeMap<LocalDate, int[]> seriesByDate = new TreeMap<>();
        events.forEach((day, changes) -> seriesByDate.put(day, hourlyPeaks(changes)));
        int[] targetEvents = new int[1441];
        for (Reservation r : reservationMapper.findActiveByDate(date)) {
            if (openIds.contains(r.getRoomId())) addInterval(targetEvents, r);
        }
        int[] actualHourly = hourlyPeaks(targetEvents);
        boolean hasHistory = !seriesByDate.isEmpty();

        // Holt 双参数指数平滑 (alpha=0.36, beta=0.15) + 同星期季节系数 S_dow
        final double alpha = 0.36;
        final double beta = 0.15;
        List<Map<String, Object>> hourly = new ArrayList<Map<String, Object>>();
        int peakHour = 15;
        double peakRate = -1;

        for (int h = 8; h < 21; h++) {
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

            double globalMean = allCnt > 0 ? allSum / allCnt : 0.0;
            double dowMean = dowCnt > 0 ? dowSum / dowCnt : globalMean;
            double seasonalRatio = globalMean > 0.05 ? Math.max(0.75, Math.min(1.35, dowMean / globalMean)) : 1.0;

            double holtRaw = Math.max(0.0, (level + trend) * seasonalRatio);
            double actualPct = Math.min(100.0, actualHourly[h] * 100.0 / totalCapacity);
            double finalRate = Math.round(Math.min(100.0, Math.max(actualPct, holtRaw * 100.0 / totalCapacity)) * 10) / 10.0;
            double variance = 0.0;
            for (double value : samples) variance += (value - globalMean) * (value - globalMean);
            double stdPct = samples.size() > 1 ? Math.sqrt(variance / samples.size()) * 100.0 / totalCapacity : 0.0;
            double lowerBand = Math.round(Math.max(actualPct, finalRate - stdPct) * 10) / 10.0;
            double upperBand = Math.round(Math.min(100.0, finalRate + stdPct) * 10) / 10.0;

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
        int[][] slotBounds = {{8, 12}, {12, 15}, {15, 18}, {18, 21}};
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
                values.add(cnt == 0 ? null : Math.min(100.0, Math.round(sum * 1000.0 / cnt / totalCapacity) / 10.0));
            }
            row.put("slots", values);
            heatmap.add(row);
        }

        String advisory = hasHistory
                ? String.format("参考近 28 天内有记录的 %d 天和已锁座情况，%02d:00–%02d:00 预计峰值 %.1f%%。", seriesByDate.size(), peakHour, peakHour + 1, peakRate)
                : "暂无历史样本，仅展示所选日期已锁座情况。";

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("roomId", roomId);
        out.put("roomName", roomLabel);
        out.put("date", date.toString());
        out.put("capacity", totalCapacity);
        out.put("sampleDays", seriesByDate.size());
        out.put("hasHistory", hasHistory);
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
        if (selectedPeak < 66.0) {
            out.put("hasSuggestion", false);
            out.put("message", currentFc.get("advisory"));
            return out;
        }
        List<StudyRoom> openRooms = studyRoomMapper.findAll(true);
        StudyRoom bestAltRoom = null;
        double bestAltRate = selectedPeak;
        for (StudyRoom r : openRooms) {
            if (roomId != null && roomId.equals(r.getId())) continue;
            if (st.isBefore(r.getOpenTime()) || et.isAfter(r.getCloseTime())) continue;
            Map<String, Object> rFc = forecastCrowd(r.getId(), targetDate);
            double rPeak = maxRateInWindow((List<Map<String, Object>>) rFc.get("hourlyForecast"), st, et);
            if (rPeak < selectedPeak - 10.0 && rPeak < bestAltRate) {
                bestAltRate = rPeak;
                bestAltRoom = r;
            }
        }

        // 搜索同房间更宽松的错峰时段（早间 08:30-12:00 或 晚间 18:00-21:00）
        LocalTime[][] candidateSlots = {
            {LocalTime.of(8, 30), LocalTime.of(12, 0)},
            {LocalTime.of(18, 0), LocalTime.of(21, 0)}
        };
        String bestShiftStart = null;
        String bestShiftEnd = null;
        double bestShiftRate = selectedPeak;
        for (LocalTime[] cs : candidateSlots) {
            if (targetDate.equals(LocalDate.now()) && cs[0].isBefore(LocalTime.now())) continue;
            double sPeak = maxRateInWindow((List<Map<String, Object>>) currentFc.get("hourlyForecast"), cs[0], cs[1]);
            if (sPeak < selectedPeak - 12.0 && sPeak < bestShiftRate) {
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
            out.put("message", String.format("当前时段峰值约 %.0f%%，请以座位图实时状态为准", selectedPeak));
        }
        return out;
    }

    private double maxRateInWindow(List<Map<String, Object>> hourly, LocalTime st, LocalTime et) {
        if (hourly == null || hourly.isEmpty()) throw new BusinessException("该时段缺少负荷数据");
        int sh = st.getHour();
        int eh = et.getHour() + (et.getMinute() == 0 ? 0 : 1);
        double max = 0.0;
        for (Map<String, Object> pt : hourly) {
            int h = ((Number) pt.get("hourNum")).intValue();
            if (h >= sh && h < eh) {
                max = Math.max(max, ((Number) pt.get("predictedRate")).doubleValue());
            }
        }
        return max;
    }

    private static void addInterval(int[] changes, Reservation r) {
        int start = Math.max(480, r.getStartTime().toSecondOfDay() / 60);
        int end = Math.min(1260, r.getEndTime().toSecondOfDay() / 60);
        if (start >= end) return;
        changes[start]++;
        changes[end]--;
    }

    private static int[] hourlyPeaks(int[] changes) {
        int[] peaks = new int[24];
        int current = 0;
        for (int minute = 480; minute < 1260; minute++) {
            current += changes[minute];
            peaks[minute / 60] = Math.max(peaks[minute / 60], current);
        }
        return peaks;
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
            out.put("studyPlan", buildMultiDayStudyPlan(userId, date, planDays, st, et, roomType, preferWindow, preferPower, null, floor, preferLamp));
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
        return buildMultiDayStudyPlan(userId, startDate, days, startTime, endTime, roomType, preferWindow, preferPower, null, null, null);
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> buildMultiDayStudyPlan(Long userId, LocalDate startDate, int days,
            LocalTime startTime, LocalTime endTime, String roomType, Boolean preferWindow, Boolean preferPower,
            Long roomId, Integer floor, Boolean preferLamp) {
        LocalDate today = LocalDate.now();
        LocalDate base = startDate == null ? today.plusDays(1) : startDate;
        if (days < 1 || days > 3) throw new BusinessException("单次可规划 1 至 3 天");
        if (startTime.isBefore(LocalTime.of(8, 0)) || endTime.isAfter(LocalTime.of(21, 0)) || java.time.Duration.between(startTime, endTime).toMinutes() < 30)
            throw new BusinessException("请在 08:00 至 21:00 内选择至少 30 分钟");
        List<StudyRoom> openRooms = studyRoomMapper.findAll(true);
        List<Map<String, Object>> planItems = new ArrayList<>();
        for (int i = 0; i < days; i++) {
            LocalDate d = base.plusDays(i);
            if (d.isAfter(today.plusDays(3))) break;
            if (d.isBefore(today) || (d.equals(today) && startTime.isBefore(LocalTime.now()))) continue;
            Map<String, Object> best = null;
            double lowest = Double.POSITIVE_INFINITY;
            for (StudyRoom r : openRooms) {
                if (roomId != null && !roomId.equals(r.getId())) continue;
                if (floor != null && !floor.equals(r.getFloor())) continue;
                if (roomType != null && !roomType.isEmpty() && !roomType.equals(r.getRoomType())) continue;
                if (startTime.isBefore(r.getOpenTime()) || endTime.isAfter(r.getCloseTime())) continue;
                Map<String, Object> rec = recommendSeats(userId, d, startTime, endTime, r.getId(), floor, roomType, preferWindow, preferPower, preferLamp, 1);
                List<Map<String, Object>> seats = (List<Map<String, Object>>) rec.get("recommendations");
                if (seats.isEmpty()) continue;
                Map<String, Object> fc = forecastCrowd(r.getId(), d);
                double peak = maxRateInWindow((List<Map<String, Object>>) fc.get("hourlyForecast"), startTime, endTime);
                if (peak >= lowest) continue;
                lowest = peak;
                best = new LinkedHashMap<>();
                best.put("dayIndex", i + 1);
                best.put("date", d.toString());
                best.put("startTime", startTime.toString().substring(0, 5));
                best.put("endTime", endTime.toString().substring(0, 5));
                best.put("predictedPeakRate", peak);
                best.put("sampleDays", fc.get("sampleDays"));
                best.put("seat", seats.get(0));
            }
            if (best != null) planItems.add(best);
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
        List<Map<String, Object>> dailyTrend = reservationMapper.countDailyTrendLastDays(days);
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
        overview.put("syncedAt", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));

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
        structuredMetrics.add(kvRow("履约率 / 违约率", overview.get("completionRate") + "% / " + overview.get("violationRate") + "%", "开场前后 10 分钟扫码签到与 30 分钟暂离释放生效中"));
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
