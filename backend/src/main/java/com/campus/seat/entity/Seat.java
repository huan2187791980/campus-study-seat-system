package com.campus.seat.entity;

import java.time.LocalDateTime;

public class Seat {
    private Long id;
    private Long roomId;
    private String seatNo;
    private Integer rowIdx;
    private Integer colIdx;
    private Integer hasWindow;
    private Integer hasPower;
    private Integer hasLamp;
    private String zoneLabel;
    private String qrToken;
    private String status;
    private Integer version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getRoomId() { return roomId; }
    public void setRoomId(Long roomId) { this.roomId = roomId; }
    public String getSeatNo() { return seatNo; }
    public void setSeatNo(String seatNo) { this.seatNo = seatNo; }
    public Integer getRowIdx() { return rowIdx; }
    public void setRowIdx(Integer rowIdx) { this.rowIdx = rowIdx; }
    public Integer getColIdx() { return colIdx; }
    public void setColIdx(Integer colIdx) { this.colIdx = colIdx; }
    public Integer getHasWindow() { return hasWindow; }
    public void setHasWindow(Integer hasWindow) { this.hasWindow = hasWindow; }
    public Integer getHasPower() { return hasPower; }
    public void setHasPower(Integer hasPower) { this.hasPower = hasPower; }
    public Integer getHasLamp() { return hasLamp; }
    public void setHasLamp(Integer hasLamp) { this.hasLamp = hasLamp; }
    public String getZoneLabel() { return zoneLabel; }
    public void setZoneLabel(String zoneLabel) { this.zoneLabel = zoneLabel; }
    public String getQrToken() { return qrToken; }
    public void setQrToken(String qrToken) { this.qrToken = qrToken; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
