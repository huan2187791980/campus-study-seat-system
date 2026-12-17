package com.campus.seat.controller;

import com.campus.seat.common.RequireRole;
import com.campus.seat.common.Result;
import com.campus.seat.common.UserContext;
import com.campus.seat.entity.ViolationAppeal;
import com.campus.seat.service.CreditService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/credit")
public class CreditAppealController {
    private final CreditService creditService;

    public CreditAppealController(CreditService creditService) {
        this.creditService = creditService;
    }

    @RequireRole
    @GetMapping("/summary")
    public Result<Map<String, Object>> summary() {
        return Result.ok(creditService.getCreditSummary(UserContext.require().getId()));
    }

    @RequireRole
    @PostMapping("/appeals")
    public Result<ViolationAppeal> submitAppeal(@RequestBody Map<String, Object> body) {
        Long reservationId = ((Number) body.get("reservationId")).longValue();
        String reason = String.valueOf(body.getOrDefault("reason", ""));
        if (reason.trim().length() < 6) {
            return Result.fail("请填写至少 6 个字的申诉说明");
        }
        return Result.ok("申诉已提交，等待管理员审核",
                creditService.submitAppeal(UserContext.require().getId(), reservationId, reason));
    }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @GetMapping("/appeals")
    public Result<List<ViolationAppeal>> allAppeals(@RequestParam(required = false) String status) {
        return Result.ok(creditService.listAllAppeals(status));
    }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @PostMapping("/appeals/{id}/review")
    public Result<ViolationAppeal> reviewAppeal(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        boolean approve = Boolean.TRUE.equals(body.get("approve"));
        Integer restorePoints = body.get("restorePoints") instanceof Number ? ((Number) body.get("restorePoints")).intValue() : null;
        String comment = body.get("comment") != null ? String.valueOf(body.get("comment")) : "";
        return Result.ok("申诉审核已完成", creditService.reviewAppeal(id, approve, restorePoints, comment));
    }
}
