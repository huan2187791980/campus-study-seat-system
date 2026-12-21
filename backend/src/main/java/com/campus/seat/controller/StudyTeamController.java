package com.campus.seat.controller;

import com.campus.seat.common.RequireRole;
import com.campus.seat.common.Result;
import com.campus.seat.common.UserContext;
import com.campus.seat.service.StudyTeamService;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/teams")
public class StudyTeamController {
    private final StudyTeamService studyTeamService;

    public StudyTeamController(StudyTeamService studyTeamService) {
        this.studyTeamService = studyTeamService;
    }

    @RequireRole
    @PostMapping
    public Result<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        Long roomId = body.get("roomId") instanceof Number ? ((Number) body.get("roomId")).longValue() : null;
        LocalDate date = LocalDate.parse(String.valueOf(body.get("reserveDate")));
        String stStr = String.valueOf(body.get("startTime"));
        String etStr = String.valueOf(body.get("endTime"));
        LocalTime start = LocalTime.parse(stStr.length() == 5 ? stStr + ":00" : stStr);
        LocalTime end = LocalTime.parse(etStr.length() == 5 ? etStr + ":00" : etStr);
        int limit = body.get("memberLimit") instanceof Number ? ((Number) body.get("memberLimit")).intValue() : 2;
        Map<String, Object> res = studyTeamService.createTeam(UserContext.require().getId(), roomId, date, start, end, limit);
        return Result.ok("小组连座组队创建成功，请分享 6 位组队码给队友", res);
    }

    @RequireRole
    @PostMapping("/join")
    public Result<Map<String, Object>> join(@RequestBody Map<String, String> body) {
        Map<String, Object> res = studyTeamService.joinTeam(UserContext.require().getId(), body.get("teamCode"));
        return Result.ok("已加入小组并认领相邻连座", res);
    }

    @RequireRole
    @GetMapping("/my")
    public Result<List<Map<String, Object>>> myTeams() {
        return Result.ok(studyTeamService.listMyTeams(UserContext.require().getId()));
    }
}
