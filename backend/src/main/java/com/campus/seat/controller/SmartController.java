package com.campus.seat.controller;

import com.campus.seat.common.BusinessException;
import com.campus.seat.common.RequireRole;
import com.campus.seat.common.Result;
import com.campus.seat.common.UserContext;
import com.campus.seat.entity.Reservation;
import com.campus.seat.service.LlmClientService;
import com.campus.seat.service.ReservationService;
import com.campus.seat.service.SmartIntelligenceService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/smart")
public class SmartController {
    private final SmartIntelligenceService smartService;
    private final ReservationService reservationService;
    private final LlmClientService llmClientService;

    public SmartController(SmartIntelligenceService smartService,
                           ReservationService reservationService,
                           LlmClientService llmClientService) {
        this.smartService = smartService;
        this.reservationService = reservationService;
        this.llmClientService = llmClientService;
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
            @RequestParam(required = false, defaultValue = "3") int limit) {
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

    @GetMapping("/peak-shift")
    public Result<Map<String, Object>> peakShift(
            @RequestParam(required = false) Long roomId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(pattern = "HH:mm") LocalTime startTime,
            @RequestParam(required = false) @DateTimeFormat(pattern = "HH:mm") LocalTime endTime) {
        UserContext.CurrentUser u = UserContext.get();
        Long uid = u != null ? u.getId() : null;
        return Result.ok(smartService.getPeakShiftAdvice(uid, roomId, date, startTime, endTime));
    }

    @RequireRole
    @PostMapping("/nlp-book")
    public Result<Map<String, Object>> nlpFindSeat(@RequestBody Map<String, String> body) {
        String query = body.get("query");
        if (query == null || query.trim().length() < 2) {
            throw new BusinessException("请输入选座或学习计划描述，例如“明天下午2点到6点三楼靠窗带插座”");
        }
        return Result.ok(smartService.naturalLanguageFindSeat(UserContext.require().getId(), query.trim()));
    }

    @RequireRole
    @PostMapping("/study-plan")
    public Result<List<Map<String, Object>>> generateStudyPlan(@RequestBody Map<String, Object> body) {
        LocalDate startDate = body.get("startDate") != null ? LocalDate.parse(String.valueOf(body.get("startDate"))) : LocalDate.now().plusDays(1);
        int days = body.get("days") instanceof Number ? ((Number) body.get("days")).intValue() : 3;
        String stStr = String.valueOf(body.getOrDefault("startTime", "14:00"));
        String etStr = String.valueOf(body.getOrDefault("endTime", "17:30"));
        LocalTime st = LocalTime.parse(stStr.length() == 5 ? stStr + ":00" : stStr);
        LocalTime et = LocalTime.parse(etStr.length() == 5 ? etStr + ":00" : etStr);
        String roomType = body.get("roomType") != null ? String.valueOf(body.get("roomType")) : null;
        Boolean pw = Boolean.TRUE.equals(body.get("preferWindow"));
        Boolean pp = Boolean.TRUE.equals(body.get("preferPower"));
        Long roomId = body.get("roomId") == null ? null : Long.valueOf(String.valueOf(body.get("roomId")));
        Boolean lamp = Boolean.TRUE.equals(body.get("preferLamp"));
        return Result.ok(smartService.buildMultiDayStudyPlan(
                UserContext.require().getId(), startDate, days, st, et, roomType, pw, pp, roomId, null, lamp));
    }

    @RequireRole
    @PostMapping("/study-plan/apply")
    public Result<Map<String, Object>> applyStudyPlan(@RequestBody Map<String, List<Map<String, Object>>> body) {
        List<Map<String, Object>> items = body.get("items");
        if (items == null || items.isEmpty()) {
            throw new BusinessException("排程列表为空");
        }
        Long uid = UserContext.require().getId();
        List<Reservation> created = new ArrayList<Reservation>();
        List<String> skipped = new ArrayList<String>();
        for (Map<String, Object> it : items) {
            try {
                Long seatId = ((Number) it.get("seatId")).longValue();
                LocalDate date = LocalDate.parse(String.valueOf(it.get("reserveDate")));
                String st = String.valueOf(it.get("startTime"));
                String et = String.valueOf(it.get("endTime"));
                Reservation r = reservationService.createReservation(
                        uid, seatId, date,
                        LocalTime.parse(st.length() == 5 ? st + ":00" : st),
                        LocalTime.parse(et.length() == 5 ? et + ":00" : et),
                        "NLP", "周期自习错峰排程锁定");
                created.add(r);
            } catch (Exception ex) {
                skipped.add(it.get("reserveDate") + "：" + ex.getMessage());
            }
        }
        Map<String, Object> res = new LinkedHashMap<String, Object>();
        res.put("createdCount", created.size());
        res.put("created", created);
        res.put("skipped", skipped);
        return Result.ok("已锁定 " + created.size() + " 天自习排程", res);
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

    @RequireRole({"SUPER_ADMIN"})
    @GetMapping("/llm-config")
    public Result<Map<String, Object>> getLlmConfig() {
        return Result.ok(llmClientService.getMaskedConfig());
    }

    @RequireRole({"SUPER_ADMIN"})
    @PutMapping("/llm-config")
    public Result<Map<String, Object>> updateLlmConfig(@RequestBody Map<String, Object> body) {
        String baseUrl = body.get("baseUrl") != null ? String.valueOf(body.get("baseUrl")) : null;
        String apiKey = body.get("apiKey") != null ? String.valueOf(body.get("apiKey")) : null;
        String model = body.get("model") != null ? String.valueOf(body.get("model")) : null;
        Boolean enabled = body.get("enabled") instanceof Boolean ? (Boolean) body.get("enabled") : null;
        llmClientService.updateRuntimeConfig(baseUrl, apiKey, model, enabled);
        return Result.ok("大模型接入参数已更新", llmClientService.getMaskedConfig());
    }
}
