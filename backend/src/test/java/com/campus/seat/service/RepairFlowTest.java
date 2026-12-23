package com.campus.seat.service;

import com.campus.seat.common.BusinessException;
import com.campus.seat.entity.*;
import com.campus.seat.mapper.*;
import org.junit.jupiter.api.BeforeEach;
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
class RepairFlowTest {
    @MockBean private RealtimeEventService events;
    @MockBean private SeatScheduleTask schedule;
    @MockBean private DailyOccupancyBootstrapService bootstrap;
    @Autowired private JdbcTemplate db;
    @Autowired private FeedbackService service;
    @Autowired private FeedbackMapper mapper;
    @Autowired private SeatMapper seats;
    @Autowired private RoomSeatService rooms;
    private final List<Long> ids=new ArrayList<>();
    private Long student,admin;
    private Seat seat;

    @BeforeEach void prepare() {
        student=db.queryForObject("SELECT MIN(id) FROM sys_user WHERE role='STUDENT' AND status=1",Long.class);
        admin=db.queryForObject("SELECT MIN(id) FROM sys_user WHERE role IN ('ADMIN','SUPER_ADMIN') AND status=1",Long.class);
        assertNotNull(student);assertNotNull(admin);
        Seat sample=seats.findAllAvailable().get(0);
        seat=new Seat();seat.setRoomId(sample.getRoomId());seat.setRowIdx(98);seat.setColIdx(98);
        seat.setSeatNo("T"+UUID.randomUUID().toString().substring(0,7).toUpperCase(Locale.ROOT));
        seat.setHasWindow(0);seat.setHasLamp(1);seat.setHasPower(1);seat.setZoneLabel("回滚测试");
        seat.setQrToken(UUID.randomUUID().toString().replace("-",""));seat.setStatus("AVAILABLE");
        seats.insert(seat);assertNotNull(seat.getId());
    }
    @AfterTransaction void rolledBack() {
        if(seat!=null && seat.getId()!=null) assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM seat WHERE id=?",Integer.class,seat.getId()));
        for(Long id:ids) assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM sys_feedback WHERE id=?",Integer.class,id));
    }
    private Feedback report(String title) {
        Feedback f=service.submit(student,"测试学生","FACILITY",seat.getRoomId(),seat.getSeatNo().toLowerCase(Locale.ROOT),title,"回滚测试，设备无法正常使用");
        ids.add(f.getId());assertEquals(seat.getId(),f.getSeatId());return f;
    }
    private Feedback reply(Feedback f,String status,String action) {
        return service.reply(admin,"测试馆员",f.getId(),status,"已完成现场核查",action,f.getStatus());
    }
    private Map<?,?> onMap() {
        List<?> items=(List<?>)rooms.getRoomSeatMap(seat.getRoomId(),LocalDate.now(),LocalTime.of(10,0),LocalTime.of(11,0),student).get("seats");
        return items.stream().map(x->(Map<?,?>)x).filter(x->seat.getId().equals(x.get("id"))).findFirst().orElseThrow(AssertionError::new);
    }
    @Test void submissionDoesNotBlockAndRepairReopensAfterConfirmation() {
        Feedback f=report("台灯频闪");
        assertEquals("PENDING",onMap().get("repairStatus"));assertEquals("AVAILABLE",onMap().get("deviceStatus"));
        Feedback accepted=reply(f,"PROCESSING","HOLD");
        assertEquals(1,accepted.getRepairHeld());assertEquals("MAINTENANCE",onMap().get("deviceStatus"));
        assertEquals("PROCESSING",onMap().get("repairStatus"));
        Feedback done=reply(accepted,"RESOLVED","REOPEN");
        assertEquals("RESOLVED",done.getStatus());assertEquals("AVAILABLE",onMap().get("deviceStatus"));
        assertNull(onMap().get("repairStatus"));assertEquals(0,mapper.openRepairs(seat.getId()));
        assertThrows(BusinessException.class,()->reply(done,"PROCESSING","HOLD"));
    }
    @Test void rejectDuplicateAndInvalidSeat() {
        report("插座松动");
        assertThrows(BusinessException.class,()->report("插座松动"));
        assertThrows(BusinessException.class,()->service.submit(student,"测试学生","FACILITY",seat.getRoomId(),"NOT-A-SEAT","座椅损坏","回滚测试，座椅无法使用"));
        assertEquals(1,mapper.openRepairs(seat.getId()));
    }
    @Test void anotherOpenRepairPreventsReopening() {
        Feedback first=reply(report("插座松动"),"PROCESSING","HOLD");
        Feedback second=report("桌面破损");assertEquals(1,second.getOtherRepairs());
        assertThrows(BusinessException.class,()->reply(first,"RESOLVED","REOPEN"));
        assertThrows(BusinessException.class,()->rooms.updateSeatStatus(seat.getId(),"AVAILABLE"));
        assertEquals("MAINTENANCE",seats.findById(seat.getId()).getStatus());
        reply(first,"RESOLVED","NONE");
        assertEquals("AVAILABLE",reply(second,"RESOLVED","REOPEN").getDeviceStatus());
    }
    @Test void manualClosureCannotBeReleasedByRepair() {
        seats.updateStatusWithVersion(seat.getId(),"MAINTENANCE",0);
        Feedback f=report("台灯损坏");assertEquals(0,f.getRepairHeld());
        assertThrows(BusinessException.class,()->reply(f,"RESOLVED","REOPEN"));
        assertEquals("MAINTENANCE",reply(f,"RESOLVED","NONE").getDeviceStatus());
    }
    private void verifyCommitmentGuard() {
        Feedback f=report("座椅损坏");assertEquals(1,f.getCommitted());
        assertThrows(BusinessException.class,()->reply(f,"PROCESSING","HOLD"));
        assertThrows(BusinessException.class,()->rooms.updateSeatStatus(seat.getId(),"MAINTENANCE"));
        Feedback accepted=reply(f,"PROCESSING","NONE");
        assertEquals("PROCESSING",accepted.getStatus());assertEquals("AVAILABLE",accepted.getDeviceStatus());
    }
    @Test void futureBookingProtected() {
        db.update("INSERT INTO reservation(reservation_no,user_id,room_id,seat_id,reserve_date,start_time,end_time,status,source,checkin_deadline,extend_count,remark,version) VALUES(?,?,?,?,CURDATE()+INTERVAL 1 DAY,'09:00','10:00','PENDING_CHECKIN','MANUAL',TIMESTAMP(CURDATE()+INTERVAL 1 DAY,'09:10:00'),0,'报修回滚测试',0)","REPAIR"+seat.getSeatNo(),student,seat.getRoomId(),seat.getId());
        verifyCommitmentGuard();
    }
    @Test void offeredSeatProtected() {
        db.update("INSERT INTO waitlist(user_id,room_id,seat_id,reserve_date,start_time,end_time,status,offered_seat_id,offer_deadline) VALUES(?,?,?,CURDATE()+INTERVAL 1 DAY,'09:00','10:00','OFFERED',?,NOW()+INTERVAL 10 MINUTE)",student,seat.getRoomId(),seat.getId(),seat.getId());
        verifyCommitmentGuard();
    }
    @Test void staleReplyRejectedAndGeneralFeedbackSupported() {
        Feedback f=service.submit(student,"测试学生","SUGGESTION",null,"","增加指引","建议在入口增加指引标识");ids.add(f.getId());
        assertThrows(BusinessException.class,()->reply(f,"PROCESSING","HOLD"));
        Feedback accepted=reply(f,"PROCESSING","NONE");
        assertThrows(BusinessException.class,()->reply(f,"RESOLVED","NONE"));
        assertEquals("RESOLVED",reply(accepted,"RESOLVED","NONE").getStatus());
    }
}
