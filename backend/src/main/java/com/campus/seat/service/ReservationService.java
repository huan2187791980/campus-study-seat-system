package com.campus.seat.service;

import com.campus.seat.common.BusinessException;
import com.campus.seat.entity.Reservation;
import com.campus.seat.entity.Seat;
import com.campus.seat.entity.StudyRoom;
import com.campus.seat.entity.User;
import com.campus.seat.entity.Waitlist;
import com.campus.seat.mapper.ReservationMapper;
import com.campus.seat.mapper.SeatMapper;
import com.campus.seat.mapper.StudyRoomMapper;
import com.campus.seat.mapper.UserMapper;
import com.campus.seat.mapper.WaitlistMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

@Service
public class ReservationService {
    private static final Logger log = LoggerFactory.getLogger(ReservationService.class);
    private static final ConcurrentHashMap<Long, ReentrantLock> SEAT_LOCKS = new ConcurrentHashMap<Long, ReentrantLock>();

    private final ReservationMapper reservationMapper;
    private final SeatMapper seatMapper;
    private final StudyRoomMapper studyRoomMapper;
    private final UserMapper userMapper;
    private final WaitlistMapper waitlistMapper;
    private final AuthService authService;
    private final CreditService creditService;
    private final WaitlistService waitlistService;
    private final TransactionTemplate transactionTemplate;

    public ReservationService(ReservationMapper reservationMapper,
                              SeatMapper seatMapper,
                              StudyRoomMapper studyRoomMapper,
                              UserMapper userMapper,
                              WaitlistMapper waitlistMapper,
                              AuthService authService,
                              CreditService creditService,
                              WaitlistService waitlistService,
                              TransactionTemplate transactionTemplate) {
        this.reservationMapper = reservationMapper;
        this.seatMapper = seatMapper;
        this.studyRoomMapper = studyRoomMapper;
        this.userMapper = userMapper;
        this.waitlistMapper = waitlistMapper;
        this.authService = authService;
        this.creditService = creditService;
        this.waitlistService = waitlistService;
        this.transactionTemplate = transactionTemplate;
    }

    /**
     * 双重并发防超订入口：应用层座位分段互斥锁(锁在事务外层) + TransactionTemplate数据库事务 + 行级锁(FOR UPDATE) + 座位乐观锁版本号
     */
    public Reservation createReservation(Long userId, Long seatId, LocalDate reserveDate,
                                         LocalTime startTime, LocalTime endTime, String source, String remark) {
        ReentrantLock lock = SEAT_LOCKS.computeIfAbsent(seatId, k -> new ReentrantLock(true));
        lock.lock();
        try {
            return transactionTemplate.execute(status ->
                    doCreateReservationTx(userId, seatId, reserveDate, startTime, endTime, source, remark));
        } finally {
            lock.unlock();
        }
    }

    protected Reservation doCreateReservationTx(Long userId, Long seatId, LocalDate reserveDate,
                                                LocalTime startTime, LocalTime endTime, String source, String remark) {
        if (reserveDate == null || startTime == null || endTime == null) {
            throw new BusinessException("请完整填写预约日期与起止时段");
        }
        if (!startTime.isBefore(endTime)) {
            throw new BusinessException("结束时间必须晚于开始时间");
        }
        long durationMinutes = Duration.between(startTime, endTime).toMinutes();
        if (durationMinutes < 30) {
            throw new BusinessException("单次预约时长至少为 30 分钟");
        }

        LocalDate today = LocalDate.now();
        if (reserveDate.isBefore(today)) {
            throw new BusinessException("无法预约历史日期");
        }
        if (reserveDate.equals(today) && endTime.isBefore(LocalTime.now().plusMinutes(10))) {
            throw new BusinessException("所选时段已过期，请选择稍后的时段");
        }

        User user = userMapper.findById(userId);
        if (user == null || (user.getStatus() != null && user.getStatus() == 0)) {
            throw new BusinessException(403, "当前账号不可预约");
        }

        // 1. 信用分与预约规则校验
        int threshold = authService.getRuleInt("low_credit_threshold", 75);
        int maxAdvanceDays = authService.getRuleInt("max_advance_days", 3);
        int maxDailyHours = authService.getRuleInt("max_daily_hours", 8);
        int lowMaxHours = authService.getRuleInt("low_credit_max_hours", 2);

        boolean lowCredit = user.getCreditScore() < threshold;
        int allowedAdvance = lowCredit ? 1 : maxAdvanceDays;
        if (reserveDate.isAfter(today.plusDays(allowedAdvance))) {
            throw new BusinessException(lowCredit
                    ? "当前信用分低于 " + threshold + " 分，仅允许提前 1 天预约"
                    : "最多支持提前 " + maxAdvanceDays + " 天预约");
        }
        if (lowCredit && durationMinutes > lowMaxHours * 60L) {
            throw new BusinessException("当前信用分低于 " + threshold + " 分，单次预约最长为 " + lowMaxHours + " 小时");
        }

        Integer usedMinutesToday = reservationMapper.sumUserReservedMinutesOnDate(userId, reserveDate);
        int maxDailyMinutes = (lowCredit ? lowMaxHours * 2 : maxDailyHours) * 60;
        if ((usedMinutesToday == null ? 0 : usedMinutesToday) + durationMinutes > maxDailyMinutes) {
            throw new BusinessException("超出当日最长累计预约时长限制（" + (maxDailyMinutes / 60) + " 小时）");
        }

        // 2. 数据库行级锁锁定目标座位，防止并发同时通过校验造成超订
        Seat seat = seatMapper.findByIdForUpdate(seatId);
        if (seat == null) {
            throw new BusinessException(404, "目标座位不存在");
        }
        if (!"AVAILABLE".equals(seat.getStatus())) {
            throw new BusinessException("该座位当前处于维护封座状态，请选择其他座位");
        }

        StudyRoom room = studyRoomMapper.findById(seat.getRoomId());
        if (room == null || room.getStatus() == 0) {
            throw new BusinessException("所属自习室当前闭馆维护中");
        }
        if (startTime.isBefore(room.getOpenTime()) || endTime.isAfter(room.getCloseTime())) {
            throw new BusinessException("预约时段超出自习室开放时间（"
                    + room.getOpenTime().toString().substring(0, 5) + "-"
                    + room.getCloseTime().toString().substring(0, 5) + "）");
        }

        // 3. 座位时段重叠与本人时段重叠校验
        if (reservationMapper.countSeatOverlap(seatId, reserveDate, startTime, endTime, null) > 0) {
            throw new BusinessException(409, "该座位在所选时段已被抢先预约，请选择其他座位或加入候补");
        }
        if (reservationMapper.countUserOverlap(userId, reserveDate, startTime, endTime, null) > 0) {
            throw new BusinessException("您在该时间段内已有其他有效预约，不能重复占位");
        }

        // 4. 乐观锁推进座位版本号，进一步防御并发状态突变
        int bumped = seatMapper.bumpVersion(seat.getId(), seat.getVersion());
        if (bumped == 0) {
            throw new BusinessException(409, "座位并发竞争冲突，请刷新后重试");
        }

        int checkinTimeout = authService.getRuleInt("checkin_timeout_minutes", 15);
        LocalDateTime startDt = LocalDateTime.of(reserveDate, startTime);
        LocalDateTime now = LocalDateTime.now();
        // 若预约开始时间早于当前时刻（如预约“当下这一小时”），以当前时间起算签到截止线
        LocalDateTime baseForDeadline = startDt.isBefore(now) ? now : startDt;

        Reservation r = new Reservation();
        r.setReservationNo("RSV" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                + UUID.randomUUID().toString().substring(0, 4).toUpperCase());
        r.setUserId(userId);
        r.setRoomId(room.getId());
        r.setSeatId(seat.getId());
        r.setReserveDate(reserveDate);
        r.setStartTime(startTime);
        r.setEndTime(endTime);
        r.setStatus("PENDING_CHECKIN");
        r.setSource(source == null || source.isEmpty() ? "MANUAL" : source);
        r.setCheckinDeadline(baseForDeadline.plusMinutes(checkinTimeout));
        r.setExtendCount(0);
        r.setRemark(remark == null ? "" : remark.trim());
        reservationMapper.insert(r);

        authService.recordLog(userId, user.getRealName(), "CREATE_RESERVATION", "RESERVATION",
                r.getReservationNo(), room.getRoomName() + " " + seat.getSeatNo() + " " + reserveDate + " " + startTime + "-" + endTime);
        return reservationMapper.findById(r.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public Reservation confirmWaitlistOffer(Long userId, Long waitlistId) {
        Waitlist w = waitlistMapper.findById(waitlistId);
        if (w == null || !w.getUserId().equals(userId)) {
            throw new BusinessException("候补记录不存在");
        }
        if (!"OFFERED".equals(w.getStatus()) || w.getOfferedSeatId() == null) {
            throw new BusinessException("当前候补尚未分配补位或已失效");
        }
        if (w.getOfferDeadline() != null && w.getOfferDeadline().isBefore(LocalDateTime.now())) {
            w.setStatus("EXPIRED");
            waitlistMapper.updateStatus(w);
            throw new BusinessException("补位确认已超时，名额已顺延给下一位同学");
        }
        Reservation created = createReservation(userId, w.getOfferedSeatId(), w.getReserveDate(),
                w.getStartTime(), w.getEndTime(), "WAITLIST", "候补队列自动补位转正");
        w.setStatus("CONFIRMED");
        waitlistMapper.updateStatus(w);
        return created;
    }

    @Transactional(rollbackFor = Exception.class)
    public Reservation checkIn(Long userId, Long reservationId, String qrToken) {
        Reservation r = reservationMapper.findById(reservationId);
        if (r == null || !r.getUserId().equals(userId)) {
            throw new BusinessException(404, "预约记录不存在");
        }
        if (!"PENDING_CHECKIN".equals(r.getStatus())) {
            throw new BusinessException("当前状态（" + r.getStatus() + "）不支持签到操作");
        }
        if (qrToken != null && !qrToken.trim().isEmpty() && !qrToken.trim().equalsIgnoreCase(r.getQrToken())) {
            throw new BusinessException("扫码座位与预约座位不匹配，请扫描 " + r.getSeatNo() + " 桌面二维码");
        }
        LocalDateTime now = LocalDateTime.now();
        if (r.getCheckinDeadline() != null && now.isAfter(r.getCheckinDeadline())) {
            throw new BusinessException("已超过最晚签到时间，系统即将自动释放座位");
        }
        r.setStatus("IN_USE");
        r.setCheckinTime(now);
        r.setRemark("已完成扫码签到，使用中");
        if (reservationMapper.updateStatusAndTimes(r) == 0) {
            throw new BusinessException("预约状态已变更，请刷新重试");
        }
        return reservationMapper.findById(r.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public Reservation checkInByQrToken(Long userId, String qrToken) {
        Seat seat = seatMapper.findByQrToken(qrToken.trim());
        if (seat == null) {
            throw new BusinessException(404, "无效的座位二维码凭证：" + qrToken);
        }
        List<Reservation> myList = reservationMapper.findByUser(userId, "PENDING_CHECKIN", 10);
        for (Reservation r : myList) {
            if (r.getSeatId().equals(seat.getId())) {
                return checkIn(userId, r.getId(), qrToken);
            }
        }
        // 若正在暂离且扫码同一座位，自动返座
        List<Reservation> leaveList = reservationMapper.findByUser(userId, "TEMP_LEAVE", 10);
        for (Reservation r : leaveList) {
            if (r.getSeatId().equals(seat.getId())) {
                return returnFromLeave(userId, r.getId());
            }
        }
        throw new BusinessException("您在座位 " + seat.getSeatNo() + " 暂无待签到或暂离中的预约");
    }

    @Transactional(rollbackFor = Exception.class)
    public Reservation tempLeave(Long userId, Long reservationId) {
        Reservation r = reservationMapper.findById(reservationId);
        if (r == null || !r.getUserId().equals(userId)) {
            throw new BusinessException(404, "预约记录不存在");
        }
        if (!"IN_USE".equals(r.getStatus())) {
            throw new BusinessException("仅“使用中”的座位可以申请暂离");
        }
        int maxLeaveMin = authService.getRuleInt("temp_leave_max_minutes", 30);
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime endDt = LocalDateTime.of(r.getReserveDate(), r.getEndTime());
        LocalDateTime leaveDeadline = now.plusMinutes(maxLeaveMin);
        if (leaveDeadline.isAfter(endDt)) {
            leaveDeadline = endDt;
        }
        r.setStatus("TEMP_LEAVE");
        r.setLeaveStartTime(now);
        r.setLeaveDeadline(leaveDeadline);
        r.setRemark("已登记暂离，请于 " + leaveDeadline.toLocalTime().toString().substring(0, 5) + " 前返座");
        if (reservationMapper.updateStatusAndTimes(r) == 0) {
            throw new BusinessException("状态更新冲突，请刷新重试");
        }
        return reservationMapper.findById(r.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public Reservation returnFromLeave(Long userId, Long reservationId) {
        Reservation r = reservationMapper.findById(reservationId);
        if (r == null || !r.getUserId().equals(userId)) {
            throw new BusinessException(404, "预约记录不存在");
        }
        if (!"TEMP_LEAVE".equals(r.getStatus())) {
            throw new BusinessException("当前预约并非暂离状态");
        }
        if (r.getLeaveDeadline() != null && LocalDateTime.now().isAfter(r.getLeaveDeadline())) {
            throw new BusinessException("暂离已超时，无法返座");
        }
        r.setStatus("IN_USE");
        r.setLeaveStartTime(null);
        r.setLeaveDeadline(null);
        r.setRemark("暂离已返座，继续使用中");
        if (reservationMapper.updateStatusAndTimes(r) == 0) {
            throw new BusinessException("状态更新冲突，请刷新重试");
        }
        return reservationMapper.findById(r.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public Reservation extendReservation(Long userId, Long reservationId, Integer minutes) {
        Reservation r = reservationMapper.findById(reservationId);
        if (r == null || !r.getUserId().equals(userId)) {
            throw new BusinessException(404, "预约记录不存在");
        }
        if (!"IN_USE".equals(r.getStatus())) {
            throw new BusinessException("仅使用中的预约支持续约");
        }
        int maxExtends = authService.getRuleInt("max_extend_count", 1);
        int defaultStep = authService.getRuleInt("extend_step_minutes", 60);
        int step = (minutes != null && minutes >= 30 && minutes <= 120) ? minutes : defaultStep;
        if (r.getExtendCount() >= maxExtends) {
            throw new BusinessException("每次预约最多允许续约 " + maxExtends + " 次");
        }
        StudyRoom room = studyRoomMapper.findById(r.getRoomId());
        LocalTime newEnd = r.getEndTime().plusMinutes(step);
        if (newEnd.isAfter(room.getCloseTime()) || newEnd.isBefore(r.getEndTime())) {
            throw new BusinessException("续约后超出自习室闭馆时间（" + room.getCloseTime().toString().substring(0, 5) + "）");
        }
        if (reservationMapper.countSeatOverlap(r.getSeatId(), r.getReserveDate(), r.getEndTime(), newEnd, r.getId()) > 0) {
            throw new BusinessException("该座位下一时段已被其他同学预约，无法续约");
        }
        if (reservationMapper.extendReservation(r.getId(), newEnd, r.getVersion()) == 0) {
            throw new BusinessException("续约并发冲突，请刷新重试");
        }
        return reservationMapper.findById(r.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public Reservation checkOut(Long userId, Long reservationId) {
        Reservation r = reservationMapper.findById(reservationId);
        if (r == null || !r.getUserId().equals(userId)) {
            throw new BusinessException(404, "预约记录不存在");
        }
        if (!"IN_USE".equals(r.getStatus()) && !"TEMP_LEAVE".equals(r.getStatus())) {
            throw new BusinessException("仅使用中或暂离中的预约可签退");
        }
        r.setStatus("COMPLETED");
        r.setCheckoutTime(LocalDateTime.now());
        r.setLeaveStartTime(null);
        r.setLeaveDeadline(null);
        r.setRemark("学生主动签退，释放座位");
        if (reservationMapper.updateStatusAndTimes(r) == 0) {
            throw new BusinessException("状态更新冲突，请刷新重试");
        }
        int reward = authService.getRuleInt("normal_complete_reward", 1);
        creditService.adjustCredit(userId, r.getId(), reward, "NORMAL_COMPLETE",
                "按时签到并正常签退（" + r.getRoomName() + " " + r.getSeatNo() + "），奖励信用分");
        // 自动尝试触发候补补位
        waitlistService.tryOfferReleasedSeat(seatMapper.findById(r.getSeatId()), r.getReserveDate(), r.getStartTime(), r.getEndTime());
        return reservationMapper.findById(r.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public Reservation cancelReservation(Long userId, Long reservationId, boolean isAdminForce) {
        Reservation r = reservationMapper.findById(reservationId);
        if (r == null) {
            throw new BusinessException(404, "预约记录不存在");
        }
        if (!isAdminForce && !r.getUserId().equals(userId)) {
            throw new BusinessException(403, "无权取消他人的预约");
        }
        if (!"PENDING_CHECKIN".equals(r.getStatus()) && !(isAdminForce && ("IN_USE".equals(r.getStatus()) || "TEMP_LEAVE".equals(r.getStatus())))) {
            throw new BusinessException("仅待签到状态的预约可以取消；使用中请点击签退");
        }
        r.setStatus("CANCELLED");
        r.setCheckoutTime(LocalDateTime.now());
        r.setRemark(isAdminForce ? "管理员强制释放座位" : "学生主动取消预约");
        if (reservationMapper.updateStatusAndTimes(r) == 0) {
            throw new BusinessException("取消状态冲突，请刷新重试");
        }
        waitlistService.tryOfferReleasedSeat(seatMapper.findById(r.getSeatId()), r.getReserveDate(), r.getStartTime(), r.getEndTime());
        return reservationMapper.findById(r.getId());
    }

    public List<Reservation> listMyReservations(Long userId, String status) {
        return reservationMapper.findByUser(userId, status, 100);
    }

    /**
     * 定时任务扫描：未签到超时、暂离超时、到点自动签退、候补确认超时
     */
    @Transactional(rollbackFor = Exception.class)
    public int runLifecycleSweep() {
        LocalDateTime now = LocalDateTime.now();
        int changed = 0;

        int noShowPenalty = authService.getRuleInt("no_show_penalty", 10);
        for (Reservation r : reservationMapper.findExpiredPendingCheckin(now)) {
            r.setStatus("NO_SHOW_VIOLATION");
            r.setCheckoutTime(now);
            r.setRemark("超过签到截止时间未签到，系统自动释放并记违约");
            if (reservationMapper.updateStatusAndTimes(r) > 0) {
                changed++;
                creditService.adjustCredit(r.getUserId(), r.getId(), -noShowPenalty, "NO_SHOW",
                        "预约 " + r.getRoomName() + " " + r.getSeatNo() + " 未按时签到，自动扣除 " + noShowPenalty + " 分");
                waitlistService.tryOfferReleasedSeat(seatMapper.findById(r.getSeatId()), r.getReserveDate(), r.getStartTime(), r.getEndTime());
            }
        }

        int leavePenalty = authService.getRuleInt("leave_timeout_penalty", 8);
        for (Reservation r : reservationMapper.findExpiredTempLeave(now)) {
            r.setStatus("LEAVE_TIMEOUT_VIOLATION");
            r.setCheckoutTime(now);
            r.setRemark("暂离超过允许时长未返座，系统自动释放并记违约");
            if (reservationMapper.updateStatusAndTimes(r) > 0) {
                changed++;
                creditService.adjustCredit(r.getUserId(), r.getId(), -leavePenalty, "LEAVE_TIMEOUT",
                        "座位 " + r.getRoomName() + " " + r.getSeatNo() + " 暂离超时未返座，自动扣除 " + leavePenalty + " 分");
                waitlistService.tryOfferReleasedSeat(seatMapper.findById(r.getSeatId()), r.getReserveDate(), r.getStartTime(), r.getEndTime());
            }
        }

        int reward = authService.getRuleInt("normal_complete_reward", 1);
        for (Reservation r : reservationMapper.findOverdueInUse(LocalDate.now(), LocalTime.now())) {
            r.setStatus("COMPLETED");
            r.setCheckoutTime(now);
            r.setRemark("预约时段结束，系统自动签退");
            if (reservationMapper.updateStatusAndTimes(r) > 0) {
                changed++;
                creditService.adjustCredit(r.getUserId(), r.getId(), reward, "NORMAL_COMPLETE",
                        "正常完成自习（" + r.getRoomName() + " " + r.getSeatNo() + "），自动签退并奖励信用分");
            }
        }

        changed += waitlistService.expireOffersAndCascade();
        if (changed > 0) {
            log.info("[SeatSchedule] Lifecycle sweep processed {} records", changed);
        }
        return changed;
    }
}
