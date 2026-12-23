package com.campus.seat.service;

import com.campus.seat.common.BusinessException;
import com.campus.seat.mapper.RoomUsageMapper.Row;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RoomUsageServiceTest {
    private final LocalDate today = LocalDate.of(2027,1,2);
    private final List<Row> rows = new ArrayList<>();
    private final RoomUsageService service = new RoomUsageService((start,end) -> rows);
    private Row add(long id, int daysAgo, String a, String b) {
        Row r = new Row(); r.roomId=1L; r.seatId=id; r.day=today.minusDays(daysAgo);
        r.openTime=LocalTime.of(8,30); r.closeTime=LocalTime.of(21,0); r.endTime=r.closeTime;
        if (a!=null) r.entered=r.day.atTime(LocalTime.parse(a));
        if (b!=null) r.exited=r.day.atTime(LocalTime.parse(b));
        rows.add(r); return r;
    }
    @Test void overlapBoundariesAndEmptySeat() {
        add(1,1,"08:10","09:40"); add(1,1,"08:40","09:10"); add(1,1,"09:10","10:30");
        add(2,1,null,null).day=null;
        RoomUsageService.Room r=service.compute(7,today).rooms.get(0);
        assertEquals(2,r.seats.size()); assertEquals(1800,r.open[8]); assertEquals(1800,r.used[8]);
        assertEquals(3600,r.used[9]); assertEquals(1800,r.used[10]); assertEquals(7200,r.seats.get(0).seconds);
        assertEquals(0,r.seats.get(1).seconds); assertEquals(1,r.activeDays);
    }
    @Test void excludesUnfinishedFutureAndOldVisits() {
        add(1,8,"09:00","11:00"); add(1,2,"09:00",null); add(1,0,"08:45","09:15");
        RoomUsageService.Report data=service.compute(7,today);
        assertEquals("2026-12-26",data.start); assertEquals("2027-01-01",data.end);
        assertEquals(0,data.rooms.get(0).activeDays); assertNull(data.rooms.get(0).seats.get(0).last);
    }
    @Test void resetsBetweenDaysAndClipsAtBookedEndAndClose() {
        add(1,2,"20:30","21:30"); add(1,1,"09:00","12:00").endTime=LocalTime.of(10,30);
        RoomUsageService.Room r=service.compute(14,today).rooms.get(0);
        assertEquals(7200,r.seats.get(0).seconds);assertEquals(2,r.activeDays);assertEquals(2,r.seats.get(0).activeDays);
        assertEquals("2027-01-01",r.seats.get(0).last);assertEquals(0,r.used[21]);
    }
    @Test void boundsAndEmptyInventory() {
        assertThrows(BusinessException.class,()->service.compute(90,today));assertTrue(service.compute(30,today).rooms.isEmpty());
    }
}
