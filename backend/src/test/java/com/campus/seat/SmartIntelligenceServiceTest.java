package com.campus.seat;

import com.campus.seat.common.BusinessException;
import com.campus.seat.entity.Reservation;
import com.campus.seat.entity.Seat;
import com.campus.seat.entity.StudyRoom;
import com.campus.seat.mapper.ReservationMapper;
import com.campus.seat.mapper.SeatMapper;
import com.campus.seat.mapper.StudyRoomMapper;
import com.campus.seat.mapper.UserMapper;
import com.campus.seat.service.SmartIntelligenceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SuppressWarnings("unchecked")
class SmartIntelligenceServiceTest {
    private final ReservationMapper bookings = mock(ReservationMapper.class);
    private final SeatMapper seats = mock(SeatMapper.class);
    private final StudyRoomMapper rooms = mock(StudyRoomMapper.class);
    private final SmartIntelligenceService service = new SmartIntelligenceService(bookings, seats, rooms, mock(UserMapper.class), null);
    private final LocalDate tomorrow = LocalDate.now().plusDays(1);

    private StudyRoom room(long id) {
        StudyRoom r = new StudyRoom();
        r.setId(id); r.setCapacity(2); r.setFloor((int) id); r.setRoomCode("R" + id);
        r.setRoomName("自习室" + id); r.setOpenTime(LocalTime.of(8, 0)); r.setCloseTime(LocalTime.of(21, 0));
        return r;
    }

    private Seat seat(long id, long room, int col, int lamp) {
        Seat s = new Seat();
        s.setId(id); s.setRoomId(room); s.setSeatNo("S" + id); s.setRowIdx(1); s.setColIdx(col);
        s.setStatus("AVAILABLE"); s.setHasLamp(lamp); s.setHasPower(1); s.setHasWindow(1);
        return s;
    }

    private Reservation booking(long id, String start, String end) {
        Reservation r = new Reservation();
        r.setRoomId(1L); r.setSeatId(id); r.setReserveDate(tomorrow); r.setStatus("PENDING_CHECKIN");
        r.setStartTime(LocalTime.parse(start)); r.setEndTime(LocalTime.parse(end));
        return r;
    }

    @BeforeEach void init() {
        when(rooms.findAll(true)).thenReturn(Arrays.asList(room(1), room(2)));
        List<Seat> layout = Arrays.asList(seat(1,1,1,0), seat(2,1,2,1), seat(3,2,1,0), seat(4,2,2,0));
        when(seats.findAllAvailable()).thenReturn(layout);
        when(seats.findRecommendationLayout()).thenReturn(layout);
        when(bookings.findRecentAll(28)).thenReturn(Collections.emptyList());
        when(bookings.findActiveByDate(tomorrow)).thenReturn(Collections.emptyList());
    }

    private List<Map<String,Object>> hourly() {
        return (List<Map<String,Object>>) service.forecastCrowd(1L, tomorrow).get("hourlyForecast");
    }

    @Test void coldStartUsesBookedSeatsOnly() {
        Map<String,Object> forecast = service.forecastCrowd(1L, tomorrow);
        assertEquals(0, forecast.get("sampleDays"));
        assertEquals(false, forecast.get("hasHistory"));
        List<Map<String,Object>> points = hourly();
        assertEquals(13, points.size());
        assertEquals("08:00", points.get(0).get("hour"));
        assertEquals("20:00", points.get(12).get("hour"));
        for (Map<String,Object> item : points) assertEquals(0.0, item.get("predictedRate"));
        List<Map<String,Object>> heat = (List<Map<String,Object>>) forecast.get("weeklyHeatmap");
        for (Map<String,Object> row : heat) for (Object val : (List<?>) row.get("slots")) assertNull(val);
    }

    @Test void consecutiveBookingsDoNotDoubleCount() {
        when(bookings.findActiveByDate(tomorrow)).thenReturn(Arrays.asList(booking(1,"14:00","14:30"), booking(1,"14:30","15:00")));
        Map<String,Object> point = hourly().get(6);
        assertEquals(1, point.get("actualBooked"));
        assertEquals(50.0, point.get("predictedRate"));
    }

    @Test void capacityIsNotCappedAtNinetySixPercent() {
        when(bookings.findActiveByDate(tomorrow)).thenReturn(Arrays.asList(booking(1,"20:00","21:00"),booking(2,"20:15","21:00")));
        Map<String,Object> point = hourly().get(12);
        assertEquals(100.0, point.get("predictedRate"));
        assertEquals(100.0, point.get("upperRate"));
        assertEquals(0, point.get("estimatedFreeSeats"));
    }

    @Test void historyExcludesNoShowsAndCancellations() {
        Reservation good = booking(1,"10:00","11:00"); good.setStatus("COMPLETED"); good.setReserveDate(LocalDate.now().minusDays(1));
        Reservation cancelled = booking(2,"10:00","11:00"); cancelled.setStatus("CANCELLED"); cancelled.setReserveDate(good.getReserveDate().minusDays(1));
        Reservation absent = booking(2,"10:00","11:00"); absent.setStatus("NO_SHOW_VIOLATION"); absent.setReserveDate(good.getReserveDate());
        when(bookings.findRecentAll(28)).thenReturn(Arrays.asList(good, cancelled, absent));
        assertEquals(1, service.forecastCrowd(1L, tomorrow).get("sampleDays"));
        assertEquals(50.0, hourly().get(2).get("predictedRate"));
    }

    @Test void partialFinalHourIsIncluded() {
        when(bookings.findActiveByDate(tomorrow)).thenReturn(Collections.singletonList(booking(1,"17:00","18:00")));
        Map<String,Object> advice = service.getPeakShiftAdvice(null,1L,tomorrow,LocalTime.of(14,0),LocalTime.of(17,30));
        assertEquals(50.0, advice.get("selectedPeakRate"));
        assertEquals(0.0, service.getPeakShiftAdvice(null,1L,tomorrow,LocalTime.of(14,0),LocalTime.of(17,0)).get("selectedPeakRate"));
    }

    @Test void roomAndLampAreRealConstraints() {
        List<Map<String,Object>> plan = service.buildMultiDayStudyPlan(null,tomorrow,1,LocalTime.of(14,0),LocalTime.of(17,30),null,true,true,1L,null,true);
        assertEquals(1, plan.size());
        Map<String,Object> seat = (Map<String,Object>) plan.get(0).get("seat");
        assertEquals(2L,seat.get("seatId"));
        assertEquals(0.0,plan.get(0).get("predictedPeakRate"));
        assertTrue(service.buildMultiDayStudyPlan(null,tomorrow,1,LocalTime.of(14,0),LocalTime.of(17,30),null,true,true,2L,null,true).isEmpty());
    }

    @Test void scoresAddUpAndBusySeatsAreExcluded() {
        when(bookings.findActiveByDate(tomorrow)).thenReturn(Collections.singletonList(booking(1,"14:00","15:00")));
        Map<String,Object> rec = service.recommendSeats(null,tomorrow,LocalTime.of(14,0),LocalTime.of(16,0),null,null,null,null,true,null,6);
        List<Map<String,Object>> list = (List<Map<String,Object>>) rec.get("recommendations");
        assertEquals(3,list.size());
        for (Map<String,Object> item : list) {
            assertNotEquals(1L,item.get("seatId"));
            Map<String,Integer> parts = (Map<String,Integer>) item.get("scoreParts");
            assertEquals(parts.values().stream().mapToInt(Integer::intValue).sum(),item.get("matchScore"));
            assertFalse(parts.containsKey("插座"));
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String,Object> candidate(long id) {
        Map<String,Object> data = service.recommendSeats(null,tomorrow,LocalTime.of(14,0),LocalTime.of(16,0),null,null,null,null,null,null,12);
        List<Map<String,Object>> rows = (List<Map<String,Object>>)data.get("recommendations");
        return rows.stream().filter(r -> Long.valueOf(id).equals(r.get("seatId"))).findFirst().orElse(null);
    }

    @Test void edgeSeatAndUnavailableNeighborAreDistinct() {
        when(bookings.findActiveByDate(tomorrow)).thenReturn(Collections.singletonList(booking(2,"15:00","16:10")));
        Map<String,Object> first = candidate(1);
        assertEquals("NONE",first.get("leftNeighbor"));
        assertEquals("BUSY",first.get("rightNeighbor"));
        assertEquals(0,first.get("freeNeighborCount"));
        assertEquals(1,first.get("neighborCount"));
        assertNull(candidate(2));
        Seat broken=seat(2,1,2,0); broken.setStatus("MAINTENANCE");
        when(seats.findRecommendationLayout()).thenReturn(Arrays.asList(seat(1,1,1,1),broken));
        assertEquals("MAINTENANCE",candidate(1).get("rightNeighbor"));
        assertEquals(1,candidate(1).get("usableInRoom"));
        assertNull(candidate(2));
    }

    @Test void acrossAnAisleIsNotANeighbor() {
        StudyRoom r=room(1); r.setRoomType("DISCUSSION");
        when(rooms.findAll(true)).thenReturn(Collections.singletonList(r));
        when(seats.findRecommendationLayout()).thenReturn(Arrays.asList(seat(1,1,1,1),seat(2,1,2,1),seat(3,1,3,1)));
        assertEquals("FREE",candidate(2).get("leftNeighbor"));
        assertEquals("NONE",candidate(2).get("rightNeighbor"));
        assertEquals("NONE",candidate(3).get("leftNeighbor"));
        assertEquals(1,candidate(2).get("freeNeighborCount"));
    }

    @Test void usesNearestNextStartAndAcceptsTouchingBoundaries() {
        when(bookings.findActiveByDate(tomorrow)).thenReturn(Arrays.asList(booking(1,"19:00","20:00"),booking(1,"12:40","14:00"),booking(1,"16:35","18:00"),booking(2,"16:00","17:00")));
        assertEquals("16:35",candidate(1).get("freeUntil"));
        assertEquals(155L,candidate(1).get("freeMinutes"));
        assertEquals(false,candidate(1).get("untilClose"));
        assertEquals(120L,candidate(2).get("freeMinutes"));
        assertEquals("21:00",candidate(3).get("freeUntil"));
        assertEquals(true,candidate(3).get("untilClose"));
    }

    @Test void invalidPlanRangesAreRejected() {
        assertThrows(BusinessException.class, () -> service.buildMultiDayStudyPlan(null,tomorrow,4,LocalTime.of(8,0),LocalTime.of(9,0),null,false,false));
        assertThrows(BusinessException.class, () -> service.buildMultiDayStudyPlan(null,tomorrow,2,LocalTime.of(20,45),LocalTime.of(21,0),null,false,false));
        assertThrows(BusinessException.class, () -> service.buildMultiDayStudyPlan(null,tomorrow,2,LocalTime.of(19,0),LocalTime.of(21,30),null,false,false));
    }
}
