package com.campus.seat.service;

import com.campus.seat.common.BusinessException;
import com.campus.seat.entity.Reservation;
import com.campus.seat.mapper.HallHistoryMapper;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class HallHistoryServiceTest {
    private final LocalDate day = LocalDate.of(2026,12,19);
    private final List<LocalDate> days = new ArrayList<>(Arrays.asList(day, day.minusDays(3)));
    private final HallHistoryService service = new HallHistoryService(new HallHistoryMapper() {
        public List<LocalDate> availableDates(LocalDateTime now) { return days; }
        public List<Reservation> dayRows(LocalDate date, LocalDateTime now) {
            Reservation r = new Reservation();
            r.setStartTime(LocalTime.of(8,0)); r.setEndTime(LocalTime.of(9,0));
            r.setSeatId(1L); r.setRoomCode("101"); r.setSeatNo("A01");
            r.setCheckinTime(date.atTime(7,55)); r.setCheckoutTime(date.atTime(9,0));
            return Arrays.asList(r,r);
        }
    });

    @Test void lastAvailableDayAfterMidnight() {
        Map<String,Object> result = service.history(null,day.plusDays(1).atTime(1,0));
        assertEquals(day.toString(),result.get("date"));
        assertEquals(1260,result.get("until"));
        List<?> hourly = (List<?>)result.get("hourly");
        assertEquals(13,hourly.size());
        assertEquals(1,((Map<?,?>)hourly.get(0)).get("actualSeats"));
        assertEquals(0,((Map<?,?>)hourly.get(1)).get("actualSeats"));
        Map<?,?> first = (Map<?,?>)((List<?>)result.get("spans")).get(0);
        assertEquals(480L,first.get("enter"));
    }
    @Test void choosePastDayAndRespectToday() {
        LocalDateTime now = day.atTime(15,7);
        assertEquals(907,service.history(null,now).get("until"));
        assertEquals(day.minusDays(3).toString(),service.history(day.minusDays(3),now).get("date"));
        assertThrows(BusinessException.class,()->service.history(day.plusDays(1),now));
    }
    @Test void emptyHistoryDoesNotInventRecords() {
        days.clear();
        Map<String,Object> result = service.history(null,day.atTime(1,30));
        assertEquals(Collections.emptyList(),result.get("spans"));
        assertEquals(Collections.emptyList(),result.get("dates"));
    }
}
