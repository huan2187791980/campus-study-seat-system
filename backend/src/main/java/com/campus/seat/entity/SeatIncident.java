package com.campus.seat.entity;

import java.time.LocalDateTime;

public class SeatIncident {
    private Long id;
    private String incidentNo;
    private Long reporterId;
    private Long roomId;
    private Long seatId;
    private Long reporterReservationId;
    private Long suspectUserId;
    private Long suspectReservationId;
    private String incidentType;
    private String description;
    private Long reassignedSeatId;
    private String status;
    private Integer penaltyPoints;
    private Long handlerId;
    private String handleNote;
    private LocalDateTime handledAt;
    private LocalDateTime createdAt;

    // 联表展示字段
    private String reporterName;
    private String reporterStudentNo;
    private String roomName;
    private String roomCode;
    private String seatNo;
    private String suspectUserName;
    private String suspectStudentNo;
    private String reassignedSeatNo;
    private String handlerName;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getIncidentNo() { return incidentNo; }
    public void setIncidentNo(String incidentNo) { this.incidentNo = incidentNo; }
    public Long getReporterId() { return reporterId; }
    public void setReporterId(Long reporterId) { this.reporterId = reporterId; }
    public Long getRoomId() { return roomId; }
    public void setRoomId(Long roomId) { this.roomId = roomId; }
    public Long getSeatId() { return seatId; }
    public void setSeatId(Long seatId) { this.seatId = seatId; }
    public Long getReporterReservationId() { return reporterReservationId; }
    public void setReporterReservationId(Long reporterReservationId) { this.reporterReservationId = reporterReservationId; }
    public Long getSuspectUserId() { return suspectUserId; }
    public void setSuspectUserId(Long suspectUserId) { this.suspectUserId = suspectUserId; }
    public Long getSuspectReservationId() { return suspectReservationId; }
    public void setSuspectReservationId(Long suspectReservationId) { this.suspectReservationId = suspectReservationId; }
    public String getIncidentType() { return incidentType; }
    public void setIncidentType(String incidentType) { this.incidentType = incidentType; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Long getReassignedSeatId() { return reassignedSeatId; }
    public void setReassignedSeatId(Long reassignedSeatId) { this.reassignedSeatId = reassignedSeatId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Integer getPenaltyPoints() { return penaltyPoints; }
    public void setPenaltyPoints(Integer penaltyPoints) { this.penaltyPoints = penaltyPoints; }
    public Long getHandlerId() { return handlerId; }
    public void setHandlerId(Long handlerId) { this.handlerId = handlerId; }
    public String getHandleNote() { return handleNote; }
    public void setHandleNote(String handleNote) { this.handleNote = handleNote; }
    public LocalDateTime getHandledAt() { return handledAt; }
    public void setHandledAt(LocalDateTime handledAt) { this.handledAt = handledAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public String getReporterName() { return reporterName; }
    public void setReporterName(String reporterName) { this.reporterName = reporterName; }
    public String getReporterStudentNo() { return reporterStudentNo; }
    public void setReporterStudentNo(String reporterStudentNo) { this.reporterStudentNo = reporterStudentNo; }
    public String getRoomName() { return roomName; }
    public void setRoomName(String roomName) { this.roomName = roomName; }
    public String getRoomCode() { return roomCode; }
    public void setRoomCode(String roomCode) { this.roomCode = roomCode; }
    public String getSeatNo() { return seatNo; }
    public void setSeatNo(String seatNo) { this.seatNo = seatNo; }
    public String getSuspectUserName() { return suspectUserName; }
    public void setSuspectUserName(String suspectUserName) { this.suspectUserName = suspectUserName; }
    public String getSuspectStudentNo() { return suspectStudentNo; }
    public void setSuspectStudentNo(String suspectStudentNo) { this.suspectStudentNo = suspectStudentNo; }
    public String getReassignedSeatNo() { return reassignedSeatNo; }
    public void setReassignedSeatNo(String reassignedSeatNo) { this.reassignedSeatNo = reassignedSeatNo; }
    public String getHandlerName() { return handlerName; }
    public void setHandlerName(String handlerName) { this.handlerName = handlerName; }
}
