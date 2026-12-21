package com.campus.seat.service;

import com.campus.seat.common.BusinessException;
import com.campus.seat.entity.Reservation;
import com.campus.seat.entity.Seat;
import com.campus.seat.entity.SeatIncident;
import com.campus.seat.mapper.ReservationMapper;
import com.campus.seat.mapper.SeatIncidentMapper;
import com.campus.seat.mapper.SeatMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class SeatIncidentService {
    private final SeatIncidentMapper incidentMapper;
    private final SeatMapper seatMapper;
    private final ReservationMapper reservationMapper;
    private final AuthService authService;
    private final CreditService creditService;
    private final RealtimeEventService realtimeEventService;
    private final NotificationService notificationService;

    public SeatIncidentService(SeatIncidentMapper incidentMapper,
                               SeatMapper seatMapper,
                               ReservationMapper reservationMapper,
                               AuthService authService,
                               CreditService creditService,
                               RealtimeEventService realtimeEventService,
                               NotificationService notificationService) {
        this.incidentMapper = incidentMapper;
        this.seatMapper = seatMapper;
        this.reservationMapper = reservationMapper;
        this.authService = authService;
        this.creditService = creditService;
        this.realtimeEventService = realtimeEventService;
        this.notificationService = notificationService;
    }

    /**
     * 学生现场上报桌面私人物品滞留 / 前序超时霸座，自动溯源前序占用人，并可选一键同室邻近改派空座
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> reportIncident(Long reporterId, String reporterName, Long seatId,
                                              Long reservationId, String incidentType, String description,
                                              boolean requestReassign) {
        Seat seat = seatMapper.findById(seatId);
        if (seat == null) {
            throw new BusinessException(404, "目标座位不存在");
        }
        String type = (incidentType == null || incidentType.trim().isEmpty()) ? "BELONGINGS_LEFT" : incidentType.trim();
        String desc = (description == null || description.trim().length() < 4)
                ? "现场发现该座位桌面遗留私人物品或前序人员超时未离座，申请馆员清台协调"
                : description.trim();

        // 1. 尝试定位上报人当前在该座的有效预约
        Reservation reporterRes = null;
        if (reservationId != null) {
            Reservation tmp = reservationMapper.findById(reservationId);
            if (tmp != null && tmp.getUserId().equals(reporterId)
                    && ("PENDING_CHECKIN".equals(tmp.getStatus()) || "IN_USE".equals(tmp.getStatus()))) {
                reporterRes = tmp;
            }
        } else {
            List<Reservation> myActive = reservationMapper.findByUser(reporterId, null, 15);
            for (Reservation r : myActive) {
                if (r.getSeatId().equals(seatId)
                        && ("PENDING_CHECKIN".equals(r.getStatus()) || "IN_USE".equals(r.getStatus()))) {
                    reporterRes = r;
                    break;
                }
            }
        }

        // 2. 自动溯源该座位今日最近结束或正在滞留的前序使用人
        Reservation prevRes = reservationMapper.findLatestEndedOnSeatToday(seatId, LocalDate.now(), reporterId);

        // 3. 若同学申请一键改派同室邻近空座，在同自习室内找设施最相近的无冲突空闲座位并无缝迁移
        Seat reassignedSeat = null;
        Reservation updatedReservation = null;
        if (requestReassign && reporterRes != null) {
            List<Seat> roomSeats = seatMapper.findByRoomId(seat.getRoomId());
            Seat best = null;
            int bestScore = -1;
            for (Seat cand : roomSeats) {
                if (cand.getId().equals(seat.getId())) continue;
                if (!"AVAILABLE".equals(cand.getStatus())) continue;
                if (reservationMapper.countSeatOverlap(
                        cand.getId(), reporterRes.getReserveDate(), reporterRes.getStartTime(), reporterRes.getEndTime(), reporterRes.getId()) > 0) {
                    continue;
                }
                int score = 10;
                if (Objects.equals(cand.getHasWindow(), seat.getHasWindow())) score += 4;
                if (Objects.equals(cand.getHasPower(), seat.getHasPower())) score += 4;
                if (Objects.equals(cand.getHasLamp(), seat.getHasLamp())) score += 2;
                int dist = Math.abs(cand.getRowIdx() - seat.getRowIdx()) + Math.abs(cand.getColIdx() - seat.getColIdx());
                score -= dist;
                if (score > bestScore) {
                    bestScore = score;
                    best = cand;
                }
            }
            if (best != null) {
                Seat lockedNew = seatMapper.findByIdForUpdate(best.getId());
                if (lockedNew != null && "AVAILABLE".equals(lockedNew.getStatus())
                        && reservationMapper.countSeatOverlap(lockedNew.getId(), reporterRes.getReserveDate(),
                        reporterRes.getStartTime(), reporterRes.getEndTime(), reporterRes.getId()) == 0) {
                    seatMapper.bumpVersion(lockedNew.getId(), lockedNew.getVersion());
                    String newRemark = "原 " + seat.getSeatNo() + " 座遇桌面滞留占座，系统已自动改派至 " + lockedNew.getSeatNo() + " 座";
                    if (reservationMapper.reassignSeat(reporterRes.getId(), lockedNew.getId(), newRemark, reporterRes.getVersion()) > 0) {
                        reassignedSeat = lockedNew;
                        updatedReservation = reservationMapper.findById(reporterRes.getId());
                    }
                }
            }
        }

        SeatIncident inc = new SeatIncident();
        inc.setIncidentNo("INC" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                + UUID.randomUUID().toString().substring(0, 3).toUpperCase());
        inc.setReporterId(reporterId);
        inc.setRoomId(seat.getRoomId());
        inc.setSeatId(seat.getId());
        inc.setReporterReservationId(reporterRes != null ? reporterRes.getId() : null);
        inc.setSuspectUserId(prevRes != null ? prevRes.getUserId() : null);
        inc.setSuspectReservationId(prevRes != null ? prevRes.getId() : null);
        inc.setIncidentType(type);
        inc.setDescription(desc);
        inc.setReassignedSeatId(reassignedSeat != null ? reassignedSeat.getId() : null);
        inc.setStatus("PENDING");
        inc.setPenaltyPoints(0);
        incidentMapper.insert(inc);

        authService.recordLog(reporterId, reporterName, "REPORT_SEAT_INCIDENT", "SEAT", seat.getSeatNo(),
                "上报桌面占座工单 " + inc.getIncidentNo() + (reassignedSeat != null ? "（已自动改派至 " + reassignedSeat.getSeatNo() + "）" : ""));
        notificationService.send(reporterId, "INCIDENT",
                "桌面占座清台工单已受理 · " + inc.getIncidentNo(),
                "您上报的 " + seat.getSeatNo() + " 座占座情况已派发楼层馆员" + (reassignedSeat != null ? "，并为您自动改派至 " + reassignedSeat.getSeatNo() + " 座。" : "。"),
                "SEAT_INCIDENT", inc.getIncidentNo());
        realtimeEventService.publishAfterCommit("INCIDENT_REPORTED",
                reporterName + " 上报 " + seat.getSeatNo() + " 桌面占座" + (reassignedSeat != null ? "（已改派 " + reassignedSeat.getSeatNo() + "）" : ""),
                seat.getRoomId(), reporterId, null);

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("incident", incidentMapper.findById(inc.getId()));
        out.put("reassigned", reassignedSeat != null);
        out.put("reassignedSeatNo", reassignedSeat != null ? reassignedSeat.getSeatNo() : null);
        out.put("updatedReservation", updatedReservation);
        return out;
    }

    public List<SeatIncident> listAll(String status) {
        return incidentMapper.findAll(status, 80);
    }

    public List<SeatIncident> listMine(Long userId) {
        return incidentMapper.findByReporter(userId, 30);
    }

    /**
     * 馆员巡检清台处理：确认清台并可选追扣前序占用人信用分，或核销免责
     */
    @Transactional(rollbackFor = Exception.class)
    public SeatIncident resolveIncident(Long handlerId, String handlerName, Long incidentId,
                                        boolean confirmViolation, boolean deductCredit, Integer customPenalty, String handleNote) {
        SeatIncident inc = incidentMapper.findById(incidentId);
        if (inc == null) {
            throw new BusinessException(404, "清台巡检工单不存在");
        }
        if (!"PENDING".equals(inc.getStatus())) {
            throw new BusinessException("该工单已处理完毕");
        }

        int penalty = 0;
        if (confirmViolation && deductCredit && inc.getSuspectUserId() != null) {
            int defaultPenalty = authService.getRuleInt("hogging_penalty", 12);
            penalty = (customPenalty != null && customPenalty > 0 && customPenalty <= 30) ? customPenalty : defaultPenalty;
            creditService.adjustCredit(inc.getSuspectUserId(), inc.getSuspectReservationId(), -penalty, "HOGGING_BELONGINGS",
                    "桌面私人物品滞留/超时占座经馆员清台核实（" + inc.getRoomName() + " " + inc.getSeatNo() + "），扣除 " + penalty + " 分");
        }

        inc.setStatus(confirmViolation ? "RESOLVED" : "DISMISSED");
        inc.setPenaltyPoints(penalty);
        inc.setHandlerId(handlerId);
        inc.setHandleNote((handleNote != null && !handleNote.trim().isEmpty())
                ? handleNote.trim()
                : (confirmViolation
                    ? (penalty > 0 ? "已现场清台暂存遗留物，并追扣前序占座人 " + penalty + " 信用分" : "已完成现场清台并恢复桌面整洁")
                    : "经现场核查桌位无恶意占座，已核销归档"));
        inc.setHandledAt(LocalDateTime.now());
        incidentMapper.updateHandled(inc);

        authService.recordLog(handlerId, handlerName, "RESOLVE_SEAT_INCIDENT", "SEAT_INCIDENT", inc.getIncidentNo(),
                inc.getRoomName() + " " + inc.getSeatNo() + "：" + inc.getHandleNote());
        notificationService.send(inc.getReporterId(), "INCIDENT",
                "清台工单已处理完成 · " + inc.getIncidentNo(),
                inc.getRoomName() + " " + inc.getSeatNo() + " 座处理结果：" + inc.getHandleNote(),
                "SEAT_INCIDENT", inc.getIncidentNo());
        if (penalty > 0 && inc.getSuspectUserId() != null) {
            notificationService.send(inc.getSuspectUserId(), "INCIDENT",
                    "桌面遗留物占座信用扣分通知（-" + penalty + " 分）",
                    "馆员巡检核实您在 " + inc.getRoomName() + " " + inc.getSeatNo() + " 座存在滞留占座行为，已按规扣除 " + penalty + " 信用分。",
                    "SEAT_INCIDENT", inc.getIncidentNo());
        }
        realtimeEventService.publishAfterCommit("INCIDENT_RESOLVED",
                handlerName + " 完成 " + inc.getSeatNo() + " 清台处理" + (penalty > 0 ? "（追扣 " + penalty + " 分）" : ""),
                inc.getRoomId(), inc.getReporterId(), null);
        return incidentMapper.findById(incidentId);
    }
}
