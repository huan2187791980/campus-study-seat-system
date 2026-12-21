package com.campus.seat.controller;

import com.campus.seat.common.BusinessException;
import com.campus.seat.common.RequireRole;
import com.campus.seat.common.Result;
import com.campus.seat.common.UserContext;
import com.campus.seat.entity.Notice;
import com.campus.seat.entity.OperationLog;
import com.campus.seat.entity.Reservation;
import com.campus.seat.entity.RuleConfig;
import com.campus.seat.entity.User;
import com.campus.seat.mapper.NoticeMapper;
import com.campus.seat.mapper.OperationLogMapper;
import com.campus.seat.mapper.ReservationMapper;
import com.campus.seat.mapper.RuleConfigMapper;
import com.campus.seat.mapper.SeatIncidentMapper;
import com.campus.seat.mapper.UserMapper;
import com.campus.seat.mapper.ViolationAppealMapper;
import com.campus.seat.service.AuthService;
import com.campus.seat.service.CreditService;
import com.campus.seat.service.ReservationService;
import org.springframework.web.bind.annotation.*;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@RestController
@RequestMapping("/api")
public class AdminController {
    private final NoticeMapper noticeMapper;
    private final RuleConfigMapper ruleConfigMapper;
    private final UserMapper userMapper;
    private final OperationLogMapper operationLogMapper;
    private final ReservationMapper reservationMapper;
    private final SeatIncidentMapper seatIncidentMapper;
    private final ViolationAppealMapper appealMapper;
    private final AuthService authService;
    private final CreditService creditService;
    private final ReservationService reservationService;

    public AdminController(NoticeMapper noticeMapper,
                           RuleConfigMapper ruleConfigMapper,
                           UserMapper userMapper,
                           OperationLogMapper operationLogMapper,
                           ReservationMapper reservationMapper,
                           SeatIncidentMapper seatIncidentMapper,
                           ViolationAppealMapper appealMapper,
                           AuthService authService,
                           CreditService creditService,
                           ReservationService reservationService) {
        this.noticeMapper = noticeMapper;
        this.ruleConfigMapper = ruleConfigMapper;
        this.userMapper = userMapper;
        this.operationLogMapper = operationLogMapper;
        this.reservationMapper = reservationMapper;
        this.seatIncidentMapper = seatIncidentMapper;
        this.appealMapper = appealMapper;
        this.authService = authService;
        this.creditService = creditService;
        this.reservationService = reservationService;
    }

    /**
     * 实时服务端与数据库心跳脉冲（供前端实时同步时钟、实时状态统计与真机局域网扫码地址）
     */
    @GetMapping("/system/pulse")
    public Result<Map<String, Object>> systemPulse() {
        Map<String, Object> dbPulse = reservationMapper.countTodayPulse(LocalDate.now());
        int pendingIncidents = seatIncidentMapper.countPending();
        int pendingAppeals = appealMapper.findAll("PENDING").size();

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("dbConnected", true);
        out.put("serverTime", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        out.put("serverClock", LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")));
        out.put("lanIp", detectLanIpv4());
        out.put("checkinAdvanceMinutes", authService.getRuleInt("checkin_advance_minutes", 10));
        out.put("checkinTimeoutMinutes", authService.getRuleInt("checkin_timeout_minutes", 10));
        out.put("inUseCount", numVal(dbPulse, "inUseCount"));
        out.put("tempLeaveCount", numVal(dbPulse, "tempLeaveCount"));
        out.put("pendingCheckinCount", numVal(dbPulse, "pendingCheckinCount"));
        out.put("futureScheduledCount", numVal(dbPulse, "futureScheduledCount"));
        out.put("completedTodayCount", numVal(dbPulse, "completedTodayCount"));
        out.put("violationTodayCount", numVal(dbPulse, "violationTodayCount"));
        out.put("pendingIncidentsCount", pendingIncidents);
        out.put("pendingAppealsCount", pendingAppeals);
        out.put("lastMutationAt", dbPulse != null && dbPulse.get("lastMutationAt") != null
                ? String.valueOf(dbPulse.get("lastMutationAt")) : "");
        return Result.ok(out);
    }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @GetMapping("/admin/live-reservations")
    public Result<List<Reservation>> liveReservations(
            @RequestParam(required = false) Long roomId,
            @RequestParam(required = false) String status) {
        return Result.ok(reservationService.listLiveReservations(roomId, status));
    }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @PostMapping("/admin/live-reservations/{id}/force-release")
    public Result<Reservation> forceRelease(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        String reason = body != null && body.get("reason") != null ? String.valueOf(body.get("reason")) : "馆员现场巡检强制清台释放";
        boolean deduct = body != null && Boolean.TRUE.equals(body.get("deductPenalty"));
        UserContext.CurrentUser op = UserContext.require();
        Reservation r = reservationService.adminForceRelease(op.getId(), op.getRealName(), id, reason, deduct);
        return Result.ok(deduct ? "已强制释放座位并追扣违约信用分" : "已强制释放座位", r);
    }

    private int numVal(Map<String, Object> m, String k) {
        if (m == null || m.get(k) == null) return 0;
        return ((Number) m.get(k)).intValue();
    }

    private String detectLanIpv4() {
        try {
            Enumeration<NetworkInterface> nics = NetworkInterface.getNetworkInterfaces();
            while (nics.hasMoreElements()) {
                NetworkInterface nic = nics.nextElement();
                if (!nic.isUp() || nic.isLoopback() || nic.isVirtual()) continue;
                String name = nic.getDisplayName().toLowerCase();
                if (name.contains("vmware") || name.contains("virtualbox") || name.contains("hyper-v") || name.contains("wsl")) continue;
                Enumeration<InetAddress> addrs = nic.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress() && addr.isSiteLocalAddress()) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return "127.0.0.1";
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
