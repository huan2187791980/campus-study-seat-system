package com.campus.seat.controller;

import com.campus.seat.common.RequireRole;
import com.campus.seat.common.Result;
import com.campus.seat.common.UserContext;
import com.campus.seat.entity.Reservation;
import com.campus.seat.entity.Waitlist;
import com.campus.seat.service.ReservationService;
import com.campus.seat.service.WaitlistService;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/waitlist")
public class WaitlistController {
    private final WaitlistService waitlistService;
    private final ReservationService reservationService;

    public WaitlistController(WaitlistService waitlistService, ReservationService reservationService) {
        this.waitlistService = waitlistService;
        this.reservationService = reservationService;
    }

    @RequireRole
    @GetMapping("/my")
    public Result<List<Waitlist>> myWaitlist() {
        return Result.ok(waitlistService.listMyWaitlist(UserContext.require().getId()));
    }

    @RequireRole
    @PostMapping
    public Result<Waitlist> join(@RequestBody Map<String, Object> body) {
        Long roomId = ((Number) body.get("roomId")).longValue();
        Long seatId = body.get("seatId") instanceof Number ? ((Number) body.get("seatId")).longValue() : null;
        LocalDate date = LocalDate.parse(String.valueOf(body.get("reserveDate")));
        String st = String.valueOf(body.get("startTime"));
        String et = String.valueOf(body.get("endTime"));
        LocalTime start = LocalTime.parse(st.length() == 5 ? st + ":00" : st);
        LocalTime end = LocalTime.parse(et.length() == 5 ? et + ":00" : et);
        boolean pw = Boolean.TRUE.equals(body.get("preferWindow"));
        boolean pp = Boolean.TRUE.equals(body.get("preferPower"));
        return Result.ok("已加入候补队列，座位释放后将优先通知您",
                waitlistService.joinWaitlist(UserContext.require().getId(), roomId, seatId, date, start, end, pw, pp));
    }

    @RequireRole
    @PostMapping("/{id}/confirm")
    public Result<Reservation> confirmOffer(@PathVariable Long id) {
        return Result.ok("候补转正成功，已生成正式预约",
                reservationService.confirmWaitlistOffer(UserContext.require().getId(), id));
    }

    @RequireRole
    @DeleteMapping("/{id}")
    public Result<Void> cancel(@PathVariable Long id) {
        waitlistService.cancelWaitlist(UserContext.require().getId(), id);
        return Result.ok("已退出候补队列", null);
    }
}
