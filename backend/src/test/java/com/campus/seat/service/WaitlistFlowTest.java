package com.campus.seat.service;

import com.campus.seat.common.BusinessException;
import com.campus.seat.entity.*;
import com.campus.seat.mapper.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.Rollback;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
@Rollback
class WaitlistFlowTest {
    @MockBean private RealtimeEventService events;
    @MockBean private SeatScheduleTask schedule;
    @MockBean private DailyOccupancyBootstrapService bootstrap;
    @Autowired private JdbcTemplate db;
    @Autowired private WaitlistService queue;
    @Autowired private WaitlistMapper mapper;
    @Autowired private SeatMapper seats;
    @Autowired private ReservationMapper reservations;
    @Autowired private ReservationService booking;
    @Autowired private RoomSeatService map;
    private final LocalDate date=LocalDate.now().plusDays(1);
    private final LocalTime start=LocalTime.of(9,0), end=LocalTime.of(10,0);
    private final List<Long> entries=new ArrayList<>(), created=new ArrayList<>();
    private List<Long> people;
    private Seat seat;
    private Reservation initial;

    private void prepare() {
        people=db.queryForList("SELECT id FROM sys_user u WHERE role='STUDENT' AND status=1 AND credit_score>=90 "
            +"AND NOT EXISTS (SELECT 1 FROM reservation WHERE user_id=u.id AND reserve_date=? AND status<>'CANCELLED') "
            +"AND NOT EXISTS (SELECT 1 FROM waitlist WHERE user_id=u.id AND reserve_date=?) ORDER BY id DESC LIMIT 4", Long.class,date,date);
        assertEquals(4,people.size(),"需要四个明天没有预约的测试账号");
        seat=seats.findAllAvailable().stream().filter(s->reservations.countSeatOverlap(s.getId(),date,start,end,null)==0)
            .filter(s->db.queryForObject("SELECT COUNT(*) FROM waitlist WHERE room_id=? AND reserve_date=? AND status IN ('WAITING','OFFERED')",Integer.class,s.getRoomId(),date)==0)
            .findFirst().orElseThrow(()->new AssertionError("没有可隔离的座位"));
        initial=booking.createReservation(people.get(0),seat.getId(),date,start,end,"MANUAL","候补回滚测试");
        created.add(initial.getId());
    }
    private Waitlist join(int i) {
        Waitlist w=queue.joinWaitlist(people.get(i),seat.getRoomId(),seat.getId(),date,start,end,false,false);
        entries.add(w.getId());return w;
    }
    @AfterTransaction void rolledBack() {
        for (Long id:entries) assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM waitlist WHERE id=?",Integer.class,id));
        for (Long id:created) assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM reservation WHERE id=?",Integer.class,id));
    }
    @Test void firstDeclinesSecondExpiresThirdConfirms() {
        prepare(); Waitlist a=join(1), b=join(2), c=join(3);
        assertEquals(1,a.getQueuePosition());assertEquals(2,b.getQueuePosition());assertEquals(3,c.getQueuePosition());
        booking.cancelReservation(people.get(0),initial.getId(),false);
        Waitlist offered=mapper.findById(a.getId());assertEquals("OFFERED",offered.getStatus());assertNotNull(offered.getDeadlineEpochMs());
        assertEquals("WAITING",mapper.findById(b.getId()).getStatus());assertEquals(2,mapper.findById(b.getId()).getQueuePosition());
        assertEquals(1,reservations.countSeatOverlap(seat.getId(),date,start,end,null));
        assertEquals(0,reservations.countSeatOverlap(seat.getId(),date,end,end.plusMinutes(30),null));
        assertTrue(reservations.findHolds(date).stream().anyMatch(r->seat.getId().equals(r.getSeatId())));
        List<?> layout=(List<?>)map.getRoomSeatMap(seat.getRoomId(),date,start,end,people.get(3)).get("seats");
        assertTrue(layout.stream().map(s->(Map<?,?>)s).anyMatch(s->seat.getId().equals(s.get("id")) && "WAITLIST_HOLD".equals(s.get("displayState"))));
        queue.cancelWaitlist(people.get(1),a.getId());
        assertEquals("CANCELLED",mapper.findById(a.getId()).getStatus());
        Waitlist second=mapper.findById(b.getId());assertEquals("OFFERED",second.getStatus());
        second.setOfferDeadline(LocalDateTime.now().minusSeconds(1));mapper.change(second,"OFFERED","OFFERED");
        queue.expireOffersAndCascade();assertEquals("EXPIRED",mapper.findById(b.getId()).getStatus());
        assertEquals("OFFERED",mapper.findById(c.getId()).getStatus());
        Reservation r=booking.confirmWaitlistOffer(people.get(3),c.getId());created.add(r.getId());
        assertEquals("WAITLIST",r.getSource());assertEquals("PENDING_CHECKIN",r.getStatus());
        assertEquals("CONFIRMED",mapper.findById(c.getId()).getStatus());
        assertEquals(1,reservations.countSeatOverlap(seat.getId(),date,start,end,null));
        assertThrows(BusinessException.class,()->booking.confirmWaitlistOffer(people.get(3),c.getId()));
    }
    @Test void ordinaryBookingsCannotTakeTheHold() {
        prepare(); Waitlist w=join(1);booking.cancelReservation(people.get(0),initial.getId(),false);
        assertThrows(BusinessException.class,()->booking.createReservation(people.get(2),seat.getId(),date,start,end,"MANUAL",""));
        assertEquals("OFFERED",mapper.findById(w.getId()).getStatus());
    }
    @Test void duplicateWaitAndForeignConfirmationRejected() {
        prepare();Waitlist w=join(1);assertThrows(BusinessException.class,()->join(1));
        booking.cancelReservation(people.get(0),initial.getId(),false);
        assertThrows(BusinessException.class,()->booking.confirmWaitlistOffer(people.get(2),w.getId()));
    }
    @Test void cutoffNeverOutlastsCheckinWindow() {
        Waitlist w=new Waitlist();w.setReserveDate(date);w.setStartTime(start);w.setEndTime(end);
        assertEquals(date.atTime(9,10),WaitlistService.deadline(w,date.atTime(9,5),15,10));
        assertEquals(date.atTime(8,15),WaitlistService.deadline(w,date.atTime(8,0),15,10));
    }
}
