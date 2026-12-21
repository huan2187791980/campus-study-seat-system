package com.campus.seat.service;

import com.campus.seat.common.BusinessException;
import com.campus.seat.entity.*;
import com.campus.seat.mapper.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class WaitlistService {
    private final WaitlistMapper queue;
    private final StudyRoomMapper rooms;
    private final SeatMapper seats;
    private final ReservationMapper reservations;
    private final AuthService rules;
    private final NotificationService messages;
    private final RealtimeEventService events;
    private final UserMapper users;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DEADLINE = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss");

    public WaitlistService(WaitlistMapper queue, StudyRoomMapper rooms, SeatMapper seats, ReservationMapper reservations,
                           AuthService rules, NotificationService messages, RealtimeEventService events, UserMapper users) {
        this.queue=queue; this.rooms=rooms; this.seats=seats; this.reservations=reservations;
        this.rules=rules; this.messages=messages; this.events=events; this.users=users;
    }

    static LocalDateTime deadline(Waitlist w, LocalDateTime now, int minutes, int grace) {
        LocalDateTime lastCheckin=w.getReserveDate().atTime(w.getStartTime()).plusMinutes(grace);
        LocalDateTime lastBooking=w.getReserveDate().atTime(w.getEndTime()).minusMinutes(10);
        return Collections.min(Arrays.asList(now.plusMinutes(Math.max(1,minutes)),lastCheckin,lastBooking)).withNano(0);
    }
    private int grace() { return rules.getRuleInt("checkin_timeout_minutes",10); }
    private int window() { return rules.getRuleInt("waitlist_confirm_minutes",15); }
    private static boolean matches(Waitlist w,Seat s) {
        return s!=null && w.getRoomId().equals(s.getRoomId()) && "AVAILABLE".equals(s.getStatus())
                && (w.getSeatId()==null || w.getSeatId().equals(s.getId()))
                && (!Integer.valueOf(1).equals(w.getPreferWindow()) || Integer.valueOf(1).equals(s.getHasWindow()))
                && (!Integer.valueOf(1).equals(w.getPreferPower()) || Integer.valueOf(1).equals(s.getHasPower()));
    }
    private boolean free(Waitlist w, Seat s) {
        return reservations.countSeatOverlap(s.getId(),w.getReserveDate(),w.getStartTime(),w.getEndTime(),null)==0;
    }
    private String problem(Waitlist w, StudyRoom room, LocalDateTime now) {
        if (room==null || !Integer.valueOf(1).equals(room.getStatus())) return "目标自习室未开放";
        long minutes=Duration.between(w.getStartTime(),w.getEndTime()).toMinutes();
        if (minutes<30 || w.getStartTime().isBefore(room.getOpenTime()) || w.getEndTime().isAfter(room.getCloseTime())) return "请选择开放时间内至少 30 分钟的时段";
        if (w.getReserveDate().isBefore(now.toLocalDate()) || !deadline(w,now,window(),grace()).isAfter(now)) return "该时段已过可预约时间";
        User u=users.findById(w.getUserId());
        if (u==null || Integer.valueOf(0).equals(u.getStatus())) return "当前账号不可预约";
        boolean low=u.getCreditScore()<rules.getRuleInt("low_credit_threshold",75);
        int advance=low?1:rules.getRuleInt("max_advance_days",3);
        if (w.getReserveDate().isAfter(now.toLocalDate().plusDays(advance))) return "超过可提前预约的天数";
        int single=rules.getRuleInt("low_credit_max_hours",2)*60;
        int daily=low?single*2:rules.getRuleInt("max_daily_hours",8)*60;
        Integer used=reservations.sumUserReservedMinutesOnDate(w.getUserId(),w.getReserveDate());
        if ((low && minutes>single) || minutes+(used==null?0:used)>daily) return "已超过可预约时长";
        if (reservations.countUserOverlap(w.getUserId(),w.getReserveDate(),w.getStartTime(),w.getEndTime(),null)>0) return "你在此时段已有预约";
        return null;
    }

    @Transactional(rollbackFor=Exception.class,isolation=Isolation.READ_COMMITTED)
    public Waitlist joinWaitlist(Long userId, Long roomId, Long seatId, LocalDate date, LocalTime startTime,
                                 LocalTime endTime, boolean preferWindow, boolean preferPower) {
        if (roomId==null || date==null || startTime==null || endTime==null) throw new BusinessException("请选择房间、日期和时段");
        Waitlist w=new Waitlist(); w.setUserId(userId); w.setRoomId(roomId); w.setSeatId(seatId);
        w.setStartTime(startTime); w.setEndTime(endTime); w.setReserveDate(date); w.setStatus("WAITING");
        w.setPreferWindow(preferWindow?1:0); w.setPreferPower(preferPower?1:0);
        List<Seat> targets=seatId==null ? seats.findByRoomId(roomId) : Collections.singletonList(seats.findByIdForUpdate(seatId));
        if (queue.lockUser(userId)==null) throw new BusinessException("当前账号不可预约");
        String reason=problem(w,rooms.findById(roomId),LocalDateTime.now());
        if (reason!=null) throw new BusinessException(reason);
        if (queue.overlapForUser(w)>0) throw new BusinessException("该时段已有候补，请在预约与信用中查看");
        boolean eligible=false;
        for (Seat s:targets) {
            if (!matches(w,s)) continue;
            eligible=true;
            if (free(w,s)) throw new BusinessException("已有符合条件的空座，请刷新后直接预约");
        }
        if (!eligible) throw new BusinessException("当前没有符合条件的开放座位");
        queue.insert(w);
        return queue.findById(w.getId());
    }
    public List<Waitlist> listMyWaitlist(Long userId) { return queue.findByUserId(userId); }

    @Transactional(rollbackFor=Exception.class,isolation=Isolation.READ_COMMITTED)
    public void cancelWaitlist(Long userId, Long id) {
        Waitlist hint=queue.findById(id);
        if (hint==null || !userId.equals(hint.getUserId())) throw new BusinessException("候补记录不存在");
        Seat released=hint.getOfferedSeatId()==null ? null : seats.findByIdForUpdate(hint.getOfferedSeatId());
        Waitlist w=queue.lockById(id);
        if (w==null || !userId.equals(w.getUserId()) || !Objects.equals(hint.getStatus(),w.getStatus())
                || !("WAITING".equals(w.getStatus()) || "OFFERED".equals(w.getStatus()))) throw new BusinessException("候补状态已变化，请刷新");
        String next=released!=null && w.getOfferDeadline()!=null && !w.getOfferDeadline().isAfter(LocalDateTime.now()) ? "EXPIRED" : "CANCELLED";
        if (queue.change(w,w.getStatus(),next)!=1) throw new BusinessException("候补已处理");
        if (released!=null) tryOfferReleasedSeat(released,w.getReserveDate(),w.getStartTime(),w.getEndTime());
        events.publishAfterCommit("WAITLIST_CHANGED","候补顺位已更新",w.getRoomId(),userId,null);
    }

    @Transactional(rollbackFor=Exception.class)
    public Waitlist tryOfferReleasedSeat(Seat seat, LocalDate date, LocalTime freeStart, LocalTime freeEnd) {
        if (seat==null || date.isBefore(LocalDate.now())) return null;
        Seat locked=seats.findByIdForUpdate(seat.getId());
        if (locked==null || !"AVAILABLE".equals(locked.getStatus())) return null;
        List<Waitlist> pending=queue.findWaitingCandidates(locked.getRoomId(),date);
        if (pending.isEmpty()) return null;
        StudyRoom room=rooms.findById(locked.getRoomId());
        Waitlist first=null;
        for (Waitlist w:pending) {
            if (!matches(w,locked) || !w.getStartTime().isBefore(freeEnd) || !w.getEndTime().isAfter(freeStart)) continue;
            LocalDateTime now=LocalDateTime.now();
            if (problem(w,room,now)!=null || !free(w,locked)) continue;
            LocalDateTime until=deadline(w,now,window(),grace());
            if (!until.isAfter(now)) continue;
            w.setOfferedSeatId(locked.getId()); w.setOfferDeadline(until);
            if (queue.change(w,"WAITING","OFFERED")!=1) continue;
            w.setStatus("OFFERED");
            messages.send(w.getUserId(),"WAITLIST","候补有空位 · "+room.getRoomCode()+" 室 "+locked.getSeatNo(),
                    date+" "+CLOCK.format(w.getStartTime())+"–"+CLOCK.format(w.getEndTime())+" 已为你保留，请在 "+DEADLINE.format(until)+" 前确认。超时将自动顺延。",
                    "WAITLIST",String.valueOf(w.getId()));
            events.publishAfterCommit("WAITLIST_OFFERED","候补座位已进入限时确认",locked.getRoomId(),w.getUserId(),null);
            if (first==null) first=w;
        }
        return first;
    }

    @Transactional(rollbackFor=Exception.class)
    public int expireOffersAndCascade() {
        LocalDateTime now=LocalDateTime.now();
        int count=queue.expireWaiting(now,grace());
        for (Waitlist w:queue.findExpiredOffers(now)) {
            Seat seat=w.getOfferedSeatId()==null?null:seats.findByIdForUpdate(w.getOfferedSeatId());
            if (queue.change(w,"OFFERED","EXPIRED")!=1) continue;
            count++;
            tryOfferReleasedSeat(seat,w.getReserveDate(),w.getStartTime(),w.getEndTime());
            events.publishAfterCommit("WAITLIST_EXPIRED","候补确认时间已结束",w.getRoomId(),w.getUserId(),null);
        }
        return count;
    }
}
