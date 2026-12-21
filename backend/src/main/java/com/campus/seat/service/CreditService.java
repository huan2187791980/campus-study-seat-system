package com.campus.seat.service;

import com.campus.seat.common.BusinessException;
import com.campus.seat.common.UserContext;
import com.campus.seat.entity.CreditLog;
import com.campus.seat.entity.Reservation;
import com.campus.seat.entity.User;
import com.campus.seat.entity.ViolationAppeal;
import com.campus.seat.mapper.CreditLogMapper;
import com.campus.seat.mapper.ReservationMapper;
import com.campus.seat.mapper.UserMapper;
import com.campus.seat.mapper.ViolationAppealMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class CreditService {
    private final UserMapper userMapper;
    private final CreditLogMapper creditLogMapper;
    private final ViolationAppealMapper appealMapper;
    private final ReservationMapper reservationMapper;
    private final AuthService authService;
    private final NotificationService notificationService;
    private final RealtimeEventService realtimeEventService;

    public CreditService(UserMapper userMapper,
                         CreditLogMapper creditLogMapper,
                         ViolationAppealMapper appealMapper,
                         ReservationMapper reservationMapper,
                         AuthService authService,
                         NotificationService notificationService,
                         RealtimeEventService realtimeEventService) {
        this.userMapper = userMapper;
        this.creditLogMapper = creditLogMapper;
        this.appealMapper = appealMapper;
        this.reservationMapper = reservationMapper;
        this.authService = authService;
        this.notificationService = notificationService;
        this.realtimeEventService = realtimeEventService;
    }

    @Transactional(rollbackFor = Exception.class)
    public int adjustCredit(Long userId, Long reservationId, int delta, String reasonType, String description) {
        User user = userMapper.findById(userId);
        if (user == null) {
            return 0;
        }
        int current = user.getCreditScore() == null ? 100 : user.getCreditScore();
        int next = Math.max(0, Math.min(100, current + delta));
        if (next == current && delta > 0) {
            return next;
        }
        userMapper.updateCreditScore(userId, next);
        CreditLog log = new CreditLog();
        log.setUserId(userId);
        log.setReservationId(reservationId);
        log.setChangeAmount(next - current);
        log.setBalanceAfter(next);
        log.setReasonType(reasonType);
        log.setDescription(description);
        creditLogMapper.insert(log);
        return next;
    }

    public Map<String, Object> getCreditSummary(Long userId) {
        User user = userMapper.findById(userId);
        if (user == null) {
            throw new BusinessException(404, "用户不存在");
        }
        int threshold = authService.getRuleInt("low_credit_threshold", 75);
        int maxAdvanceDays = authService.getRuleInt("max_advance_days", 3);
        int maxDailyHours = authService.getRuleInt("max_daily_hours", 8);
        int lowMaxHours = authService.getRuleInt("low_credit_max_hours", 2);

        boolean restricted = user.getCreditScore() < threshold;
        List<CreditLog> logs = creditLogMapper.findByUserId(userId, 50);
        List<ViolationAppeal> appeals = appealMapper.findByUserId(userId);

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("creditScore", user.getCreditScore());
        out.put("threshold", threshold);
        out.put("completionReward", authService.getRuleInt("normal_complete_reward", 1));
        out.put("restricted", restricted);
        out.put("levelLabel", restricted ? "信用受限" : (user.getCreditScore() >= 90 ? "信用优秀" : "信用良好"));
        out.put("allowedAdvanceDays", restricted ? 1 : maxAdvanceDays);
        out.put("allowedSingleHours", restricted ? lowMaxHours : maxDailyHours);
        out.put("allowedDailyHours", restricted ? lowMaxHours * 2 : maxDailyHours);
        out.put("logs", logs);
        out.put("appeals", appeals);
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public ViolationAppeal submitAppeal(Long userId, Long reservationId, String reason) {
        Reservation r = reservationMapper.findById(reservationId);
        if (r == null || !r.getUserId().equals(userId)) {
            throw new BusinessException("仅可对本人的违约记录提交申诉");
        }
        if (!"NO_SHOW_VIOLATION".equals(r.getStatus()) && !"LEAVE_TIMEOUT_VIOLATION".equals(r.getStatus())) {
            throw new BusinessException("该预约并非违约状态，无需申诉");
        }
        if (appealMapper.findByReservationId(reservationId) != null) {
            throw new BusinessException("该违约记录已提交过申诉，请勿重复提交");
        }
        ViolationAppeal appeal = new ViolationAppeal();
        appeal.setUserId(userId);
        appeal.setReservationId(reservationId);
        appeal.setReason(reason.trim());
        appeal.setStatus("PENDING");
        appealMapper.insert(appeal);
        return appealMapper.findById(appeal.getId());
    }

    public List<ViolationAppeal> listAllAppeals(String status) {
        return appealMapper.findAll(status);
    }

    @Transactional(rollbackFor = Exception.class)
    public ViolationAppeal reviewAppeal(Long appealId, boolean approve, Integer restorePoints, String comment) {
        ViolationAppeal appeal = appealMapper.findById(appealId);
        if (appeal == null) {
            throw new BusinessException(404, "申诉记录不存在");
        }
        if (!"PENDING".equals(appeal.getStatus())) {
            throw new BusinessException("该申诉已审核完毕，不可重复操作");
        }
        UserContext.CurrentUser reviewer = UserContext.require();
        int points = 0;
        if (approve) {
            if (restorePoints != null && restorePoints > 0) {
                points = Math.min(20, restorePoints);
            } else {
                points = "LEAVE_TIMEOUT_VIOLATION".equals(appeal.getReservationStatus())
                        ? authService.getRuleInt("leave_timeout_penalty", 8)
                        : authService.getRuleInt("no_show_penalty", 10);
            }
            adjustCredit(appeal.getUserId(), appeal.getReservationId(), points, "APPEAL_RESTORE",
                    "违约申诉审核通过，返还信用分 " + points + " 分");
            appeal.setStatus("APPROVED");
        } else {
            appeal.setStatus("REJECTED");
        }
        appeal.setRestorePoints(points);
        appeal.setReviewerId(reviewer.getId());
        appeal.setReviewComment(comment == null ? "" : comment.trim());
        appeal.setReviewedAt(LocalDateTime.now());
        appealMapper.updateReview(appeal);

        authService.recordLog(reviewer.getId(), reviewer.getRealName(),
                approve ? "APPROVE_APPEAL" : "REJECT_APPEAL",
                "APPEAL", String.valueOf(appealId),
                (approve ? "通过申诉并返还" + points + "分：" : "驳回申诉：") + appeal.getReviewComment());
        notificationService.send(appeal.getUserId(), "APPEAL",
                approve ? "违约申诉已通过（返还 +" + points + " 分）" : "违约申诉未通过",
                "管理员审核意见：" + (appeal.getReviewComment().isEmpty() ? (approve ? "情况属实，已返还信用分" : "核查违约属实，维持原判") : appeal.getReviewComment()),
                "APPEAL", String.valueOf(appealId));
        realtimeEventService.publishAfterCommit("APPEAL_REVIEWED",
                reviewer.getRealName() + (approve ? " 通过申诉并返还 " + points + " 分" : " 驳回违约申诉"),
                null, appeal.getUserId(), null);
        return appealMapper.findById(appealId);
    }
}
