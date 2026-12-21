package com.campus.seat.service;

import com.campus.seat.common.BusinessException;
import com.campus.seat.common.UserContext;
import com.campus.seat.entity.Reservation;
import com.campus.seat.entity.Seat;
import com.campus.seat.entity.Feedback;
import com.campus.seat.mapper.FeedbackMapper;
import com.campus.seat.entity.StudyRoom;
import com.campus.seat.mapper.ReservationMapper;
import com.campus.seat.mapper.SeatMapper;
import com.campus.seat.mapper.StudyRoomMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;

@Service
public class RoomSeatService {
    private final StudyRoomMapper studyRoomMapper;
    private final SeatMapper seatMapper;
    private final FeedbackMapper feedbackMapper;
    private final ReservationMapper reservationMapper;
    private final AuthService authService;
    private final RealtimeEventService realtimeEventService;

    public RoomSeatService(StudyRoomMapper studyRoomMapper, FeedbackMapper feedbackMapper,
                           SeatMapper seatMapper,
                           ReservationMapper reservationMapper,
                           AuthService authService,
                           RealtimeEventService realtimeEventService) {
        this.studyRoomMapper = studyRoomMapper;
        this.seatMapper = seatMapper;
        this.feedbackMapper = feedbackMapper;
        this.reservationMapper = reservationMapper;
        this.authService = authService;
        this.realtimeEventService = realtimeEventService;
    }

    public List<Map<String, Object>> listRoomsWithRealtime(LocalDate date, LocalTime startTime, LocalTime endTime, boolean includeClosed) {
        LocalDate targetDate = date != null ? date : LocalDate.now();
        List<StudyRoom> rooms = studyRoomMapper.findAll(!includeClosed);
        List<Reservation> activeList = new ArrayList<>(reservationMapper.findActiveByDate(targetDate));
        activeList.addAll(reservationMapper.findHolds(targetDate));

        Map<Long, List<Reservation>> byRoom = new HashMap<Long, List<Reservation>>();
        for (Reservation r : activeList) {
            if (overlaps(r.getStartTime(), r.getEndTime(), startTime, endTime)) {
                byRoom.computeIfAbsent(r.getRoomId(), k -> new ArrayList<Reservation>()).add(r);
            }
        }

        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (StudyRoom room : rooms) {
            List<Seat> seats = seatMapper.findByRoomId(room.getId());
            int total = seats.size();
            int maintenance = 0;
            for (Seat s : seats) {
                if (!"AVAILABLE".equals(s.getStatus())) {
                    maintenance++;
                }
            }
            Set<Long> occupiedSeatIds = new HashSet<Long>();
            int inUse = 0;
            int tempLeave = 0;
            int pending = 0;
            for (Reservation r : byRoom.getOrDefault(room.getId(), Collections.<Reservation>emptyList())) {
                if (occupiedSeatIds.add(r.getSeatId())) {
                    if ("IN_USE".equals(r.getStatus())) inUse++;
                    else if ("TEMP_LEAVE".equals(r.getStatus())) tempLeave++;
                    else if ("PENDING_CHECKIN".equals(r.getStatus())) pending++;
                }
            }
            int available = Math.max(0, total - maintenance - occupiedSeatIds.size());
            double occupancyRate = (total - maintenance) > 0
                    ? Math.round((occupiedSeatIds.size() * 1000.0) / (total - maintenance)) / 10.0 : 0.0;

            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("id", room.getId());
            item.put("roomCode", room.getRoomCode());
            item.put("roomName", room.getRoomName());
            item.put("building", room.getBuilding());
            item.put("floor", room.getFloor());
            item.put("roomType", room.getRoomType());
            item.put("openTime", room.getOpenTime().toString().substring(0, 5));
            item.put("closeTime", room.getCloseTime().toString().substring(0, 5));
            item.put("gridRows", room.getGridRows());
            item.put("gridCols", room.getGridCols());
            item.put("capacity", total);
            item.put("availableCount", available);
            item.put("occupiedCount", occupiedSeatIds.size());
            item.put("inUseCount", inUse);
            item.put("tempLeaveCount", tempLeave);
            item.put("pendingCount", pending);
            item.put("maintenanceCount", maintenance);
            item.put("occupancyRate", occupancyRate);
            item.put("description", room.getDescription());
            item.put("status", room.getStatus());
            out.add(item);
        }
        return out;
    }

    public Map<String, Object> getRoomSeatMap(Long roomId, LocalDate date, LocalTime startTime, LocalTime endTime, Long currentUserId) {
        StudyRoom room = studyRoomMapper.findById(roomId);
        if (room == null) {
            throw new BusinessException(404, "自习室不存在");
        }
        LocalDate targetDate = date != null ? date : LocalDate.now();
        List<Seat> seats = seatMapper.findByRoomId(roomId);
        Map<String,String> repairs=new HashMap<>();
        for (Feedback fb:feedbackMapper.repairStates(roomId)) repairs.put(fb.getSeatNo(),fb.getStatus());
        List<Reservation> dayActive = new ArrayList<>(reservationMapper.findActiveByRoomAndDate(roomId, targetDate));
        for (Reservation hold : reservationMapper.findHolds(targetDate)) {
            if (roomId.equals(hold.getRoomId())) dayActive.add(hold);
        }
        Map<Long, Integer> heatMap = new HashMap<Long, Integer>();
        int maxHeat = 1;
        for (Map<String, Object> hr : reservationMapper.findSeatHeatByRoom(roomId, 30)) {
            Long sid = ((Number) hr.get("seatId")).longValue();
            int cnt = ((Number) hr.get("cnt")).intValue();
            heatMap.put(sid, cnt);
            if (cnt > maxHeat) maxHeat = cnt;
        }

        Map<Long, List<Reservation>> seatResMap = new HashMap<Long, List<Reservation>>();
        for (Reservation r : dayActive) {
            seatResMap.computeIfAbsent(r.getSeatId(), k -> new ArrayList<Reservation>()).add(r);
        }

        List<Map<String, Object>> seatItems = new ArrayList<Map<String, Object>>();
        int availableCount = 0;
        int occupiedCount = 0;
        int maintenanceCount = 0;

        for (Seat s : seats) {
            List<Reservation> allForSeat = seatResMap.getOrDefault(s.getId(), Collections.<Reservation>emptyList());
            Reservation overlapping = null;
            for (Reservation r : allForSeat) {
                if (overlaps(r.getStartTime(), r.getEndTime(), startTime, endTime)) {
                    overlapping = r;
                    break;
                }
            }

            String displayState;
            if (!"AVAILABLE".equals(s.getStatus())) {
                displayState = "MAINTENANCE";
                maintenanceCount++;
            } else if (overlapping != null) {
                occupiedCount++;
                if (currentUserId != null && currentUserId.equals(overlapping.getUserId())) {
                    displayState = "MY_SEAT";
                } else {
                    displayState = overlapping.getStatus();
                }
            } else {
                displayState = "AVAILABLE";
                availableCount++;
            }

            List<Map<String, Object>> timeline = new ArrayList<Map<String, Object>>();
            for (Reservation r : allForSeat) {
                Map<String, Object> slot = new LinkedHashMap<String, Object>();
                slot.put("reservationId", r.getId());
                slot.put("startTime", r.getStartTime().toString().substring(0, 5));
                slot.put("endTime", r.getEndTime().toString().substring(0, 5));
                slot.put("status", r.getStatus());
                slot.put("mine", currentUserId != null && currentUserId.equals(r.getUserId()));
                timeline.add(slot);
            }

            Map<String, Object> sm = new LinkedHashMap<String, Object>();
            sm.put("id", s.getId());
            sm.put("roomId", s.getRoomId());
            sm.put("seatNo", s.getSeatNo());
            sm.put("rowIdx", s.getRowIdx());
            sm.put("colIdx", s.getColIdx());
            sm.put("hasWindow", s.getHasWindow() == 1);
            sm.put("hasPower", s.getHasPower() == 1);
            sm.put("hasLamp", s.getHasLamp() == 1);
            sm.put("zoneLabel", s.getZoneLabel());
            sm.put("qrToken", s.getQrToken());
            sm.put("deviceStatus", s.getStatus());
            sm.put("repairStatus", repairs.get(s.getSeatNo()));
            sm.put("displayState", displayState);
            int heatCnt = heatMap.getOrDefault(s.getId(), 0);
            sm.put("heatCount", heatCnt);
            sm.put("heatRatio", Math.round((heatCnt * 100.0) / maxHeat));
            sm.put("version", s.getVersion());
            sm.put("daySlots", timeline);
            if (overlapping != null) {
                sm.put("currentSlot", overlapping.getStartTime().toString().substring(0, 5)
                        + "-" + overlapping.getEndTime().toString().substring(0, 5));
                sm.put("currentReservationId", overlapping.getId());
            }
            seatItems.add(sm);
        }

        Map<String, Object> res = new LinkedHashMap<String, Object>();
        res.put("room", room);
        res.put("date", targetDate.toString());
        res.put("startTime", startTime != null ? startTime.toString().substring(0, 5) : null);
        res.put("endTime", endTime != null ? endTime.toString().substring(0, 5) : null);
        res.put("availableCount", availableCount);
        res.put("occupiedCount", occupiedCount);
        res.put("maintenanceCount", maintenanceCount);
        res.put("seats", seatItems);
        return res;
    }

    public Map<String, Object> getSeatDetail(Long seatId, LocalDate date) {
        Seat seat = seatMapper.findById(seatId);
        if (seat == null) {
            throw new BusinessException(404, "座位不存在");
        }
        StudyRoom room = studyRoomMapper.findById(seat.getRoomId());
        LocalDate targetDate = date != null ? date : LocalDate.now();
        List<Reservation> slots = new ArrayList<>(reservationMapper.findActiveBySeatAndDate(seatId, targetDate));
        for (Reservation hold : reservationMapper.findHolds(targetDate)) {
            if (seatId.equals(hold.getSeatId())) slots.add(hold);
        }

        List<Map<String, Object>> occupied = new ArrayList<Map<String, Object>>();
        for (Reservation r : slots) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("startTime", r.getStartTime().toString().substring(0, 5));
            item.put("endTime", r.getEndTime().toString().substring(0, 5));
            item.put("status", r.getStatus());
            occupied.add(item);
        }

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("seat", seat);
        out.put("room", room);
        out.put("date", targetDate.toString());
        out.put("occupiedSlots", occupied);
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public Seat updateSeatStatus(Long seatId, String status) {
        if (!"AVAILABLE".equals(status) && !"MAINTENANCE".equals(status)) {
            throw new BusinessException("无效的座位状态");
        }
        Seat seat = seatMapper.findByIdForUpdate(seatId);
        if (seat == null) {
            throw new BusinessException(404, "座位不存在");
        }
        if (status.equals(seat.getStatus())) return seat;
        if ("MAINTENANCE".equals(status) && feedbackMapper.commitments(seatId)>0) {
            throw new BusinessException(409, "该座位有有效预约或候补保留，暂不能封座");
        }
        if ("AVAILABLE".equals(status) && feedbackMapper.openRepairs(seatId)>0) {
            throw new BusinessException(409, "此座仍有未办结报修，请先完成核查");
        }
        int updated = seatMapper.updateStatusWithVersion(seatId, status, seat.getVersion());
        if (updated == 0) {
            throw new BusinessException("座位状态已被其他操作更新，请刷新后重试");
        }
        UserContext.CurrentUser op = UserContext.require();
        authService.recordLog(op.getId(), op.getRealName(),
                "MAINTENANCE".equals(status) ? "MAINTENANCE_SEAT" : "ENABLE_SEAT",
                "SEAT", String.valueOf(seatId),
                ("MAINTENANCE".equals(status) ? "临时封座：" : "恢复开放：") + seat.getSeatNo());
        realtimeEventService.publishAfterCommit("SEAT_STATUS_CHANGED",
                op.getRealName() + ("MAINTENANCE".equals(status) ? " 封座检修 " : " 恢复开放 ") + seat.getSeatNo(),
                seat.getRoomId(), null, null);
        return seatMapper.findById(seatId);
    }

    @Transactional(rollbackFor = Exception.class)
    public Seat updateSeatFacilities(Long seatId, Boolean hasWindow, Boolean hasPower, Boolean hasLamp, String zoneLabel) {
        Seat seat = seatMapper.findByIdForUpdate(seatId);
        if (seat == null) {
            throw new BusinessException(404, "座位不存在");
        }
        if (hasWindow != null) seat.setHasWindow(hasWindow ? 1 : 0);
        if (hasPower != null) seat.setHasPower(hasPower ? 1 : 0);
        if (hasLamp != null) seat.setHasLamp(hasLamp ? 1 : 0);
        if (zoneLabel != null && !zoneLabel.trim().isEmpty()) seat.setZoneLabel(zoneLabel.trim());
        seatMapper.update(seat);
        UserContext.CurrentUser op = UserContext.require();
        authService.recordLog(op.getId(), op.getRealName(), "UPDATE_SEAT_FACILITY", "SEAT", String.valueOf(seatId),
                "更新 " + seat.getSeatNo() + " 设施（窗=" + seat.getHasWindow() + ",电=" + seat.getHasPower() + ",灯=" + seat.getHasLamp() + "）");
        realtimeEventService.publishAfterCommit("SEAT_FACILITY_UPDATED",
                op.getRealName() + " 更新了 " + seat.getSeatNo() + " 桌位设施配置",
                seat.getRoomId(), null, null);
        return seatMapper.findById(seatId);
    }

    @Transactional(rollbackFor = Exception.class)
    public StudyRoom saveOrUpdateRoom(StudyRoom room) {
        UserContext.CurrentUser op = UserContext.require();
        if (room.getId() == null) {
            if (studyRoomMapper.findByRoomCode(room.getRoomCode()) != null) {
                throw new BusinessException("自习室编号已存在");
            }
            if (room.getGridRows() == null) room.setGridRows(4);
            if (room.getGridCols() == null) room.setGridCols(4);
            if (room.getCapacity() == null) room.setCapacity(room.getGridRows() * room.getGridCols());
            if (room.getStatus() == null) room.setStatus(1);
            studyRoomMapper.insert(room);
            char[] letters = {'A', 'B', 'C', 'D', 'E', 'F'};
            for (int r = 1; r <= room.getGridRows(); r++) {
                for (int c = 1; c <= room.getGridCols(); c++) {
                    Seat s = new Seat();
                    s.setRoomId(room.getId());
                    String code = String.format("%c%02d", letters[(r - 1) % letters.length], c);
                    s.setSeatNo(code);
                    s.setRowIdx(r);
                    s.setColIdx(c);
                    s.setHasWindow(c == 1 ? 1 : 0);
                    s.setHasPower("POWER".equals(room.getRoomType()) || c == 1 ? 1 : 0);
                    s.setHasLamp(1);
                    s.setZoneLabel(c == 1 ? "靠窗观景区" : "标准阅览区");
                    s.setQrToken("QR-" + room.getRoomCode() + "-" + code);
                    s.setStatus("AVAILABLE");
                    seatMapper.insert(s);
                }
            }
            authService.recordLog(op.getId(), op.getRealName(), "CREATE_ROOM", "STUDY_ROOM", String.valueOf(room.getId()), "新增自习室 " + room.getRoomName());
            return room;
        } else {
            studyRoomMapper.update(room);
            authService.recordLog(op.getId(), op.getRealName(), "UPDATE_ROOM", "STUDY_ROOM", String.valueOf(room.getId()), "更新自习室 " + room.getRoomName());
            return studyRoomMapper.findById(room.getId());
        }
    }

    private boolean overlaps(LocalTime rStart, LocalTime rEnd, LocalTime qStart, LocalTime qEnd) {
        if (qStart == null || qEnd == null) {
            return true;
        }
        return rStart.isBefore(qEnd) && rEnd.isAfter(qStart);
    }
}
