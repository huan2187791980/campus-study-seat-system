package com.campus.seat.service;

import com.campus.seat.entity.Feedback;
import com.campus.seat.entity.Reservation;
import com.campus.seat.entity.Seat;
import com.campus.seat.entity.StudyRoom;
import com.campus.seat.entity.User;
import com.campus.seat.mapper.FeedbackMapper;
import com.campus.seat.mapper.ReservationMapper;
import com.campus.seat.mapper.SeatMapper;
import com.campus.seat.mapper.StudyRoomMapper;
import com.campus.seat.mapper.UserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class DailyOccupancyBootstrapService implements ApplicationRunner {
    @org.springframework.beans.factory.annotation.Value("${campus.demo.enabled:true}")
    private boolean demoEnabled = true;

    private static final Logger log = LoggerFactory.getLogger(DailyOccupancyBootstrapService.class);
    private static final String DEFAULT_PWD_HASH = "cs2026init$5ff236aa3db5bc28a48b8742f9c9f297cac5540d8d3c26d3fa7ceb556cd7f06e";
    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter FULL_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final String[][] BG_STUDENTS = {
            {"241411040201", "陆明轩", "计算机与人工智能学院", "24智能本01"},
            {"241411040202", "苏清禾", "计算机与人工智能学院", "24智能本02"},
            {"241411040203", "江致远", "信息工程学院", "24软工01"},
            {"241411040204", "温知意", "数理学院", "24统计02"},
            {"241411040205", "宋景行", "电子信息学院", "24自动化01"},
            {"241411040206", "许晚宁", "外国语学院", "24英语01"},
            {"241411040207", "程嘉木", "经济管理学院", "24会计02"},
            {"241411040208", "韩疏影", "法学院", "24法学01"},
            {"241411040209", "方泽宇", "计算机与人工智能学院", "24数据01"},
            {"241411040210", "叶舒然", "人文学院", "24汉语言02"},
            {"241411040211", "周瑾言", "信息工程学院", "24网安01"},
            {"241411040212", "沈书航", "数理学院", "24应数02"},
            {"241411040213", "顾青岚", "建筑与设计学院", "24环艺01"},
            {"241411040214", "林嘉诚", "电子信息学院", "24通信02"},
            {"241411040215", "唐语桐", "经济管理学院", "24金融02"},
            {"241411040216", "谢安辰", "计算机与人工智能学院", "24智能本03"},
            {"241411040217", "白若溪", "外国语学院", "24翻译01"},
            {"241411040218", "陈柏言", "信息工程学院", "24软工03"},
            {"241411040219", "赵知微", "材料与化学学院", "24应化01"},
            {"241411040220", "秦思源", "数理学院", "24物理01"}
    };

    private final UserMapper userMapper;
    private final StudyRoomMapper studyRoomMapper;
    private final SeatMapper seatMapper;
    private final ReservationMapper reservationMapper;
    private final FeedbackMapper feedbackMapper;
    private final RealtimeEventService realtimeEventService;

    private volatile LocalDate lastEnsuredDate = null;

    public DailyOccupancyBootstrapService(UserMapper userMapper,
                                          StudyRoomMapper studyRoomMapper,
                                          SeatMapper seatMapper,
                                          ReservationMapper reservationMapper,
                                          FeedbackMapper feedbackMapper,
                                          RealtimeEventService realtimeEventService) {
        this.userMapper = userMapper;
        this.studyRoomMapper = studyRoomMapper;
        this.seatMapper = seatMapper;
        this.reservationMapper = reservationMapper;
        this.feedbackMapper = feedbackMapper;
        this.realtimeEventService = realtimeEventService;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            ensureTodayLiveOccupancy();
        } catch (Exception ex) {
            log.warn("[DailyBootstrap] Startup occupancy initialization skipped: {}", ex.getMessage());
        }
    }

    public void checkDailyRollover() {
        if (!demoEnabled) return;
        LocalDate today = LocalDate.now();
        if (lastEnsuredDate == null || !lastEnsuredDate.equals(today)) {
            try {
                ensureTodayLiveOccupancy();
            } catch (Exception ex) {
                log.warn("[DailyBootstrap] Rollover occupancy check failed: {}", ex.getMessage());
            }
        }
    }

    @Transactional
    public void ensureTodayLiveOccupancy() {
        if (!demoEnabled) return;
        LocalDate today = LocalDate.now();
        LocalTime now = LocalTime.now().withSecond(0).withNano(0);
        // 开馆前交给定时任务稍后重试。闭馆后不补写已过期的演示预约。
        if (now.isBefore(LocalTime.of(8, 0))) return;
        if (!now.isBefore(LocalTime.of(21, 0))) {
            lastEnsuredDate = today;
            return;
        }
        ensureFeedbackSeed();
        List<Reservation> existingActive = reservationMapper.findActiveByDate(today);
        // 当天已有演示批次时，即使全部签退也不能重复生成。
        String dayPrefix = "RSVDAY" + today.format(DAY_FMT);
        if (existingActive.size() < 18 && reservationMapper.findRecentAll(1).stream()
                .noneMatch(r -> r.getReservationNo() != null && r.getReservationNo().startsWith(dayPrefix))) {
            seedTodayReservations(today, now, ensureBackgroundStudents());
            existingActive = reservationMapper.findActiveByDate(today);
        }
        warmInitialFeed(existingActive);
        lastEnsuredDate = today;
    }

    private List<User> ensureBackgroundStudents() {
        List<User> list = new ArrayList<User>();
        for (int i = 0; i < BG_STUDENTS.length; i++) {
            String[] row = BG_STUDENTS[i];
            User u = userMapper.findByStudentNo(row[0]);
            if (u == null) {
                u = new User();
                u.setStudentNo(row[0]);
                u.setPasswordHash(DEFAULT_PWD_HASH);
                u.setRealName(row[1]);
                u.setCollege(row[2]);
                u.setMajorClass(row[3]);
                u.setPhone(String.format("13800138%03d", 201 + i));
                u.setRole("STUDENT");
                u.setCreditScore(82 + (i % 19));
                u.setStatus(1);
                u.setPreferTags(i % 2 == 0 ? "靠窗,电源,安静区" : "电源,台灯");
                userMapper.insert(u);
                u = userMapper.findByStudentNo(row[0]);
            }
            if (u != null) {
                list.add(u);
            }
        }
        return list;
    }

    private void seedTodayReservations(LocalDate today, LocalTime now, List<User> bgUsers) {
        if (bgUsers.isEmpty()) return;
        List<StudyRoom> rooms = studyRoomMapper.findAll(true);
        Map<String, StudyRoom> byCode = new HashMap<String, StudyRoom>();
        for (StudyRoom r : rooms) {
            byCode.put(r.getRoomCode(), r);
        }

        String dayKey = today.format(DAY_FMT);
        String uniqueTail = String.format("%02d%02d", now.getHour(), now.getMinute());
        int seq = 1;
        int userCursor = 0;
        boolean alertSeeded = false;

        // 目标规模: 301(9在座/2暂离/2待签), 401(7/1/2), 101(7/1/2), 201(5/1/1)
        Map<String, int[]> quotas = new LinkedHashMap<String, int[]>();
        quotas.put("301", new int[]{9, 2, 2});
        quotas.put("401", new int[]{7, 1, 2});
        quotas.put("101", new int[]{7, 1, 2});
        quotas.put("201", new int[]{5, 1, 1});

        for (Map.Entry<String, int[]> entry : quotas.entrySet()) {
            StudyRoom room = byCode.get(entry.getKey());
            if (room == null) continue;
            int[] q = entry.getValue();
            int wantInUse = q[0], wantLeave = q[1], wantPending = q[2];

            List<Seat> seats = new ArrayList<Seat>(seatMapper.findByRoomId(room.getId()));
            // 优先选择靠窗和带台灯的热门座位
            seats.sort((a, b) -> {
                int scoreA = (a.getHasWindow() == 1 ? 2 : 0) + (a.getHasLamp() == 1 ? 1 : 0);
                int scoreB = (b.getHasWindow() == 1 ? 2 : 0) + (b.getHasLamp() == 1 ? 1 : 0);
                return Integer.compare(scoreB, scoreA);
            });

            LocalTime openT = room.getOpenTime();
            LocalTime closeT = room.getCloseTime();
            LocalTime activeStart = clampTime(now.minusMinutes(75), openT, closeT.minusMinutes(30));
            LocalTime activeEnd = clampTime(now.plusMinutes(150), activeStart.plusMinutes(60), closeT);

            int usedInRoom = 0;
            int teamSeatsAssigned = 0;
            String demoTeamCode = "T201A8";

            for (Seat s : seats) {
                if (!"AVAILABLE".equals(s.getStatus())) continue;
                if (usedInRoom >= wantInUse + wantLeave + wantPending) break;

                User u = bgUsers.get(userCursor % bgUsers.size());
                userCursor++;

                String rNo = String.format("RSVDAY%s%s%02d", dayKey, uniqueTail, seq++);
                if (usedInRoom < wantInUse) {
                    LocalTime sStart = activeStart;
                    LocalTime sEnd = activeEnd;
                    String remark = "当日自习在座学习";
                    if (!alertSeeded && now.isBefore(closeT.minusMinutes(15)) && now.isAfter(openT.plusMinutes(30))) {
                        sEnd = clampTime(now.plusMinutes(8), now.plusMinutes(5), closeT);
                        if (sStart.isAfter(sEnd.minusMinutes(45))) {
                            sStart = clampTime(sEnd.minusMinutes(90), openT, sEnd.minusMinutes(30));
                        }
                        remark = "临近结束交接时段";
                        alertSeeded = true;
                    }
                    String teamCode = null;
                    if ("201".equals(room.getRoomCode()) && teamSeatsAssigned < 3) {
                        teamCode = demoTeamCode;
                        teamSeatsAssigned++;
                        remark = "201 研讨室小组连座学习";
                    }
                    if (reservationMapper.countSeatOverlap(s.getId(), today, sStart, sEnd, null) == 0) {
                        Reservation r = buildBaseReservation(rNo, u.getId(), room.getId(), s.getId(), today, sStart, sEnd, "IN_USE",
                                usedInRoom % 3 == 0 ? "RECOMMEND" : (usedInRoom % 4 == 0 ? "NLP" : "MANUAL"), teamCode, remark);
                        r.setCheckinDeadline(LocalDateTime.of(today, sStart).plusMinutes(10));
                        r.setCheckinTime(LocalDateTime.of(today, sStart).plusMinutes(2 + (usedInRoom % 5)));
                        insertIfNoConflict(r);
                        usedInRoom++;
                    }
                } else if (usedInRoom < wantInUse + wantLeave) {
                    LocalTime sStart = clampTime(now.minusMinutes(95), openT, closeT.minusMinutes(30));
                    LocalTime sEnd = clampTime(now.plusMinutes(140), sStart.plusMinutes(60), closeT);
                    if (reservationMapper.countSeatOverlap(s.getId(), today, sStart, sEnd, null) == 0) {
                        Reservation r = buildBaseReservation(rNo, u.getId(), room.getId(), s.getId(), today, sStart, sEnd, "TEMP_LEAVE",
                                "MANUAL", null, "暂时离座取餐，30分钟内返座");
                        r.setCheckinDeadline(LocalDateTime.of(today, sStart).plusMinutes(10));
                        r.setCheckinTime(LocalDateTime.of(today, sStart).plusMinutes(3));
                        r.setLeaveStartTime(LocalDateTime.of(today, now).minusMinutes(8 + (usedInRoom % 4)));
                        r.setLeaveDeadline(LocalDateTime.of(today, now).plusMinutes(18 + (usedInRoom % 5)));
                        insertIfNoConflict(r);
                        usedInRoom++;
                    }
                } else {
                    LocalTime pStart = clampTime(now.plusMinutes(20 + (usedInRoom % 2) * 20), openT, closeT.minusMinutes(40));
                    LocalTime pEnd = clampTime(pStart.plusMinutes(150), pStart.plusMinutes(30), closeT);
                    if (pEnd.isAfter(pStart.plusMinutes(25))
                            && reservationMapper.countSeatOverlap(s.getId(), today, pStart, pEnd, null) == 0) {
                        Reservation r = buildBaseReservation(rNo, u.getId(), room.getId(), s.getId(), today, pStart, pEnd, "PENDING_CHECKIN",
                                usedInRoom % 2 == 0 ? "RECOMMEND" : "NLP", null, "已预约待开场前10分钟扫码签到");
                        r.setCheckinDeadline(LocalDateTime.of(today, pStart).plusMinutes(10));
                        insertIfNoConflict(r);
                        usedInRoom++;
                    }
                }
            }
        }

        // 上午已完成历史场次（10点后生成，保证07:00-23:00分时柱图真实饱满）
        if (now.getHour() >= 10) {
            int doneCount = 0;
            for (StudyRoom room : rooms) {
                List<Seat> seats = seatMapper.findByRoomId(room.getId());
                LocalTime cStart = LocalTime.of(8, 30);
                LocalTime cEnd = LocalTime.of(Math.min(11, now.getHour() - 1), 30);
                if (!cEnd.isAfter(cStart.plusMinutes(30))) continue;
                for (int i = seats.size() - 1; i >= 0 && doneCount < 10; i--) {
                    Seat s = seats.get(i);
                    if (!"AVAILABLE".equals(s.getStatus())) continue;
                    User u = bgUsers.get((userCursor++) % bgUsers.size());
                    if (reservationMapper.countSeatOverlap(s.getId(), today, cStart, cEnd, null) == 0) {
                        String rNo = String.format("RSVDAY%s%sC%02d", dayKey, uniqueTail, seq++);
                        Reservation r = buildBaseReservation(rNo, u.getId(), room.getId(), s.getId(), today, cStart, cEnd, "COMPLETED",
                                doneCount % 2 == 0 ? "RECOMMEND" : "MANUAL", null, "早间自习完成并按时签退");
                        r.setCheckinDeadline(LocalDateTime.of(today, cStart).plusMinutes(10));
                        r.setCheckinTime(LocalDateTime.of(today, cStart).plusMinutes(3));
                        r.setCheckoutTime(LocalDateTime.of(today, cEnd));
                        insertIfNoConflict(r);
                        doneCount++;
                        if (doneCount % 3 == 0) break;
                    }
                }
            }
        }

        // 晚间待签到预约（18点前补充，让分时柱图呈现早中晚三峰曲线）
        if (now.getHour() < 18) {
            int eveCount = 0;
            for (StudyRoom room : rooms) {
                List<Seat> seats = seatMapper.findByRoomId(room.getId());
                LocalTime eStart = LocalTime.of(18, 0);
                LocalTime eEnd = LocalTime.of(20, 45);
                for (int i = seats.size() - 1; i >= 0 && eveCount < 8; i--) {
                    Seat s = seats.get(i);
                    if (!"AVAILABLE".equals(s.getStatus())) continue;
                    User u = bgUsers.get((userCursor++) % bgUsers.size());
                    if (reservationMapper.countSeatOverlap(s.getId(), today, eStart, eEnd, null) == 0) {
                        String rNo = String.format("RSVDAY%s%sE%02d", dayKey, uniqueTail, seq++);
                        Reservation r = buildBaseReservation(rNo, u.getId(), room.getId(), s.getId(), today, eStart, eEnd, "PENDING_CHECKIN",
                                eveCount % 2 == 0 ? "NLP" : "MANUAL", null, "晚间自习预约待开场扫码");
                        r.setCheckinDeadline(LocalDateTime.of(today, eStart).plusMinutes(10));
                        insertIfNoConflict(r);
                        eveCount++;
                        if (eveCount % 2 == 0) break;
                    }
                }
            }
        }

        log.info("[DailyBootstrap] Seeded live reservations for {} (count={})", today, seq - 1);
    }

    private void insertIfNoConflict(Reservation r) {
        try {
            reservationMapper.insert(r);
        } catch (Exception ex) {
            log.debug("[DailyBootstrap] Skipped reservation {}: {}", r.getReservationNo(), ex.getMessage());
        }
    }

    private Reservation buildBaseReservation(String no, Long userId, Long roomId, Long seatId, LocalDate date,
                                             LocalTime start, LocalTime end, String status, String source,
                                             String teamCode, String remark) {
        Reservation r = new Reservation();
        r.setReservationNo(no);
        r.setUserId(userId);
        r.setRoomId(roomId);
        r.setSeatId(seatId);
        r.setReserveDate(date);
        r.setStartTime(start);
        r.setEndTime(end);
        r.setStatus(status);
        r.setSource(source);
        r.setExtendCount(0);
        r.setTeamCode(teamCode);
        r.setRemark(remark);
        r.setVersion(0);
        return r;
    }

    private LocalTime clampTime(LocalTime t, LocalTime min, LocalTime max) {
        if (t.isBefore(min)) return min;
        if (t.isAfter(max)) return max;
        return t;
    }

    private void ensureFeedbackSeed() {
        try {
            feedbackMapper.ensureTableExists();
            if (feedbackMapper.countAll() > 0) return;

            Feedback f1 = new Feedback();
            f1.setFeedbackNo("FB2026120001");
            f1.setUserId(1L);
            f1.setCategory("FACILITY");
            f1.setRoomId(3L);
            f1.setSeatNo("B04");
            f1.setTitle("301 室 B04 护眼台灯接触不良闪烁");
            f1.setContent("晚间打开台灯后偶发频闪，轻触底座会恢复，建议馆员检查电源接口。");
            f1.setStatus("RESOLVED");
            f1.setAdminReply("已安排物业更换底座电源适配器，现已恢复正常照明。");
            f1.setHandlerId(7L);
            f1.setHandledAt(LocalDateTime.now().minusHours(5));
            feedbackMapper.insert(f1);

            Feedback f2 = new Feedback();
            f2.setFeedbackNo("FB2026120002");
            f2.setUserId(2L);
            f2.setCategory("SUGGESTION");
            f2.setRoomId(4L);
            f2.setSeatNo("");
            f2.setTitle("建议增强 401 靠窗一排校园网信号");
            f2.setContent("下午高峰期 401 室靠西窗位置连接校园 Wi-Fi 偶有丢包，希望能增设一台 AP。");
            f2.setStatus("PROCESSING");
            f2.setAdminReply("已反馈至网络信息中心登记勘测，预计本周内调优信道。");
            f2.setHandlerId(8L);
            f2.setHandledAt(LocalDateTime.now().minusHours(2));
            feedbackMapper.insert(f2);

            Feedback f3 = new Feedback();
            f3.setFeedbackNo("FB2026120003");
            f3.setUserId(5L);
            f3.setCategory("ENVIRONMENT");
            f3.setRoomId(1L);
            f3.setSeatNo("A03");
            f3.setTitle("101 前排空调出风口风量偏大");
            f3.setContent("坐在 A02-A04 一带直吹冷风较明显，能否将导风板调高或适度调低风速？");
            f3.setStatus("PENDING");
            f3.setAdminReply("");
            feedbackMapper.insert(f3);
        } catch (Exception ex) {
            log.warn("[DailyBootstrap] Feedback seed skipped: {}", ex.getMessage());
        }
    }

    private void warmInitialFeed(List<Reservation> active) {
        realtimeEventService.seedInitialFeedIfEmpty(initialFeed(active, LocalDateTime.now()));
    }

    // 只恢复有时间依据的最近状态。没有记录的时间不推算。
    static List<Map<String, Object>> initialFeed(List<Reservation> active, LocalDateTime now) {
        List<Map<String, Object>> feed = new ArrayList<>();
        if (active == null) return feed;
        for (Reservation r : active) {
            LocalDateTime ts;
            String type;
            String verb;
            if ("TEMP_LEAVE".equals(r.getStatus())) {
                ts = r.getLeaveStartTime();
                type = "TEMP_LEAVE";
                verb = "登记暂离";
            } else if ("PENDING_CHECKIN".equals(r.getStatus())) {
                ts = r.getCreatedAt();
                type = "RESERVATION_CREATED";
                verb = "锁定预约";
            } else if ("IN_USE".equals(r.getStatus())) {
                ts = r.getCheckinTime();
                type = "CHECKED_IN";
                verb = r.getTeamCode() == null || r.getTeamCode().isEmpty() ? "扫码入座" : "连座组队入座";
            } else {
                continue;
            }
            if (ts == null || ts.isAfter(now)) continue;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("type", type);
            item.put("roomId", r.getRoomId());
            item.put("clock", ts.format(TS_FMT));
            item.put("timestamp", ts.format(FULL_FMT));
            item.put("summary", String.format("%s %s %s-%s",
                    r.getUserName() != null ? r.getUserName() : "同学",
                    verb,
                    r.getRoomCode() != null ? r.getRoomCode() : "",
                    r.getSeatNo() != null ? r.getSeatNo() : ""));
            feed.add(item);
        }
        // yyyy-MM-dd HH:mm:ss 的字典序与时间顺序一致，先排序再截取。
        feed.sort((a, b) -> ((String) b.get("timestamp")).compareTo((String) a.get("timestamp")));
        return new ArrayList<>(feed.subList(0, Math.min(12, feed.size())));
    }
}
