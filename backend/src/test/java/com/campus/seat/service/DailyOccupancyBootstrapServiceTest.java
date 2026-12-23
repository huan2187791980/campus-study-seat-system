package com.campus.seat.service;

import com.campus.seat.entity.Reservation;
import java.time.LocalDateTime;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DailyOccupancyBootstrapServiceTest {
    private final LocalDateTime now = LocalDateTime.of(2026, 12, 20, 15, 0);

    private Reservation row(String status, int minutesAgo) {
        Reservation r = new Reservation();
        r.setStatus(status);
        r.setCreatedAt(now.minusMinutes(minutesAgo + 20));
        r.setCheckinTime(now.minusMinutes(minutesAgo + 5));
        r.setLeaveStartTime(now.minusMinutes(minutesAgo));
        return r;
    }

    @Test void restoresRecordedTimesAndOrdersNewestFirst() {
        List<Map<String,Object>> data = DailyOccupancyBootstrapService.initialFeed(Arrays.asList(
            row("PENDING_CHECKIN", 10), row("IN_USE", 6), row("TEMP_LEAVE", 2)), now);
        assertEquals(3, data.size());
        assertEquals("2026-12-20 14:58:00", data.get(0).get("timestamp"));
        assertEquals("TEMP_LEAVE", data.get(0).get("type"));
        assertEquals("14:49:00", data.get(1).get("clock"));
        assertEquals("CHECKED_IN", data.get(1).get("type"));
        assertEquals("14:30:00", data.get(2).get("clock"));
        assertEquals("RESERVATION_CREATED", data.get(2).get("type"));
    }

    @Test void excludesMissingFutureAndCancelledEvents() {
        Reservation missing = row("IN_USE", 5);
        missing.setCheckinTime(null);
        assertTrue(DailyOccupancyBootstrapService.initialFeed(Arrays.asList(missing,
            row("TEMP_LEAVE", -1), row("CANCELLED", 2)), now).isEmpty());
    }

    @Test void selectsLatestTwelveAfterSorting() {
        List<Reservation> rows = new ArrayList<>();
        for (int i = 30; i >= 0; i--) rows.add(row("TEMP_LEAVE", i));
        List<Map<String,Object>> data = DailyOccupancyBootstrapService.initialFeed(rows, now);
        assertEquals(12, data.size());
        assertEquals("15:00:00", data.get(0).get("clock"));
        assertEquals("14:49:00", data.get(11).get("clock"));
    }

    @Test void disabledModeDoesNotSeedOnStartupOrRollover() {
        RealtimeEventService events = mock(RealtimeEventService.class);
        DailyOccupancyBootstrapService service = new DailyOccupancyBootstrapService(null, null, null, null, null, events);
        ReflectionTestUtils.setField(service, "demoEnabled", false);
        service.ensureTodayLiveOccupancy();
        service.run(null);
        service.checkDailyRollover();
        verifyNoInteractions(events);
    }
}
