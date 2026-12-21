package com.campus.seat.service;

import com.campus.seat.common.BusinessException;
import com.campus.seat.mapper.RoomUsageMapper;
import com.campus.seat.mapper.RoomUsageMapper.Row;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RoomUsageService {
    private final RoomUsageMapper mapper;
    public RoomUsageService(RoomUsageMapper mapper) { this.mapper = mapper; }

    public static class Report {
        public String start, end;
        public int days;
        public List<Room> rooms = new ArrayList<>();
    }
    public static class Room {
        public Long id;
        public String code, name;
        public int activeDays;
        public int[] open = new int[24], used = new int[24];
        public List<Seat> seats = new ArrayList<>();
        private final Set<LocalDate> dates = new HashSet<>();
    }
    public static class Seat {
        public Long id;
        public String no, last;
        public int seconds, activeDays;
        private LocalDate day;
        private int through;
    }

    @Transactional(readOnly=true)
    public Report usage(int days) { return compute(days, LocalDate.now()); }

    Report compute(int days, LocalDate until) {
        if (days != 7 && days != 14 && days != 30) throw new BusinessException("请选择 7、14 或 30 天");
        LocalDate start = until.minusDays(days);
        Report out = new Report();
        out.start = start.toString(); out.end = until.minusDays(1).toString(); out.days = days;
        Map<Long,Room> rooms = new LinkedHashMap<>();
        Map<Long,Seat> seats = new HashMap<>();
        for (Row row : mapper.rows(start, until)) {
            int open = row.openTime.toSecondOfDay(), close = row.closeTime.toSecondOfDay();
            Room room = rooms.computeIfAbsent(row.roomId, id -> {
                Room r = new Room(); r.id = id; r.code = row.roomCode; r.name = row.roomName;
                distribute(r.open, open, close);
                return r;
            });
            Seat seat = seats.computeIfAbsent(row.seatId, id -> {
                Seat s = new Seat(); s.id = id; s.no = row.seatNo; room.seats.add(s); return s;
            });
            if (row.day == null || row.entered == null || row.exited == null || row.endTime == null
                    || row.day.isBefore(start) || !row.day.isBefore(until)
                    || !row.day.equals(row.entered.toLocalDate()) || !row.exited.isAfter(row.entered)) continue;
            int from = Math.max(open, row.entered.toLocalTime().toSecondOfDay());
            int to = Math.min(close, row.endTime.toSecondOfDay());
            if (row.day.equals(row.exited.toLocalDate())) to = Math.min(to, row.exited.toLocalTime().toSecondOfDay());
            // 查询已按同座同日的签到时间排序，重叠的秒数只算一次。
            if (row.day.equals(seat.day)) from = Math.max(from, seat.through);
            if (from >= to) continue;
            if (!row.day.equals(seat.day)) seat.activeDays++;
            seat.day = row.day; seat.through = to; seat.last = row.day.toString();
            seat.seconds += to - from;
            room.dates.add(row.day); room.activeDays = room.dates.size();
            distribute(room.used, from, to);
        }
        out.rooms.addAll(rooms.values());
        return out;
    }

    private static void distribute(int[] hours, int from, int to) {
        for (int h = from/3600; h < 24 && h*3600 < to; h++) {
            hours[h] += Math.min(to, (h+1)*3600) - Math.max(from, h*3600);
        }
    }
}
