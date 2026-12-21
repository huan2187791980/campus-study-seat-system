package com.campus.seat.controller;

import com.campus.seat.common.Result;
import com.campus.seat.common.UserContext;
import com.campus.seat.service.RealtimeEventService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import javax.servlet.http.HttpServletResponse;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/stream")
public class StreamController {
    private final RealtimeEventService realtimeEventService;

    public StreamController(RealtimeEventService realtimeEventService) {
        this.realtimeEventService = realtimeEventService;
    }

    @GetMapping(value = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamEvents(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-cache, no-transform");
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("Connection", "keep-alive");
        UserContext.CurrentUser u = UserContext.get();
        Long uid = u != null ? u.getId() : null;
        String role = u != null ? u.getRole() : "GUEST";
        return realtimeEventService.subscribe(uid, role);
    }

    @GetMapping("/snapshot")
    public Result<Map<String, Object>> snapshot(@RequestParam(required = false) Long roomId) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("snapshot", realtimeEventService.buildRealtimeSnapshot(roomId));
        out.put("recentFeed", realtimeEventService.getRecentFeed(30));
        return Result.ok(out);
    }
}
