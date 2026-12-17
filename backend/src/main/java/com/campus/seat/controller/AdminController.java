package com.campus.seat.controller;

import com.campus.seat.common.BusinessException;
import com.campus.seat.common.RequireRole;
import com.campus.seat.common.Result;
import com.campus.seat.common.UserContext;
import com.campus.seat.entity.Notice;
import com.campus.seat.entity.OperationLog;
import com.campus.seat.entity.RuleConfig;
import com.campus.seat.entity.User;
import com.campus.seat.mapper.NoticeMapper;
import com.campus.seat.mapper.OperationLogMapper;
import com.campus.seat.mapper.RuleConfigMapper;
import com.campus.seat.mapper.UserMapper;
import com.campus.seat.service.AuthService;
import com.campus.seat.service.CreditService;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class AdminController {
    private final NoticeMapper noticeMapper;
    private final RuleConfigMapper ruleConfigMapper;
    private final UserMapper userMapper;
    private final OperationLogMapper operationLogMapper;
    private final AuthService authService;
    private final CreditService creditService;

    public AdminController(NoticeMapper noticeMapper,
                           RuleConfigMapper ruleConfigMapper,
                           UserMapper userMapper,
                           OperationLogMapper operationLogMapper,
                           AuthService authService,
                           CreditService creditService) {
        this.noticeMapper = noticeMapper;
        this.ruleConfigMapper = ruleConfigMapper;
        this.userMapper = userMapper;
        this.operationLogMapper = operationLogMapper;
        this.authService = authService;
        this.creditService = creditService;
    }

    @GetMapping("/notices")
    public Result<List<Notice>> listNotices(@RequestParam(required = false, defaultValue = "10") Integer limit) {
        return Result.ok(noticeMapper.findAll(limit));
    }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @PostMapping("/notices")
    public Result<Notice> publishNotice(@RequestBody Notice notice) {
        if (notice.getTitle() == null || notice.getTitle().trim().isEmpty()
                || notice.getContent() == null || notice.getContent().trim().isEmpty()) {
            throw new BusinessException("公告标题与内容不能为空");
        }
        UserContext.CurrentUser op = UserContext.require();
        notice.setPublisherId(op.getId());
        if (notice.getNoticeType() == null || notice.getNoticeType().isEmpty()) {
            notice.setNoticeType("GENERAL");
        }
        if (notice.getPinned() == null) {
            notice.setPinned(0);
        }
        noticeMapper.insert(notice);
        authService.recordLog(op.getId(), op.getRealName(), "PUBLISH_NOTICE", "NOTICE", String.valueOf(notice.getId()), notice.getTitle());
        return Result.ok("公告已发布", notice);
    }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @DeleteMapping("/notices/{id}")
    public Result<Void> deleteNotice(@PathVariable Long id) {
        noticeMapper.deleteById(id);
        return Result.ok("公告已删除", null);
    }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @GetMapping("/admin/rules")
    public Result<List<RuleConfig>> listRules() {
        return Result.ok(ruleConfigMapper.findAll());
    }

    @RequireRole({"SUPER_ADMIN"})
    @PutMapping("/admin/rules/{key}")
    public Result<Void> updateRule(@PathVariable String key, @RequestBody Map<String, String> body) {
        String val = body.get("configValue");
        if (val == null || val.trim().isEmpty()) {
            throw new BusinessException("配置值不能为空");
        }
        ruleConfigMapper.updateValue(key, val.trim());
        UserContext.CurrentUser op = UserContext.require();
        authService.recordLog(op.getId(), op.getRealName(), "UPDATE_RULE", "RULE_CONFIG", key, "调整规则参数为 " + val.trim());
        return Result.ok("规则已生效", null);
    }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @GetMapping("/admin/users")
    public Result<List<Map<String, Object>>> listUsers(@RequestParam(required = false) String role,
                                                       @RequestParam(required = false) String keyword) {
        List<User> list = userMapper.findAll(role, keyword);
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (User u : list) {
            out.add(authService.sanitizeUser(u));
        }
        return Result.ok(out);
    }

    @RequireRole({"SUPER_ADMIN"})
    @PutMapping("/admin/users/{id}/status")
    public Result<Void> toggleUserStatus(@PathVariable Long id, @RequestBody Map<String, Integer> body) {
        Integer st = body.get("status");
        if (st == null || (st != 0 && st != 1)) {
            throw new BusinessException("状态值须为 0 或 1");
        }
        userMapper.updateStatus(id, st);
        UserContext.CurrentUser op = UserContext.require();
        authService.recordLog(op.getId(), op.getRealName(), "UPDATE_USER_STATUS", "USER", String.valueOf(id), "设置账号状态=" + st);
        return Result.ok("账号状态已更新", null);
    }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @PostMapping("/admin/users/{id}/credit")
    public Result<Integer> adjustUserCredit(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        int delta = ((Number) body.get("delta")).intValue();
        String desc = String.valueOf(body.getOrDefault("description", "管理员手动调整信用分"));
        int after = creditService.adjustCredit(id, null, delta, "MANUAL_ADJUST", desc);
        UserContext.CurrentUser op = UserContext.require();
        authService.recordLog(op.getId(), op.getRealName(), "ADJUST_CREDIT", "USER", String.valueOf(id), desc + " (" + delta + ")");
        return Result.ok("信用分已调整", after);
    }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @GetMapping("/admin/logs")
    public Result<List<OperationLog>> listLogs(@RequestParam(required = false, defaultValue = "40") Integer limit) {
        return Result.ok(operationLogMapper.findRecent(limit));
    }
}
