package com.campus.seat.controller;

import com.campus.seat.common.RequireRole;
import com.campus.seat.common.Result;
import com.campus.seat.common.UserContext;
import com.campus.seat.entity.Reservation;
import com.campus.seat.service.ReservationService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import javax.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/reservations")
public class ReservationController {
    private final ReservationService reservationService;

    public ReservationController(ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    public static class CreateReservationReq {
        @NotNull(message = "请选择目标座位")
        private Long seatId;
        @NotNull(message = "请选择预约日期")
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        private LocalDate reserveDate;
        @NotNull(message = "请选择开始时间")
        private String startTime;
        @NotNull(message = "请选择结束时间")
        private String endTime;
        private String source;
        private String remark;

        public Long getSeatId() { return seatId; }
        public void setSeatId(Long seatId) { this.seatId = seatId; }
        public LocalDate getReserveDate() { return reserveDate; }
        public void setReserveDate(LocalDate reserveDate) { this.reserveDate = reserveDate; }
        public String getStartTime() { return startTime; }
        public void setStartTime(String startTime) { this.startTime = startTime; }
        public String getEndTime() { return endTime; }
        public void setEndTime(String endTime) { this.endTime = endTime; }
        public String getSource() { return source; }
        public void setSource(String source) { this.source = source; }
        public String getRemark() { return remark; }
        public void setRemark(String remark) { this.remark = remark; }
    }

    @RequireRole
    @PostMapping
    public Result<Reservation> create(@Valid @RequestBody CreateReservationReq req) {
        LocalTime start = LocalTime.parse(req.getStartTime().length() == 5 ? req.getStartTime() + ":00" : req.getStartTime());
        LocalTime end = LocalTime.parse(req.getEndTime().length() == 5 ? req.getEndTime() + ":00" : req.getEndTime());
        Reservation r = reservationService.createReservation(
                UserContext.require().getId(), req.getSeatId(), req.getReserveDate(), start, end, req.getSource(), req.getRemark());
        return Result.ok("预约成功，请在规定时间内完成扫码签到", r);
    }

    @RequireRole
    @GetMapping("/my")
    public Result<List<Reservation>> myList(@RequestParam(required = false) String status) {
        return Result.ok(reservationService.listMyReservations(UserContext.require().getId(), status));
    }

    @RequireRole
    @GetMapping("/my/heatmap")
    public Result<Map<String, Object>> myHeatmap(@RequestParam(required = false, defaultValue = "90") int days) {
        return Result.ok(reservationService.getUserStudyHeatmap(UserContext.require().getId(), days));
    }

    @RequireRole
    @PostMapping("/{id}/checkin")
    public Result<Reservation> checkIn(@PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        String qr = body != null ? body.get("qrToken") : null;
        return Result.ok("签到成功，祝您自习高效", reservationService.checkIn(UserContext.require().getId(), id, qr));
    }

    @RequireRole
    @PostMapping("/checkin-by-qr")
    public Result<Reservation> checkInByQr(@RequestBody Map<String, String> body) {
        String qr = body.get("qrToken");
        return Result.ok("扫码签到/返座成功", reservationService.checkInByQrToken(UserContext.require().getId(), qr));
    }

    @RequireRole
    @PostMapping("/{id}/temp-leave")
    public Result<Reservation> tempLeave(@PathVariable Long id) {
        return Result.ok("已登记暂离，请在时限内返座", reservationService.tempLeave(UserContext.require().getId(), id));
    }

    @RequireRole
    @PostMapping("/{id}/return")
    public Result<Reservation> returnFromLeave(@PathVariable Long id) {
        return Result.ok("已恢复使用中状态", reservationService.returnFromLeave(UserContext.require().getId(), id));
    }

    @RequireRole
    @PostMapping("/{id}/extend")
    public Result<Reservation> extend(@PathVariable Long id, @RequestBody(required = false) Map<String, Integer> body) {
        Integer minutes = body != null ? body.get("minutes") : null;
        return Result.ok("续约成功", reservationService.extendReservation(UserContext.require().getId(), id, minutes));
    }

    @RequireRole
    @PostMapping("/{id}/checkout")
    public Result<Reservation> checkOut(@PathVariable Long id) {
        return Result.ok("已签退释放座位", reservationService.checkOut(UserContext.require().getId(), id));
    }

    @RequireRole
    @PostMapping("/{id}/cancel")
    public Result<Reservation> cancel(@PathVariable Long id) {
        UserContext.CurrentUser u = UserContext.require();
        return Result.ok("预约已取消", reservationService.cancelReservation(u.getId(), id, u.isAdmin()));
    }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @PostMapping("/sweep-now")
    public Result<Integer> manualSweep() {
        int count = reservationService.runLifecycleSweep();
        return Result.ok("定时巡检完成，共处理 " + count + " 条超时记录", count);
    }
}
