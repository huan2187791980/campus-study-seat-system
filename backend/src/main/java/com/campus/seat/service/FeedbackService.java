package com.campus.seat.service;

import com.campus.seat.common.BusinessException;
import com.campus.seat.entity.Feedback;
import com.campus.seat.mapper.FeedbackMapper;
import com.campus.seat.mapper.SeatMapper;
import com.campus.seat.mapper.StudyRoomMapper;
import com.campus.seat.entity.Seat;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

@Service
public class FeedbackService {
    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final FeedbackMapper feedbackMapper;
    private final SeatMapper seatMapper;
    private final StudyRoomMapper roomMapper;
    private final NotificationService notificationService;
    private final AuthService authService;
    private final RealtimeEventService realtimeEventService;

    public FeedbackService(FeedbackMapper feedbackMapper, SeatMapper seatMapper, StudyRoomMapper roomMapper,
                           NotificationService notificationService,
                           AuthService authService,
                           RealtimeEventService realtimeEventService) {
        this.feedbackMapper = feedbackMapper;
        this.seatMapper = seatMapper;
        this.roomMapper = roomMapper;
        this.notificationService = notificationService;
        this.authService = authService;
        this.realtimeEventService = realtimeEventService;
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public Feedback submit(Long userId, String userName, String category, Long roomId,
                           String seatNo, String title, String content) {
        String cleanTitle = title == null ? "" : title.trim();
        String cleanContent = content == null ? "" : content.trim();
        if (cleanTitle.length() < 3) {
            throw new BusinessException(400, "反馈标题至少需要 3 个字");
        }
        if (cleanContent.length() < 6) {
            throw new BusinessException(400, "反馈详情至少需要 6 个字");
        }
        String cat = category == null ? "SUGGESTION" : category.trim().toUpperCase();
        if (!"FACILITY".equals(cat) && !"ENVIRONMENT".equals(cat) && !"SUGGESTION".equals(cat)) {
            cat = "SUGGESTION";
        }
        Feedback fb = new Feedback();
        fb.setFeedbackNo("FB" + LocalDateTime.now().format(NO_FMT) + UUID.randomUUID().toString().substring(0, 4).toUpperCase());
        fb.setUserId(userId);
        fb.setCategory(cat);
        fb.setRoomId(roomId);
        fb.setSeatNo(seatNo == null ? "" : seatNo.trim().toUpperCase());
        fb.setTitle(cleanTitle);
        fb.setContent(cleanContent);
        fb.setStatus("PENDING");
        fb.setAdminReply("");
        if (cleanTitle.length()>120 || cleanContent.length()>800 || fb.getSeatNo().length()>24) {
            throw new BusinessException(400, "标题最多120字，详情最多800字，座位号最多24字");
        }
        if (roomId!=null && roomMapper.findById(roomId)==null) {
            throw new BusinessException(400, "请选择有效的自习室");
        }
        if (!fb.getSeatNo().isEmpty()) {
            if (roomId==null || feedbackMapper.lockSeat(roomId,fb.getSeatNo())==null) {
                throw new BusinessException(400, "该自习室没有这个座位，请重新选择");
            }
            if ("FACILITY".equals(cat) && feedbackMapper.countDuplicate(fb)>0) {
                throw new BusinessException(409, "该座位的同类报修正在跟进，请查看我的反馈进度");
            }
        }
        feedbackMapper.insert(fb);

        authService.recordLog(userId, userName, "SUBMIT_FEEDBACK", "FEEDBACK", fb.getFeedbackNo(),
                "提交反馈：" + cleanTitle);
        realtimeEventService.publishAfterCommit("FEEDBACK_SUBMITTED",
                "有新的报修或反馈待处理", roomId, null, null);
        return feedbackMapper.findById(fb.getId());
    }

    public List<Feedback> listMine(Long userId) {
        return feedbackMapper.findByUser(userId);
    }

    public List<Feedback> listAll(String status) {
        return feedbackMapper.findAll(status);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public Feedback reply(Long adminId, String adminName, Long id, String status, String replyText,
                          String seatAction, String expectedStatus) {
        Feedback existing = feedbackMapper.lockTicket(id);
        if (existing == null) {
            throw new BusinessException(404, "反馈记录不存在");
        }
        String nextStatus = status == null ? "RESOLVED" : status.trim().toUpperCase();
        if (!"PROCESSING".equals(nextStatus) && !"RESOLVED".equals(nextStatus)) {
            throw new BusinessException(400, "请选择处理状态");
        }
        if ("RESOLVED".equals(existing.getStatus()) || (expectedStatus!=null && !expectedStatus.equals(existing.getStatus()))) {
            throw new BusinessException(409, "工单状态已更新，请刷新后查看");
        }
        String action = seatAction == null ? "NONE" : seatAction;
        String cleanReply = replyText == null ? "" : replyText.trim();
        if (cleanReply.length()>500) throw new BusinessException(400, "回复最多500字");
        if (!"NONE".equals(action)) {
            if (!"FACILITY".equals(existing.getCategory()) || existing.getRoomId()==null || existing.getSeatNo()==null || existing.getSeatNo().isEmpty()) {
                throw new BusinessException(400, "仅具体座位的设施报修可调整座位状态");
            }
            Long sid=feedbackMapper.lockSeat(existing.getRoomId(),existing.getSeatNo());
            if (sid==null) throw new BusinessException(409, "座位已变更，请刷新后重试");
            Seat seat=seatMapper.findByIdForUpdate(sid);
            boolean hold="HOLD".equals(action);
            if (hold && "PROCESSING".equals(nextStatus)) {
                if (!"AVAILABLE".equals(seat.getStatus())) throw new BusinessException(409, "座位已停用，请仅更新工单进度");
                if (feedbackMapper.commitments(sid)>0) throw new BusinessException(409, "已有有效预约或候补保留，暂不能封座，可先仅受理工单");
            } else if ("REOPEN".equals(action) && "RESOLVED".equals(nextStatus)) {
                Feedback link=feedbackMapper.findById(id);
                if (!Integer.valueOf(1).equals(link.getRepairHeld())) throw new BusinessException(409, "此座位并非由报修封座，请至场馆管理核实");
                if (link.getOtherRepairs()>0) throw new BusinessException(409, "同座仍有其他未办结报修，请先保留封座");
            } else throw new BusinessException(400, "工单状态与座位操作不匹配");
            if (seatMapper.updateStatusWithVersion(sid, hold ? "MAINTENANCE" : "AVAILABLE",seat.getVersion())!=1) {
                throw new BusinessException(409, "座位状态已变化，请重新核实");
            }
            authService.recordLog(adminId,adminName,hold ? "REPAIR_HOLD" : "REPAIR_OPEN", "SEAT", String.valueOf(sid),
                    existing.getFeedbackNo()+" · "+seat.getSeatNo()+(hold ? " 封座检修" : " 恢复开放"));
            realtimeEventService.publishAfterCommit("SEAT_STATUS_CHANGED",seat.getSeatNo()+(hold ? " 封座检修" : " 恢复开放"),existing.getRoomId(),null,null);
        }
        if (cleanReply.isEmpty()) {
            cleanReply = "PROCESSING".equals(nextStatus) ? "管理员已受理，正在现场核查处理中。" : "问题已处理完毕，感谢您的反馈。";
        }
        feedbackMapper.updateReply(id, nextStatus, cleanReply, adminId, LocalDateTime.now());
        notificationService.send(
                existing.getUserId(),
                "FEEDBACK",
                "RESOLVED".equals(nextStatus) ? "你的反馈已办结" : "你的反馈处理中",
                "「" + existing.getTitle() + "」：" + cleanReply,
                "FEEDBACK",
                existing.getFeedbackNo()
        );
        authService.recordLog(adminId, adminName, "REPLY_FEEDBACK", "FEEDBACK", existing.getFeedbackNo(),
                "状态更新为 " + nextStatus + "：" + cleanReply);
        realtimeEventService.publishAfterCommit("FEEDBACK_REPLIED",
                "报修与反馈进度已更新", existing.getRoomId(), null, null);
        return feedbackMapper.findById(id);
    }
}
