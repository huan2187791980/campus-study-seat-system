package com.campus.seat.controller;

import com.campus.seat.common.BusinessException;
import com.campus.seat.common.RequireRole;
import com.campus.seat.common.Result;
import com.campus.seat.common.UserContext;
import com.campus.seat.entity.SeatIncident;
import com.campus.seat.service.SeatIncidentService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/incidents")
public class SeatIncidentController {
    private final SeatIncidentService incidentService;

    public SeatIncidentController(SeatIncidentService incidentService) {
        this.incidentService = incidentService;
    }

    @RequireRole
    @PostMapping("/report")
    public Result<Map<String, Object>> report(@RequestBody Map<String, Object> body) {
        if (body.get("seatId") == null) {
            throw new BusinessException("请指定涉事座位");
        }
        Long seatId = ((Number) body.get("seatId")).longValue();
        Long resId = body.get("reservationId") instanceof Number ? ((Number) body.get("reservationId")).longValue() : null;
        String type = body.get("incidentType") != null ? String.valueOf(body.get("incidentType")) : "BELONGINGS_LEFT";
        String desc = body.get("description") != null ? String.valueOf(body.get("description")) : "";
        boolean reassign = Boolean.TRUE.equals(body.get("requestReassign"));
        UserContext.CurrentUser u = UserContext.require();
        Map<String, Object> data = incidentService.reportIncident(u.getId(), u.getRealName(), seatId, resId, type, desc, reassign);
        boolean moved = Boolean.TRUE.equals(data.get("reassigned"));
        String msg = moved
                ? "已上报馆员清台，并为您自动改派至同室邻近空座 " + data.get("reassignedSeatNo")
                : "占座与遗留物工单已派发楼层馆员现场清台";
        return Result.ok(msg, data);
    }

    @RequireRole
    @GetMapping("/my")
    public Result<List<SeatIncident>> myIncidents() {
        return Result.ok(incidentService.listMine(UserContext.require().getId()));
    }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @GetMapping
    public Result<List<SeatIncident>> listAll(@RequestParam(required = false) String status) {
        return Result.ok(incidentService.listAll(status));
    }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @PostMapping("/{id}/resolve")
    public Result<SeatIncident> resolve(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        boolean confirm = !Boolean.FALSE.equals(body.get("confirmViolation"));
        boolean deduct = Boolean.TRUE.equals(body.get("deductCredit"));
        Integer customPenalty = body.get("penaltyPoints") instanceof Number ? ((Number) body.get("penaltyPoints")).intValue() : null;
        String note = body.get("handleNote") != null ? String.valueOf(body.get("handleNote")) : "";
        UserContext.CurrentUser op = UserContext.require();
        SeatIncident handled = incidentService.resolveIncident(op.getId(), op.getRealName(), id, confirm, deduct, customPenalty, note);
        return Result.ok(confirm ? "清台处理已完成" : "工单已核销归档", handled);
    }
}
