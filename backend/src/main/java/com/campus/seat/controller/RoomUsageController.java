package com.campus.seat.controller;

import com.campus.seat.common.RequireRole;
import com.campus.seat.common.Result;
import com.campus.seat.service.RoomUsageService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
public class RoomUsageController {
    private final RoomUsageService service;
    public RoomUsageController(RoomUsageService service) { this.service = service; }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @GetMapping("/room-usage")
    public Result<RoomUsageService.Report> usage(@RequestParam(defaultValue="7") int days) {
        return Result.ok(service.usage(days));
    }
}
