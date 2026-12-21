package com.campus.seat.controller;

import com.campus.seat.common.RequireRole;
import com.campus.seat.common.Result;
import com.campus.seat.common.UserContext;
import com.campus.seat.service.NotificationService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @RequireRole
    @GetMapping("/my")
    public Result<Map<String, Object>> myNotifications(@RequestParam(required = false, defaultValue = "30") int limit) {
        return Result.ok(notificationService.listMine(UserContext.require().getId(), Math.min(80, Math.max(5, limit))));
    }

    @RequireRole
    @PutMapping("/{id}/read")
    public Result<Integer> markRead(@PathVariable Long id) {
        int unread = notificationService.markRead(UserContext.require().getId(), id);
        return Result.ok("已标记为已读", unread);
    }

    @RequireRole
    @PutMapping("/read-all")
    public Result<Integer> markAllRead() {
        return Result.ok("全部消息已标记已读", notificationService.markAllRead(UserContext.require().getId()));
    }
}
