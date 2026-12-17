package com.campus.seat.service;

import com.campus.seat.common.BusinessException;
import com.campus.seat.entity.Seat;
import com.campus.seat.entity.StudyRoom;
import com.campus.seat.entity.Waitlist;
import com.campus.seat.mapper.ReservationMapper;
import com.campus.seat.mapper.SeatMapper;
import com.campus.seat.mapper.StudyRoomMapper;
import com.campus.seat.mapper.WaitlistMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

@Service
public class WaitlistService {
    private final WaitlistMapper waitlistMapper;
    private final StudyRoomMapper studyRoomMapper;
    private final SeatMapper seatMapper;
    private final ReservationMapper reservationMapper;
    private final AuthService authService;

    public WaitlistService(WaitlistMapper waitlistMapper,
                           StudyRoomMapper studyRoomMapper,
                           SeatMapper seatMapper,
                           ReservationMapper reservationMapper,
                           AuthService authService) {
        this.waitlistMapper = waitlistMapper;
        this.studyRoomMapper = studyRoomMapper;
        this.seatMapper = seatMapper;
        this.reservationMapper = reservationMapper;
        this.authService = authService;
    }

    @Transactional(rollbackFor = Exception.class)
    public Waitlist joinWaitlist(Long userId, Long roomId, Long seatId, LocalDate date,
                                 LocalTime startTime, LocalTime endTime, boolean preferWindow, boolean preferPower) {
        StudyRoom room = studyRoomMapper.findById(roomId);
        if (room == null || room.getStatus() == 0) {
            throw new BusinessException("目标自习室未开放");
        }
        if (!startTime.isBefore(endTime)) {
            throw new BusinessException("结束时间必须晚于开始时间");
        }
        Waitlist w = new Waitlist();
        w.setUserId(userId);
        w.setRoomId(roomId);
        w.setSeatId(seatId);
        w.setReserveDate(date);
        w.setStartTime(startTime);
        w.setEndTime(endTime);
        w.setPreferWindow(preferWindow ? 1 : 0);
        w.setPreferPower(preferPower ? 1 : 0);
        w.setStatus("WAITING");
        waitlistMapper.insert(w);
        return waitlistMapper.findById(w.getId());
    }

    public List<Waitlist> listMyWaitlist(Long userId) {
        return waitlistMapper.findByUserId(userId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void cancelWaitlist(Long userId, Long waitlistId) {
        Waitlist w = waitlistMapper.findById(waitlistId);
        if (w == null || !w.getUserId().equals(userId)) {
            throw new BusinessException("候补记录不存在");
        }
        if (!"WAITING".equals(w.getStatus()) && !"OFFERED".equals(w.getStatus())) {
            throw new BusinessException("当前候补状态不可取消");
        }
        w.setStatus("CANCELLED");
        waitlistMapper.updateStatus(w);
    }

    /**
     * 座位释放时自动按先来先得顺序匹配候补者并下发限时确认 Offer
     */
    @Transactional(rollbackFor = Exception.class)
    public Waitlist tryOfferReleasedSeat(Seat seat, LocalDate date, LocalTime freeStart, LocalTime freeEnd) {
        if (seat == null || !"AVAILABLE".equals(seat.getStatus())) {
            return null;
        }
        List<Waitlist> candidates = waitlistMapper.findWaitingCandidates(seat.getRoomId(), date);
        int confirmMinutes = authService.getRuleInt("waitlist_confirm_minutes", 15);

        for (Waitlist w : candidates) {
            if (w.getSeatId() != null && !w.getSeatId().equals(seat.getId())) {
                continue;
            }
            if (w.getPreferWindow() == 1 && seat.getHasWindow() != 1) {
                continue;
            }
            if (w.getPreferPower() == 1 && seat.getHasPower() != 1) {
                continue;
            }
            // 检查该释放的座位在候补者完整时段内是否已无重叠预约
            int seatOverlap = reservationMapper.countSeatOverlap(seat.getId(), date, w.getStartTime(), w.getEndTime(), null);
            int userOverlap = reservationMapper.countUserOverlap(w.getUserId(), date, w.getStartTime(), w.getEndTime(), null);
            if (seatOverlap == 0 && userOverlap == 0) {
                w.setStatus("OFFERED");
                w.setOfferedSeatId(seat.getId());
                w.setOfferDeadline(LocalDateTime.now().plusMinutes(confirmMinutes));
                waitlistMapper.updateStatus(w);
                return w;
            }
        }
        return null;
    }

    @Transactional(rollbackFor = Exception.class)
    public int expireOffersAndCascade() {
        List<Waitlist> expired = waitlistMapper.findExpiredOffers(LocalDateTime.now());
        int count = 0;
        for (Waitlist w : expired) {
            w.setStatus("EXPIRED");
            waitlistMapper.updateStatus(w);
            count++;
            if (w.getOfferedSeatId() != null) {
                Seat seat = seatMapper.findById(w.getOfferedSeatId());
                tryOfferReleasedSeat(seat, w.getReserveDate(), w.getStartTime(), w.getEndTime());
            }
        }
        return count;
    }
}
