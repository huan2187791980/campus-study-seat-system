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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
    private final RealtimeEventService realtimeEventService;
    private final NotificationService notificationService;

    public ReservationService(ReservationMapper reservationMapper,
                              SeatMapper seatMapper,
                              StudyRoomMapper studyRoomMapper,
                              UserMapper userMapper,
                              WaitlistMapper waitlistMapper,
                              AuthService authService,
                              CreditService creditService,
                              WaitlistService waitlistService,
                              TransactionTemplate transactionTemplate,
                              RealtimeEventService realtimeEventService,
                              NotificationService notificationService) {
        this.reservationMapper = reservationMapper;
        this.seatMapper = seatMapper;
        this.studyRoomMapper = studyRoomMapper;
        this.userMapper = userMapper;
        this.waitlistMapper = waitlistMapper;
        this.authService = authService;
        this.creditService = creditService;
        this.waitlistService = waitlistService;
        this.transactionTemplate = transactionTemplate;
        this.realtimeEventService = realtimeEventService;
        this.notificationService = notificationService;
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

        int checkinTimeout = authService.getRuleInt("checkin_timeout_minutes", 10);
        LocalDateTime startDt = LocalDateTime.of(reserveDate, startTime);
        LocalDateTime now = LocalDateTime.now();
        if (reserveDate.equals(today) && startDt.isBefore(now.minusMinutes(checkinTimeout))) {
            throw new BusinessException("所选开始时段已超过现场签到窗口，请选择当前或稍后的时段");
        }
        // 若预约开始时间略早于当前时刻（如刚开场几分钟内现场补约），以当前时间起算 10 分钟扫码截止线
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
        realtimeEventService.publishAfterCommit("RESERVATION_CREATED",
                user.getRealName() + " 预约了 " + room.getRoomCode() + " 室 " + seat.getSeatNo() + "（" + startTime.toString().substring(0, 5) + "-" + endTime.toString().substring(0, 5) + "）",
                room.getId(), userId, null);
        return reservationMapper.findById(r.getId());
    }

    @Transactional(rollbackFor=Exception.class, isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public Reservation confirmWaitlistOffer(Long userId, Long waitlistId) {
        Waitlist hint = waitlistMapper.findById(waitlistId);
        if (hint == null || !userId.equals(hint.getUserId())) throw new BusinessException("候补记录不存在");
        if (hint.getOfferedSeatId() == null) throw new BusinessException("尚无可确认的补位");
        // 与释放、放弃使用同一把座位行锁。转正失败时整个事务回滚，保留原来的确认资格。
        seatMapper.findByIdForUpdate(hint.getOfferedSeatId());
        Waitlist w = waitlistMapper.lockById(waitlistId);
        if (w == null || !userId.equals(w.getUserId()) || !hint.getOfferedSeatId().equals(w.getOfferedSeatId())
                || !"OFFERED".equals(w.getStatus())) throw new BusinessException("候补已处理，请刷新记录");
        if (w.getOfferDeadline() == null || !w.getOfferDeadline().isAfter(LocalDateTime.now()))
            throw new BusinessException("确认时间已结束，名额将自动顺延");
        if (waitlistMapper.change(w,"OFFERED","CONFIRMED") != 1) throw new BusinessException("候补状态已变化");
        return doCreateReservationTx(userId,w.getOfferedSeatId(),w.getReserveDate(),w.getStartTime(),w.getEndTime(),
                "WAITLIST","候补确认转正");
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
        if (qrToken == null || qrToken.trim().isEmpty()) {
            throw new BusinessException("仅支持到场扫描桌面二维码签到，禁止远程一键签到");
        }
        if (!qrToken.trim().equalsIgnoreCase(r.getQrToken())) {
            throw new BusinessException("扫码座位与预约座位不匹配，请扫描 " + r.getSeatNo() + " 桌面二维码");
        }
        int advanceMin = authService.getRuleInt("checkin_advance_minutes", 10);
        int timeoutMin = authService.getRuleInt("checkin_timeout_minutes", 10);
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime startDt = LocalDateTime.of(r.getReserveDate(), r.getStartTime());
        LocalDateTime earliestCheckin = startDt.minusMinutes(advanceMin);
        if (now.isBefore(earliestCheckin)) {
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MM-dd HH:mm");
            throw new BusinessException("未到现场签到时间！仅限预约开始前 " + advanceMin + " 分钟至开始后 " + timeoutMin
                    + " 分钟内（" + earliestCheckin.format(fmt) + " 起）扫桌贴码签到，请预留前序同学收拾物品时间");
        }
        if (r.getCheckinDeadline() != null && now.isAfter(r.getCheckinDeadline())) {
            throw new BusinessException("已超过预约开始后 " + timeoutMin + " 分钟签到窗口，系统即将自动释放座位");
        }
        r.setStatus("IN_USE");
        r.setCheckinTime(now);
        r.setRemark("已通过桌面二维码现场核验入座");
        if (reservationMapper.updateStatusAndTimes(r) == 0) {
            throw new BusinessException("预约状态已变更，请刷新重试");
        }
        realtimeEventService.publishAfterCommit("CHECKED_IN",
                r.getUserName() + " 扫码入座 " + r.getRoomCode() + " 室 " + r.getSeatNo(),
                r.getRoomId(), userId, null);
        return reservationMapper.findById(r.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public Reservation checkInByQrToken(Long userId, String qrToken) {
        if (qrToken == null || qrToken.trim().isEmpty()) {
            throw new BusinessException("请扫描或输入有效的书桌二维码凭证");
        }
        Seat seat = seatMapper.findByQrToken(qrToken.trim());
        if (seat == null) {
            throw new BusinessException(404, "无效的座位二维码凭证：" + qrToken);
        }
        // 优先匹配最早一场（按日期升序，避免明日预约遮挡今日待签到单）
        List<Reservation> myList = reservationMapper.findByUser(userId, "PENDING_CHECKIN", 20);
        Reservation matchedPending = null;
        for (Reservation r : myList) {
            if (r.getSeatId().equals(seat.getId())) {
                if (matchedPending == null
                        || r.getReserveDate().isBefore(matchedPending.getReserveDate())
                        || (r.getReserveDate().equals(matchedPending.getReserveDate())
                        && r.getStartTime().isBefore(matchedPending.getStartTime()))) {
                    matchedPending = r;
                }
            }
        }
        if (matchedPending != null) {
            return checkIn(userId, matchedPending.getId(), qrToken);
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
        realtimeEventService.publishAfterCommit("TEMP_LEAVE",
                r.getUserName() + " 登记暂离 " + r.getRoomCode() + " 室 " + r.getSeatNo(),
                r.getRoomId(), userId, null);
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
        realtimeEventService.publishAfterCommit("RETURNED_FROM_LEAVE",
                r.getUserName() + " 暂离返座 " + r.getRoomCode() + " 室 " + r.getSeatNo(),
                r.getRoomId(), userId, null);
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
        seatMapper.findByIdForUpdate(r.getSeatId());
        if (reservationMapper.countSeatOverlap(r.getSeatId(), r.getReserveDate(), r.getEndTime(), newEnd, r.getId()) > 0) {
            throw new BusinessException("该座位下一时段已被其他同学预约，无法续约");
        }
        if (reservationMapper.extendReservation(r.getId(), newEnd, r.getVersion()) == 0) {
            throw new BusinessException("续约并发冲突，请刷新重试");
        }
        realtimeEventService.publishAfterCommit("EXTENDED",
                r.getUserName() + " 续约 " + r.getRoomCode() + " 室 " + r.getSeatNo() + " 至 " + newEnd.toString().substring(0, 5),
                r.getRoomId(), userId, null);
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
        boolean earlyRelease = LocalDate.now().equals(r.getReserveDate())
                && LocalDateTime.now().plusMinutes(30).isBefore(LocalDateTime.of(r.getReserveDate(), r.getEndTime()));
        if (earlyRelease) {
            creditService.adjustCredit(userId, r.getId(), reward + 1, "NORMAL_COMPLETE",
                    "提前30分钟以上主动签退释放座位（" + r.getRoomName() + " " + r.getSeatNo() + "），额外奖励信用分");
        } else {
            creditService.adjustCredit(userId, r.getId(), reward, "NORMAL_COMPLETE",
                    "按时签到并正常签退（" + r.getRoomName() + " " + r.getSeatNo() + "），奖励信用分");
        }
        // 自动尝试触发候补补位
        waitlistService.tryOfferReleasedSeat(seatMapper.findById(r.getSeatId()), r.getReserveDate(), r.getStartTime(), r.getEndTime());
        realtimeEventService.publishAfterCommit("CHECKED_OUT",
                r.getUserName() + (earlyRelease ? " 提前签退释放 " : " 签退释放 ") + r.getRoomCode() + " 室 " + r.getSeatNo(),
                r.getRoomId(), userId, null);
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
        realtimeEventService.publishAfterCommit("CANCELLED",
                r.getUserName() + " 取消了 " + r.getRoomCode() + " 室 " + r.getSeatNo() + " 预约",
                r.getRoomId(), r.getUserId(), null);
        return reservationMapper.findById(r.getId());
    }

    public List<Reservation> listMyReservations(Long userId, String status) {
        return reservationMapper.findByUser(userId, status, 100);
    }

    public List<Reservation> listLiveReservations(Long roomId, String status) {
        return reservationMapper.findAllActiveLive(LocalDate.now(), roomId, status);
    }

    @Transactional(rollbackFor = Exception.class)
    public Reservation adminForceRelease(Long adminId, String adminName, Long reservationId, String reason, boolean deductHoggingPenalty) {
        Reservation r = reservationMapper.findById(reservationId);
        if (r == null) {
            throw new BusinessException(404, "预约记录不存在");
        }
        if (!"PENDING_CHECKIN".equals(r.getStatus()) && !"IN_USE".equals(r.getStatus()) && !"TEMP_LEAVE".equals(r.getStatus())) {
            throw new BusinessException("该记录已结束，无需释放");
        }
        String note = (reason != null && !reason.trim().isEmpty()) ? reason.trim() : "馆员现场巡检强制清台释放";
        r.setStatus(deductHoggingPenalty ? "LEAVE_TIMEOUT_VIOLATION" : "CANCELLED");
        r.setCheckoutTime(LocalDateTime.now());
        r.setLeaveStartTime(null);
        r.setLeaveDeadline(null);
        r.setRemark(note);
        if (reservationMapper.updateStatusAndTimes(r) == 0) {
            throw new BusinessException("释放冲突，请刷新重试");
        }
        if (deductHoggingPenalty) {
            int penalty = authService.getRuleInt("hogging_penalty", 12);
            creditService.adjustCredit(r.getUserId(), r.getId(), -penalty, "HOGGING_BELONGINGS",
                    "馆员现场巡检核实空座占物/超时滞留（" + r.getRoomName() + " " + r.getSeatNo() + "），扣除 " + penalty + " 分");
        }
        authService.recordLog(adminId, adminName, "ADMIN_FORCE_RELEASE", "RESERVATION", r.getReservationNo(),
                r.getRoomName() + " " + r.getSeatNo() + "：" + note + (deductHoggingPenalty ? "（已追扣信用分）" : ""));
        waitlistService.tryOfferReleasedSeat(seatMapper.findById(r.getSeatId()), r.getReserveDate(), r.getStartTime(), r.getEndTime());
        notificationService.send(r.getUserId(), "INCIDENT",
                "座位已被馆员现场清台释放",
                r.getRoomName() + " " + r.getSeatNo() + " 座因「" + note + "」已被强制释放" + (deductHoggingPenalty ? "并追扣信用分。" : "。"),
                "RESERVATION", String.valueOf(r.getId()));
        realtimeEventService.publishAfterCommit("ADMIN_FORCE_RELEASE",
                adminName + " 强制释放 " + r.getRoomCode() + " 室 " + r.getSeatNo() + (deductHoggingPenalty ? "（占座追扣）" : ""),
                r.getRoomId(), r.getUserId(), null);
        return reservationMapper.findById(r.getId());
    }

    // 复用本人的历史记录，保留分钟精度，供周报比较相同星期和时刻。
    private List<Map<String, Object>> studySessions(List<Reservation> history, LocalDateTime asOf) {
        List<Map<String, Object>> sessions = new java.util.ArrayList<>();
        for (Reservation r : history) {
            boolean finished = "COMPLETED".equals(r.getStatus());
            if (!finished && !"IN_USE".equals(r.getStatus()) && !"TEMP_LEAVE".equals(r.getStatus())) continue;
            if (r.getReserveDate() == null || r.getReserveDate().isAfter(asOf.toLocalDate()) || r.getEndTime() == null) continue;
            LocalDateTime start = r.getCheckinTime();
            if (start == null || start.isAfter(asOf) || (finished && r.getCheckoutTime() == null)) continue;
            LocalDateTime stop = r.getReserveDate().atTime(r.getEndTime());
            if (stop.isAfter(asOf)) stop = asOf;
            if (r.getCheckoutTime() != null && r.getCheckoutTime().isBefore(stop)) stop = r.getCheckoutTime();
            long minutes = java.time.Duration.between(start, stop).toMinutes();
            if (minutes <= 0) continue;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("day", r.getReserveDate().toString());
            item.put("startSecond", java.time.Duration.between(r.getReserveDate().atStartOfDay(), start).getSeconds());
            item.put("minutes", minutes);
            item.put("roomId", r.getRoomId());
            item.put("roomCode", r.getRoomCode());
            item.put("seatId", r.getSeatId());
            item.put("seatNo", r.getSeatNo());
            sessions.add(item);
        }
        return sessions;
    }

    public Map<String, Object> getUserStudyHeatmap(Long userId, int days) {
        LocalDateTime asOf = LocalDateTime.now().withNano(0);
        int span = Math.max(14, Math.min(180, days));
        List<Map<String, Object>> daily = reservationMapper.findUserDailyStudyHeatmap(userId, span);
        List<Reservation> history = reservationMapper.findRecentHistoryByUser(userId, span - 1);
        double totalHours = 0.0;
        int completedCount = 0;
        int violationCount = 0;
        int morning = 0, afternoon = 0, evening = 0;
        Map<String, Integer> roomCount = new LinkedHashMap<String, Integer>();
        for (Map<String, Object> d : daily) {
            double hours = ((Number) d.getOrDefault("minutes", 0)).doubleValue() / 60.0;
            d.put("hours", Math.round(hours * 10.0) / 10.0);
            totalHours += hours;
        }
        for (Reservation r : history) {
            if (r.getReserveDate().isAfter(LocalDate.now())) continue;
            if ("COMPLETED".equals(r.getStatus())) {
                completedCount++;
                int h = r.getStartTime().getHour();
                if (h < 12) morning++;
                else if (h < 18) afternoon++;
                else evening++;
                String rn = r.getRoomName() != null ? r.getRoomName() : "自习室";
                roomCount.put(rn, roomCount.getOrDefault(rn, 0) + 1);
            } else if (r.getStatus() != null && r.getStatus().contains("VIOLATION")) {
                violationCount++;
            }
        }
        String favRoom = "暂无已完成记录";
        int maxRm = 0;
        for (Map.Entry<String, Integer> e : roomCount.entrySet()) {
            if (e.getValue() > maxRm) { maxRm = e.getValue(); favRoom = e.getKey(); }
        }
        String favSlot = (afternoon >= morning && afternoon >= evening) ? "午后 (12:00–18:00)"
                : (morning >= evening ? "上午 (08:00–12:00)" : "晚间 (18:00–21:00)");
        if (completedCount == 0) favSlot = "待积累画像";
        int validTotal = completedCount + violationCount;
        Double punctualityRate = validTotal > 0 ? Math.round((completedCount * 1000.0) / validTotal) / 10.0 : null;

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("days", span);
        out.put("activeDays", daily.size());
        out.put("totalHours", Math.round(totalHours * 10.0) / 10.0);
        out.put("completedSessions", completedCount);
        out.put("violationSessions", violationCount);
        out.put("punctualityRate", punctualityRate);
        out.put("favoriteRoom", favRoom);
        out.put("favoriteSlot", favSlot);
        out.put("asOf", asOf.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        out.put("studySessions", studySessions(history, asOf));
        out.put("daily", daily);
        return out;
    }

    /**
     * 定时任务扫描：未签到超时、暂离超时、到点自动签退、候补确认超时
     */
    @Transactional(rollbackFor = Exception.class, isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public int runLifecycleSweep() {
        // 候补释放与状态迁移随本次扫描一起提交。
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

        // 开场前 10 分钟扫码提醒 & 结束前 10 分钟收拾物品交接提醒
        LocalDate today = LocalDate.now();
        LocalTime nowTime = LocalTime.now();
        for (Reservation r : reservationMapper.findStartingSoonPending(today, nowTime, nowTime.plusMinutes(10))) {
            notificationService.sendOnce(r.getUserId(), "REMINDER",
                    "开场前 10 分钟扫码提醒 · " + r.getRoomCode() + " 室 " + r.getSeatNo(),
                    "您预约的 " + r.getRoomName() + " " + r.getSeatNo() + " 座将于 " + r.getStartTime().toString().substring(0, 5)
                            + " 开始，现已开放现场扫桌贴码签到。",
                    "START_REMIND", String.valueOf(r.getId()));
        }
        for (Reservation r : reservationMapper.findEndingSoonInUse(today, nowTime, nowTime.plusMinutes(10))) {
            notificationService.sendOnce(r.getUserId(), "REMINDER",
                    "结束前 10 分钟交接提醒 · 请提前整理物品",
                    "您的 " + r.getRoomName() + " " + r.getSeatNo() + " 座将于 " + r.getEndTime().toString().substring(0, 5)
                            + " 结束，请提前收拾随身物品并按时签退，避免留物影响下位同学。",
                    "END_REMIND", String.valueOf(r.getId()));
        }

        // 闭馆双段提醒：20:30 提醒剩余半小时闭馆，20:50 提醒最后 10 分钟离场（按日幂等防重）
        LocalTime closeWarn30 = LocalTime.of(20, 30);
        LocalTime closeWarn10 = LocalTime.of(20, 50);
        LocalTime closeFinal = LocalTime.of(21, 0);
        if (!nowTime.isBefore(closeWarn30) && nowTime.isBefore(closeFinal)) {
            List<Reservation> activeTonight = reservationMapper.findAllActiveLive(today, null, null);
            for (Reservation r : activeTonight) {
                if (!"IN_USE".equals(r.getStatus()) && !"TEMP_LEAVE".equals(r.getStatus())) continue;
                if (!nowTime.isBefore(closeWarn10)) {
                    notificationService.sendOnce(r.getUserId(), "REMINDER",
                            "闭馆最后 10 分钟提醒 · 21:00 准时闭馆",
                            "距离 21:00 闭馆仅剩最后 10 分钟！请尽快整理 " + r.getRoomName() + " " + r.getSeatNo()
                                    + " 座随身物品并完成签退离场。",
                            "CLOSE_10_REMIND", today + "-" + r.getId());
                } else {
                    notificationService.sendOnce(r.getUserId(), "REMINDER",
                            "闭馆前半小时提醒 · 21:00 闭馆",
                            "主图书馆将于 21:00 闭馆（距闭馆还有半小时），请合理安排 " + r.getRoomName() + " " + r.getSeatNo()
                                    + " 座最后阶段学习进度。",
                            "CLOSE_30_REMIND", today + "-" + r.getId());
                }
            }
        }

        if (changed > 0) {
            log.info("[SeatSchedule] Lifecycle sweep processed {} records", changed);
            realtimeEventService.publishAfterCommit("LIFECYCLE_SWEEP",
                    "系统定时巡检自动处理 " + changed + " 条超时/到点记录", null, null, null);
        }
        return changed;
    }
}
