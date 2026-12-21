package com.campus.seat.controller;

import com.campus.seat.common.RequireRole;
import com.campus.seat.common.Result;
import com.campus.seat.service.HallHistoryService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/stream")
public class HallHistoryController {
    private final HallHistoryService historyService;

    public HallHistoryController(HallHistoryService historyService) { this.historyService = historyService; }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @GetMapping("/hall-history")
    public Result<Map<String, Object>> history(
            @RequestParam(value = "date", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Result.ok(historyService.history(date));
    }
}
