package com.campus.seat.controller;

import com.campus.seat.common.RequireRole;
import com.campus.seat.common.Result;
import com.campus.seat.common.UserContext;
import com.campus.seat.entity.Feedback;
import com.campus.seat.service.FeedbackService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/feedback")
public class FeedbackController {
    private final FeedbackService feedbackService;

    public FeedbackController(FeedbackService feedbackService) {
        this.feedbackService = feedbackService;
    }

    public static class SubmitFeedbackReq {
        private String category;
        private Long roomId;
        private String seatNo;
        private String title;
        private String content;

        public String getCategory() { return category; }
        public void setCategory(String category) { this.category = category; }
        public Long getRoomId() { return roomId; }
        public void setRoomId(Long roomId) { this.roomId = roomId; }
        public String getSeatNo() { return seatNo; }
        public void setSeatNo(String seatNo) { this.seatNo = seatNo; }
        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }
        public String getContent() { return content; }
        public void setContent(String content) { this.content = content; }
    }

    @RequireRole
    @PostMapping("")
    public Result<Feedback> submit(@RequestBody SubmitFeedbackReq req) {
        UserContext.CurrentUser u = UserContext.require();
        Feedback fb = feedbackService.submit(
                u.getId(), u.getRealName(), req.getCategory(), req.getRoomId(),
                req.getSeatNo(), req.getTitle(), req.getContent());
        return Result.ok("反馈已提交，管理员将尽快跟进", fb);
    }

    @RequireRole
    @GetMapping("/my")
    public Result<List<Feedback>> myList() {
        return Result.ok(feedbackService.listMine(UserContext.require().getId()));
    }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @GetMapping("/admin")
    public Result<List<Feedback>> adminList(@RequestParam(required = false) String status) {
        return Result.ok(feedbackService.listAll(status));
    }

    @RequireRole({"ADMIN", "SUPER_ADMIN"})
    @PostMapping("/{id}/reply")
    public Result<Feedback> reply(@PathVariable Long id, @RequestBody Map<String, String> body) {
        UserContext.CurrentUser admin = UserContext.require();
        String status = body == null ? "RESOLVED" : body.get("status");
        String reply = body == null ? "" : body.get("adminReply");
        Feedback fb = feedbackService.reply(admin.getId(), admin.getRealName(), id, status, reply,
                body==null ? null : body.get("seatAction"), body==null ? null : body.get("expectedStatus"));
        return Result.ok("已回复并通知学生", fb);
    }
}
