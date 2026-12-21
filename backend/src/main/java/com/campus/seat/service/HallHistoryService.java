package com.campus.seat.service;

import com.campus.seat.common.BusinessException;
import com.campus.seat.entity.Reservation;
import com.campus.seat.mapper.HallHistoryMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class HallHistoryService {
    private final HallHistoryMapper mapper;

    public HallHistoryService(HallHistoryMapper mapper) { this.mapper = mapper; }

    @Transactional(readOnly = true)
    public Map<String, Object> history(LocalDate requested) {
        return history(requested, LocalDateTime.now());
    }

    Map<String, Object> history(LocalDate requested, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        if (requested != null && requested.isAfter(today)) throw new BusinessException("不能回放未来日期");
        List<LocalDate> dates = mapper.availableDates(now);
        LocalDate day = requested != null ? requested : dates.isEmpty() ? today : dates.get(0);
        int until = day.equals(today) ? Math.max(480, Math.min(1260, now.getHour() * 60 + now.getMinute())) : 1260;
        List<Reservation> rows = dates.contains(day) ? mapper.dayRows(day, now) : Collections.emptyList();
        List<Map<String, Object>> spans = new ArrayList<>();
        List<Set<Long>> booked = new ArrayList<>();
        for (int i = 0; i < 13; i++) booked.add(new HashSet<>());
        for (Reservation r : rows) {
            // 预约席位按小时去重。未签到的预约也计入预约量，但不会被画为有人在座。
            if (r.getStartTime() != null && r.getEndTime() != null && r.getSeatId() != null) {
                int start = r.getStartTime().toSecondOfDay();
                int end = r.getEndTime().toSecondOfDay();
                for (int h = 8; h < 21; h++) {
                    if (start < (h + 1) * 3600 && end > h * 3600) booked.get(h - 8).add(r.getSeatId());
                }
            }
            if (r.getCheckinTime() == null || r.getRoomCode() == null || r.getSeatNo() == null) continue;
            long enter = Math.max(480, ChronoUnit.MINUTES.between(day.atStartOfDay(), r.getCheckinTime()));
            if (enter > until || enter >= 1260) continue;
            Long leave = r.getCheckoutTime() == null ? null : Math.min(1260, ChronoUnit.MINUTES.between(day.atStartOfDay(), r.getCheckoutTime()));
            if (leave != null && leave <= enter) continue;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("room", r.getRoomCode());
            item.put("seat", r.getSeatNo());
            item.put("enter", enter);
            item.put("leave", leave);
            spans.add(item);
        }
        List<Map<String, Object>> hourly = new ArrayList<>();
        for (int h = 8; h < 21; h++) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("hourNum", h);
            row.put("hour", String.format("%02d:00", h));
            row.put("actualSeats", booked.get(h - 8).size());
            hourly.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("dates", dates);
        out.put("date", day.toString());
        out.put("until", until);
        out.put("spans", spans);
        out.put("hourly", hourly);
        return out;
    }
}
