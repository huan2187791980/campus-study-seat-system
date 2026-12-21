package com.campus.seat.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

public class Waitlist {
    private Long id;
    private Long userId;
    private Long roomId;
    private Long seatId;
    private LocalDate reserveDate;
    private LocalTime startTime;
    private LocalTime endTime;
    private Integer preferWindow;
    private Integer preferPower;
    private String status;
    private Long offeredSeatId;
    private LocalDateTime offerDeadline;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    private Integer queuePosition;
    public Integer getQueuePosition() { return queuePosition; }
    public void setQueuePosition(Integer position) { this.queuePosition = position; }
    public long getServerNowMs() { return System.currentTimeMillis(); }
    public Long getDeadlineEpochMs() {
        return offerDeadline == null ? null : offerDeadline.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
    }
    private String roomName;
    private String offeredSeatNo;
    private String targetSeatNo;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public Long getRoomId() { return roomId; }
    public void setRoomId(Long roomId) { this.roomId = roomId; }
    public Long getSeatId() { return seatId; }
    public void setSeatId(Long seatId) { this.seatId = seatId; }
    public LocalDate getReserveDate() { return reserveDate; }
    public void setReserveDate(LocalDate reserveDate) { this.reserveDate = reserveDate; }
    public LocalTime getStartTime() { return startTime; }
    public void setStartTime(LocalTime startTime) { this.startTime = startTime; }
    public LocalTime getEndTime() { return endTime; }
    public void setEndTime(LocalTime endTime) { this.endTime = endTime; }
    public Integer getPreferWindow() { return preferWindow; }
    public void setPreferWindow(Integer preferWindow) { this.preferWindow = preferWindow; }
    public Integer getPreferPower() { return preferPower; }
    public void setPreferPower(Integer preferPower) { this.preferPower = preferPower; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Long getOfferedSeatId() { return offeredSeatId; }
    public void setOfferedSeatId(Long offeredSeatId) { this.offeredSeatId = offeredSeatId; }
    public LocalDateTime getOfferDeadline() { return offerDeadline; }
    public void setOfferDeadline(LocalDateTime offerDeadline) { this.offerDeadline = offerDeadline; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
    public String getRoomName() { return roomName; }
    public void setRoomName(String roomName) { this.roomName = roomName; }
    public String getOfferedSeatNo() { return offeredSeatNo; }
    public void setOfferedSeatNo(String offeredSeatNo) { this.offeredSeatNo = offeredSeatNo; }
    public String getTargetSeatNo() { return targetSeatNo; }
    public void setTargetSeatNo(String targetSeatNo) { this.targetSeatNo = targetSeatNo; }
}
