package com.campus.seat.controller;

import com.campus.seat.common.BusinessException;
import com.campus.seat.common.RequireRole;
import com.campus.seat.common.Result;
import com.campus.seat.common.UserContext;
import com.campus.seat.service.SmartIntelligenceService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/smart")
public class SmartController {
    private final SmartIntelligenceService smartService;

    public SmartController(SmartIntelligenceService smartService) {
        this.smartService = smartService;
    }

    @GetMapping("/recommend")
    public Result<Map<String, Object>> recommend(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(pattern = "HH:mm") LocalTime startTime,
            @RequestParam(required = false) @DateTimeFormat(pattern = "HH:mm") LocalTime endTime,
            @RequestParam(required = false) Long roomId,
            @RequestParam(required = false) Integer floor,
            @RequestParam(required = false) String roomType,
            @RequestParam(required = false) Boolean preferWindow,
            @RequestParam(required = false) Boolean preferPower,
            @RequestParam(required = false) Boolean preferLamp,
            @RequestParam(required = false, defaultValue = "5") int limit) {
        UserContext.CurrentUser u = UserContext.get();
        Long uid = u != null ? u.getId() : null;
        return Result.ok(smartService.recommendSeats(
                uid, date, startTime, endTime, roomId, floor, roomType, preferWindow, preferPower, preferLamp, limit));
    }

    @GetMapping("/forecast")
    public Result<Map<String, Object>> forecast(
            @RequestParam(required = false) Long roomId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Result.ok(smartService.forecastCrowd(roomId, date));
    }

    @RequireRole
    @PostMapping("/nlp-book")
    public Result<Map<String, Object>> nlpFindSeat(@RequestBody Map<String, String> body) {
        String query = body.get("query");
        if (query == null || query.trim().length() < 2) {
            throw new BusinessException("请用自然语言描述您的找座需求，例如“明天下午2点到6点三楼靠窗带插座”");
        }
        return Result.ok(smartService.naturalLanguageFindSeat(UserContext.require().getId(), query.trim()));
    }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @GetMapping("/anomalies")
    public Result<List<Map<String, Object>>> anomalies(@RequestParam(required = false, defaultValue = "30") int days) {
        return Result.ok(smartService.detectAnomalies(days));
    }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @GetMapping("/analytics")
    public Result<Map<String, Object>> analytics(@RequestParam(required = false, defaultValue = "30") int days) {
        return Result.ok(smartService.getAdminAnalytics(days));
    }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @PostMapping("/weekly-report")
    public Result<Map<String, Object>> weeklyReport(@RequestBody(required = false) Map<String, Integer> body) {
        int days = body != null && body.get("days") != null ? body.get("days") : 30;
        return Result.ok(smartService.generateWeeklyReport(days));
    }
}
