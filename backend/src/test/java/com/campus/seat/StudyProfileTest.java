package com.campus.seat;

import com.campus.seat.entity.Reservation;
import com.campus.seat.mapper.ReservationMapper;
import com.campus.seat.service.ReservationService;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StudyProfileTest {
    private final ReservationMapper mapper = mock(ReservationMapper.class);
    private final ReservationService service = new ReservationService(mapper, null, null, null, null, null, null, null, null, null, null);

    private Reservation row(String status, int offset) {
        Reservation row = new Reservation();
        row.setStatus(status);
        row.setReserveDate(LocalDate.now().plusDays(offset));
        row.setStartTime(LocalTime.of(14, 0));
        row.setRoomName("静音室");
        return row;
    }

    @Test void emptyProfileHasNoInventedSuccessRate() {
        Map<String,Object> profile = service.getUserStudyHeatmap(1L, 90);
        assertNull(profile.get("punctualityRate"));
        assertEquals(0, profile.get("completedSessions"));
        assertEquals(0.0, profile.get("totalHours"));
        verify(mapper).findRecentHistoryByUser(1L, 89);
    }

    @Test void onlyFinishedAndViolatedSessionsCount() {
        when(mapper.findRecentHistoryByUser(1L, 89)).thenReturn(Arrays.asList(
            row("COMPLETED", -3), row("NO_SHOW_VIOLATION", -2), row("COMPLETED", -1),
            row("IN_USE", 0), row("CANCELLED", -1), row("COMPLETED", 1)));
        Map<String,Object> profile = service.getUserStudyHeatmap(1L, 90);
        assertEquals(2, profile.get("completedSessions"));
        assertEquals(1, profile.get("violationSessions"));
        assertEquals(66.7, profile.get("punctualityRate"));
        assertEquals("静音室", profile.get("favoriteRoom"));
    }

    @Test void totalHoursRoundOnlyAfterAddingMinutes() {
        Map<String,Object> first = new HashMap<>(), second = new HashMap<>();
        first.put("minutes", 32); second.put("minutes", 32);
        when(mapper.findUserDailyStudyHeatmap(1L,90)).thenReturn(Arrays.asList(first,second));
        Map<String,Object> profile = service.getUserStudyHeatmap(1L,90);
        assertEquals(1.1,profile.get("totalHours"));
        assertEquals(0.5,first.get("hours"));
        assertEquals(2,profile.get("activeDays"));
    }

    @Test void weeklySessionBounds() {
        LocalDate day = LocalDate.now().minusDays(2);
        Reservation a = row("COMPLETED", -2);
        a.setEndTime(LocalTime.of(16,0)); a.setCheckinTime(day.atTime(14,9,30)); a.setCheckoutTime(day.atTime(16,11));
        a.setRoomId(1L); a.setRoomCode("101"); a.setSeatId(2L); a.setSeatNo("A02");
        Reservation b = row("COMPLETED", -2);
        b.setEndTime(LocalTime.of(20,0)); b.setCheckinTime(day.atTime(18,0)); b.setCheckoutTime(day.atTime(18,25));
        Reservation bad = row("CANCELLED",-2);
        bad.setCheckinTime(day.atTime(8,0)); bad.setEndTime(LocalTime.of(9,0)); bad.setCheckoutTime(day.atTime(9,0));
        Reservation missing = row("COMPLETED",-2); missing.setEndTime(LocalTime.of(13,0)); missing.setCheckinTime(day.atTime(12,0));
        when(mapper.findRecentHistoryByUser(1L,89)).thenReturn(Arrays.asList(a,b,bad,missing,row("PENDING_CHECKIN",0),row("NO_SHOW_VIOLATION",-1)));
        Map<String,Object> profile = service.getUserStudyHeatmap(1L,90);
        List<?> list = (List<?>)profile.get("studySessions");
        assertEquals(2,list.size());
        Map<?,?> first=(Map<?,?>)list.get(0);
        assertEquals(110L,first.get("minutes")); assertEquals(50970L,first.get("startSecond"));
        assertEquals(25L,((Map<?,?>)list.get(1)).get("minutes")); assertEquals("A02",first.get("seatNo"));
        assertFalse(first.containsKey("qrToken")); assertFalse(first.containsKey("userId"));
        assertNotNull(profile.get("asOf"));
    }
}
