package com.campus.seat.service;

import com.campus.seat.entity.Reservation;
import com.campus.seat.entity.Seat;
import com.campus.seat.entity.StudyRoom;
import com.campus.seat.mapper.ReservationMapper;
import com.campus.seat.mapper.SeatIncidentMapper;
import com.campus.seat.mapper.SeatMapper;
import com.campus.seat.mapper.StudyRoomMapper;
import com.campus.seat.mapper.ViolationAppealMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class RealtimeEventService {
    private static final Logger log = LoggerFactory.getLogger(RealtimeEventService.class);
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter FULL_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final CopyOnWriteArrayList<ClientSub> clients = new CopyOnWriteArrayList<ClientSub>();
    private final ConcurrentLinkedDeque<Map<String, Object>> recentFeed = new ConcurrentLinkedDeque<Map<String, Object>>();
    private final AtomicLong eventSeq = new AtomicLong(1);
    private final ExecutorService pushExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "sse-broadcaster");
        t.setDaemon(true);
        return t;
    });

    private final ReservationMapper reservationMapper;
    private final StudyRoomMapper studyRoomMapper;
    private final SeatMapper seatMapper;
    private final SeatIncidentMapper seatIncidentMapper;
    private final ViolationAppealMapper appealMapper;

    public RealtimeEventService(ReservationMapper reservationMapper,
                                StudyRoomMapper studyRoomMapper,
                                SeatMapper seatMapper,
                                SeatIncidentMapper seatIncidentMapper,
                                ViolationAppealMapper appealMapper) {
        this.reservationMapper = reservationMapper;
        this.studyRoomMapper = studyRoomMapper;
        this.seatMapper = seatMapper;
        this.seatIncidentMapper = seatIncidentMapper;
        this.appealMapper = appealMapper;
    }

    private static class ClientSub {
        final String id;
        final Long userId;
        final String role;
        final SseEmitter emitter;

        ClientSub(String id, Long userId, String role, SseEmitter emitter) {
            this.id = id;
            this.userId = userId;
            this.role = role;
            this.emitter = emitter;
        }
    }

    public SseEmitter subscribe(Long userId, String role) {
        SseEmitter emitter = new SseEmitter(0L);
        String cid = UUID.randomUUID().toString().substring(0, 8);
        ClientSub sub = new ClientSub(cid, userId, role, emitter);
        clients.add(sub);

        Runnable cleanup = () -> clients.remove(sub);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(ex -> cleanup.run());

        try {
            Map<String, Object> initPayload = new LinkedHashMap<String, Object>();
            initPayload.put("type", "CONNECTED");
            initPayload.put("summary", "实时数据流已连通");
            initPayload.put("timestamp", LocalDateTime.now().format(FULL_FMT));
            initPayload.put("clock", LocalDateTime.now().format(TS_FMT));
            initPayload.put("serverEpochMs", System.currentTimeMillis());
            initPayload.put("snapshot", buildRealtimeSnapshot(null));
            initPayload.put("recentFeed", getRecentFeed(25));
            emitter.send(SseEmitter.event().name("init").data(initPayload));
        } catch (Exception ex) {
            clients.remove(sub);
        }
        return emitter;
    }

    public List<Map<String, Object>> getRecentFeed(int limit) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        int i = 0;
        for (Map<String, Object> item : recentFeed) {
            if (i++ >= limit) break;
            out.add(item);
        }
        return out;
    }

    public void seedInitialFeedIfEmpty(List<Map<String, Object>> items) {
        if (!recentFeed.isEmpty() || items == null || items.isEmpty()) {
            return;
        }
        int limit = Math.min(20, items.size());
        for (int i = limit - 1; i >= 0; i--) {
            Map<String, Object> src = items.get(i);
            Map<String, Object> entry = new LinkedHashMap<String, Object>(src);
            entry.put("seq", eventSeq.getAndIncrement());
            recentFeed.addFirst(entry);
        }
        while (recentFeed.size() > 45) {
            recentFeed.pollLast();
        }
    }

    public void publishAfterCommit(final String eventType, final String summary,
                                   final Long roomId, final Long targetUserId, final Map<String, Object> extra) {
        Runnable task = () -> pushExecutor.submit(() -> doBroadcast(eventType, summary, roomId, targetUserId, extra));
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    public void pushUserNotificationAfterCommit(final Long userId, final Map<String, Object> notificationPayload) {
        if (userId == null) return;
        Runnable task = () -> pushExecutor.submit(() -> {
            for (ClientSub sub : clients) {
                if (userId.equals(sub.userId)) {
                    try {
                        sub.emitter.send(SseEmitter.event().name("notification").data(notificationPayload));
                    } catch (IOException ex) {
                        clients.remove(sub);
                    }
                }
            }
        });
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    private void doBroadcast(String eventType, String summary, Long roomId, Long targetUserId, Map<String, Object> extra) {
        try {
            long seq = eventSeq.getAndIncrement();
            LocalDateTime now = LocalDateTime.now();

            Map<String, Object> feedEntry = new LinkedHashMap<String, Object>();
            feedEntry.put("seq", seq);
            feedEntry.put("type", eventType);
            feedEntry.put("summary", summary);
            feedEntry.put("roomId", roomId);
            feedEntry.put("clock", now.format(TS_FMT));
            feedEntry.put("timestamp", now.format(FULL_FMT));
            if (extra != null) {
                feedEntry.putAll(extra);
            }
            recentFeed.addFirst(feedEntry);
            while (recentFeed.size() > 45) {
                recentFeed.pollLast();
            }

            if (clients.isEmpty()) {
                return;
            }

            Map<String, Object> payload = new LinkedHashMap<String, Object>();
            payload.put("seq", seq);
            payload.put("type", eventType);
            payload.put("summary", summary);
            payload.put("roomId", roomId);
            payload.put("targetUserId", targetUserId);
            payload.put("clock", now.format(TS_FMT));
            payload.put("timestamp", now.format(FULL_FMT));
            payload.put("serverEpochMs", System.currentTimeMillis());
            payload.put("feedItem", feedEntry);
            payload.put("snapshot", buildRealtimeSnapshot(null));

            for (ClientSub sub : clients) {
                try {
                    sub.emitter.send(SseEmitter.event().name("seat-event").data(payload));
                } catch (Exception ex) {
                    clients.remove(sub);
                }
            }
        } catch (Exception ex) {
            log.warn("SSE broadcast error: {}", ex.getMessage());
        }
    }

    @Scheduled(fixedRate = 15000L)
    public void sendHeartbeat() {
        if (clients.isEmpty()) return;
        Map<String, Object> hb = new LinkedHashMap<String, Object>();
        hb.put("clock", LocalDateTime.now().format(TS_FMT));
        hb.put("serverEpochMs", System.currentTimeMillis());
        hb.put("connections", clients.size());
        for (ClientSub sub : clients) {
            try {
                sub.emitter.send(SseEmitter.event().name("heartbeat").data(hb));
            } catch (Exception ex) {
                clients.remove(sub);
            }
        }
    }

    public Map<String, Object> buildRealtimeSnapshot(Long filterRoomId) {
        LocalDate today = LocalDate.now();
        LocalTime nowTime = LocalTime.now();
        List<StudyRoom> rooms = studyRoomMapper.findAll(true);
        List<Reservation> todayActive = reservationMapper.findActiveByDate(today);
        Map<String, Object> pulse = reservationMapper.countTodayPulse(today);

        Map<Integer, Set<Long>> hourSeats = new HashMap<Integer, Set<Long>>();
        for (int h = 8; h < 21; h++) {
            hourSeats.put(h, new HashSet<Long>());
        }
        Set<Long> bookedReservationIds = new HashSet<Long>();
        List<Reservation> recentToday = reservationMapper.findRecentAll(1);
        for (Reservation r : recentToday) {
            if (!today.equals(r.getReserveDate())) continue;
            if ("CANCELLED".equals(r.getStatus())) continue;
            if (r.getId() != null) bookedReservationIds.add(r.getId());
            if (filterRoomId != null && !filterRoomId.equals(r.getRoomId())) continue;
            int sh = r.getStartTime().getHour();
            int eh = r.getEndTime().getHour() + (r.getEndTime().getMinute() > 0 ? 1 : 0);
            for (int h = Math.max(8, sh); h < Math.min(21, eh); h++) {
                hourSeats.get(h).add(r.getSeatId());
            }
        }
        for (Reservation r : todayActive) {
            if (r.getId() != null) bookedReservationIds.add(r.getId());
            if (filterRoomId != null && !filterRoomId.equals(r.getRoomId())) continue;
            int sh = r.getStartTime().getHour();
            int eh = r.getEndTime().getHour() + (r.getEndTime().getMinute() > 0 ? 1 : 0);
            for (int h = Math.max(8, sh); h < Math.min(21, eh); h++) {
                hourSeats.get(h).add(r.getSeatId());
            }
        }

        int totalCap = 0;
        for (StudyRoom r : rooms) {
            if (filterRoomId == null || filterRoomId.equals(r.getId())) {
                totalCap += r.getCapacity();
            }
        }
        HistoricalLoad history = historicalLoad(today, filterRoomId);

        List<Map<String, Object>> hourlyCompare = new ArrayList<Map<String, Object>>();
        for (int h = 8; h < 21; h++) {
            int actual = hourSeats.get(h).size();
            Double mean = history.days == 0 ? null : Math.round(history.totals[h] * 10.0 / history.days) / 10.0;
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("hour", String.format("%02d:00", h));
            item.put("hourNum", h);
            item.put("actualSeats", actual);
            item.put("historicalMeanSeats", mean);
            item.put("sampleDays", history.days);
            item.put("actualRate", totalCap > 0 ? Math.round((actual * 1000.0) / totalCap) / 10.0 : null);
            hourlyCompare.add(item);
        }

        List<Map<String, Object>> roomWaterLevels = new ArrayList<Map<String, Object>>();
        int totalInUseNow = 0;
        int totalFreeNow = 0;
        for (StudyRoom room : rooms) {
            List<Seat> seats = seatMapper.findByRoomId(room.getId());
            int cap = seats.size();
            int maint = 0;
            for (Seat s : seats) {
                if (!"AVAILABLE".equals(s.getStatus())) maint++;
            }
            Set<Long> activeSet = new HashSet<Long>();
            int inUse = 0, tempLeave = 0, pending = 0;
            for (Reservation r : todayActive) {
                if (!room.getId().equals(r.getRoomId())) continue;
                if (r.getEndTime().isAfter(nowTime)
                        && (!r.getStartTime().isAfter(nowTime) || "IN_USE".equals(r.getStatus()) || "TEMP_LEAVE".equals(r.getStatus()))) {
                    if (activeSet.add(r.getSeatId())) {
                        if ("IN_USE".equals(r.getStatus())) inUse++;
                        else if ("TEMP_LEAVE".equals(r.getStatus())) tempLeave++;
                        else if ("PENDING_CHECKIN".equals(r.getStatus())) pending++;
                    }
                }
            }
            int usable = Math.max(1, cap - maint);
            int occupied = activeSet.size();
            int free = Math.max(0, cap - maint - occupied);
            double rate = Math.round((occupied * 1000.0) / usable) / 10.0;
            totalInUseNow += occupied;
            totalFreeNow += free;

            Map<String, Object> rm = new LinkedHashMap<String, Object>();
            rm.put("roomId", room.getId());
            rm.put("roomCode", room.getRoomCode());
            rm.put("roomName", room.getRoomName());
            rm.put("floor", room.getFloor());
            rm.put("roomType", room.getRoomType());
            rm.put("capacity", cap);
            rm.put("maintenanceCount", maint);
            rm.put("occupiedCount", occupied);
            rm.put("availableCount", free);
            rm.put("inUseCount", inUse);
            rm.put("tempLeaveCount", tempLeave);
            rm.put("pendingCount", pending);
            rm.put("occupancyRate", rate);
            roomWaterLevels.add(rm);
        }

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("date", today.toString());
        out.put("serverTime", LocalDateTime.now().format(FULL_FMT));
        out.put("serverClock", LocalDateTime.now().format(TS_FMT));
        out.put("serverEpochMs", System.currentTimeMillis());
        out.put("todayBookedCount", bookedReservationIds.size());
        out.put("totalCapacity", totalCap);
        out.put("totalOccupiedNow", totalInUseNow);
        out.put("totalFreeNow", totalFreeNow);
        out.put("inUseCount", intVal(pulse, "inUseCount"));
        out.put("tempLeaveCount", intVal(pulse, "tempLeaveCount"));
        out.put("pendingCheckinCount", intVal(pulse, "pendingCheckinCount"));
        out.put("completedTodayCount", intVal(pulse, "completedTodayCount"));
        out.put("violationTodayCount", intVal(pulse, "violationTodayCount"));
        out.put("pendingIncidentsCount", seatIncidentMapper.countPending());
        out.put("pendingAppealsCount", appealMapper.findAll("PENDING").size());
        out.put("activeSseClients", clients.size());
        out.put("hourlyCompare", hourlyCompare);
        out.put("roomWaterLevels", roomWaterLevels);
        return out;
    }

    private static final class HistoricalLoad {
        final LocalDate today;
        final long builtAt = System.currentTimeMillis();
        final int[] totals = new int[24];
        int days;
        HistoricalLoad(LocalDate today) { this.today = today; }
    }

    // 历史基线与今日柱形都按每小时有预约的不同座位统计，不把历史均值标作预测值。
    private final Map<Long, HistoricalLoad> historyByRoom = new HashMap<>();
    private synchronized HistoricalLoad historicalLoad(LocalDate today, Long roomId) {
        HistoricalLoad cached = historyByRoom.get(roomId);
        if (cached != null && today.equals(cached.today) && System.currentTimeMillis() - cached.builtAt < 600000L) return cached;
        HistoricalLoad load = new HistoricalLoad(today);
        Map<LocalDate, Map<Integer, Set<Long>>> daily = new HashMap<>();
        for (Reservation r : reservationMapper.findRecentAll(28)) {
            LocalDate day = r.getReserveDate();
            if (!day.isBefore(today) || day.isBefore(today.minusDays(28)) || "CANCELLED".equals(r.getStatus())) continue;
            if (roomId != null && !roomId.equals(r.getRoomId())) continue;
            int end = r.getEndTime().getHour() + (r.getEndTime().getMinute() == 0 ? 0 : 1);
            for (int h = Math.max(8, r.getStartTime().getHour()); h < Math.min(21, end); h++) {
                daily.computeIfAbsent(day, k -> new HashMap<>()).computeIfAbsent(h, k -> new HashSet<>()).add(r.getSeatId());
            }
        }
        load.days = daily.size();
        for (Map<Integer, Set<Long>> day : daily.values()) {
            day.forEach((h, ids) -> load.totals[h] += ids.size());
        }
        if (historyByRoom.size() >= 64) historyByRoom.clear();
        historyByRoom.put(roomId, load);
        return load;
    }

    private int intVal(Map<String, Object> map, String key) {
        if (map == null || map.get(key) == null) return 0;
        return ((Number) map.get(key)).intValue();
    }
}
