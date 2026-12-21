package com.campus.seat.controller;

import com.campus.seat.common.RequireRole;
import com.campus.seat.common.Result;
import com.campus.seat.common.UserContext;
import com.campus.seat.entity.Seat;
import com.campus.seat.entity.StudyRoom;
import com.campus.seat.service.RoomSeatService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/rooms")
public class RoomSeatController {
    private final RoomSeatService roomSeatService;

    public RoomSeatController(RoomSeatService roomSeatService) {
        this.roomSeatService = roomSeatService;
    }

    @GetMapping
    public Result<List<Map<String, Object>>> listRooms(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(pattern = "HH:mm") LocalTime startTime,
            @RequestParam(required = false) @DateTimeFormat(pattern = "HH:mm") LocalTime endTime,
            @RequestParam(required = false, defaultValue = "false") boolean includeClosed) {
        return Result.ok(roomSeatService.listRoomsWithRealtime(date, startTime, endTime, includeClosed));
    }

    @GetMapping("/{roomId}/seats")
    public Result<Map<String, Object>> getSeatMap(
            @PathVariable Long roomId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(pattern = "HH:mm") LocalTime startTime,
            @RequestParam(required = false) @DateTimeFormat(pattern = "HH:mm") LocalTime endTime) {
        UserContext.CurrentUser current = UserContext.get();
        Long uid = current != null ? current.getId() : null;
        return Result.ok(roomSeatService.getRoomSeatMap(roomId, date, startTime, endTime, uid));
    }

    @GetMapping("/seats/{seatId}")
    public Result<Map<String, Object>> getSeatDetail(
            @PathVariable Long seatId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Result.ok(roomSeatService.getSeatDetail(seatId, date));
    }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @PostMapping
    public Result<StudyRoom> saveRoom(@RequestBody StudyRoom room) {
        return Result.ok("自习室信息已保存", roomSeatService.saveOrUpdateRoom(room));
    }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @PutMapping("/seats/{seatId}/status")
    public Result<Seat> updateSeatStatus(@PathVariable Long seatId, @RequestBody Map<String, String> body) {
        return Result.ok("座位状态已更新", roomSeatService.updateSeatStatus(seatId, body.get("status")));
    }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @PutMapping("/seats/{seatId}/facilities")
    public Result<Seat> updateSeatFacilities(@PathVariable Long seatId, @RequestBody Map<String, Object> body) {
        Boolean hasWindow = body.get("hasWindow") instanceof Boolean ? (Boolean) body.get("hasWindow") : null;
        Boolean hasPower = body.get("hasPower") instanceof Boolean ? (Boolean) body.get("hasPower") : null;
        Boolean hasLamp = body.get("hasLamp") instanceof Boolean ? (Boolean) body.get("hasLamp") : null;
        String zoneLabel = body.get("zoneLabel") != null ? String.valueOf(body.get("zoneLabel")) : null;
        return Result.ok("座位设施已更新", roomSeatService.updateSeatFacilities(seatId, hasWindow, hasPower, hasLamp, zoneLabel));
    }
}
