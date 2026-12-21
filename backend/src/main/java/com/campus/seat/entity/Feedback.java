package com.campus.seat.entity;

import java.time.LocalDateTime;

public class Feedback {
    private Long seatId;
    public Long getSeatId() { return seatId; }
    public void setSeatId(Long value) { this.seatId = value; }
    private String deviceStatus;
    public String getDeviceStatus() { return deviceStatus; }
    public void setDeviceStatus(String value) { this.deviceStatus = value; }
    private Integer repairHeld;
    public Integer getRepairHeld() { return repairHeld; }
    public void setRepairHeld(Integer value) { this.repairHeld = value; }
    private Integer otherRepairs;
    public Integer getOtherRepairs() { return otherRepairs; }
    public void setOtherRepairs(Integer value) { this.otherRepairs = value; }
    private Integer committed;
    public Integer getCommitted() { return committed; }
    public void setCommitted(Integer value) { this.committed = value; }
    private Long id;
    private String feedbackNo;
    private Long userId;
    private String category;
    private Long roomId;
    private String seatNo;
    private String title;
    private String content;
    private String status;
    private String adminReply;
    private Long handlerId;
    private LocalDateTime handledAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    // 联表展示字段
    private String userName;
    private String studentNo;
    private String roomName;
    private String roomCode;
    private String handlerName;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getFeedbackNo() { return feedbackNo; }
    public void setFeedbackNo(String feedbackNo) { this.feedbackNo = feedbackNo; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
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
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getAdminReply() { return adminReply; }
    public void setAdminReply(String adminReply) { this.adminReply = adminReply; }
    public Long getHandlerId() { return handlerId; }
    public void setHandlerId(Long handlerId) { this.handlerId = handlerId; }
    public LocalDateTime getHandledAt() { return handledAt; }
    public void setHandledAt(LocalDateTime handledAt) { this.handledAt = handledAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
    public String getUserName() { return userName; }
    public void setUserName(String userName) { this.userName = userName; }
    public String getStudentNo() { return studentNo; }
    public void setStudentNo(String studentNo) { this.studentNo = studentNo; }
    public String getRoomName() { return roomName; }
    public void setRoomName(String roomName) { this.roomName = roomName; }
    public String getRoomCode() { return roomCode; }
    public void setRoomCode(String roomCode) { this.roomCode = roomCode; }
    public String getHandlerName() { return handlerName; }
    public void setHandlerName(String handlerName) { this.handlerName = handlerName; }
}
