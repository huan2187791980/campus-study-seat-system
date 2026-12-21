package com.campus.seat.service;

import com.campus.seat.common.BusinessException;
import com.campus.seat.entity.Reservation;
import com.campus.seat.entity.Seat;
import com.campus.seat.entity.StudyRoom;
import com.campus.seat.entity.StudyTeam;
import com.campus.seat.entity.User;
import com.campus.seat.mapper.ReservationMapper;
import com.campus.seat.mapper.SeatMapper;
import com.campus.seat.mapper.StudyRoomMapper;
import com.campus.seat.mapper.StudyTeamMapper;
import com.campus.seat.mapper.UserMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class StudyTeamService {
    private static final String CODE_CHARS = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final SecureRandom RNG = new SecureRandom();

    private final StudyTeamMapper studyTeamMapper;
    private final StudyRoomMapper studyRoomMapper;
    private final SeatMapper seatMapper;
    private final ReservationMapper reservationMapper;
    private final UserMapper userMapper;
    private final AuthService authService;
    private final NotificationService notificationService;
    private final RealtimeEventService realtimeEventService;

    public StudyTeamService(StudyTeamMapper studyTeamMapper,
                            StudyRoomMapper studyRoomMapper,
                            SeatMapper seatMapper,
                            ReservationMapper reservationMapper,
                            UserMapper userMapper,
                            AuthService authService,
                            NotificationService notificationService,
                            RealtimeEventService realtimeEventService) {
        this.studyTeamMapper = studyTeamMapper;
        this.studyRoomMapper = studyRoomMapper;
        this.seatMapper = seatMapper;
        this.reservationMapper = reservationMapper;
        this.userMapper = userMapper;
        this.authService = authService;
        this.notificationService = notificationService;
        this.realtimeEventService = realtimeEventService;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createTeam(Long leaderId, Long roomId, LocalDate reserveDate,
                                          LocalTime startTime, LocalTime endTime, int memberLimit) {
        if (memberLimit < 2 || memberLimit > 4) {
            throw new BusinessException("小组连座组队人数须为 2 至 4 人");
        }
        if (reserveDate == null || startTime == null || endTime == null || !startTime.isBefore(endTime)) {
            throw new BusinessException("请填写有效的预约日期与时段");
        }
        if (Duration.between(startTime, endTime).toMinutes() < 30) {
            throw new BusinessException("小组研讨预约时长至少 30 分钟");
        }
        if (reserveDate.isBefore(LocalDate.now())) {
            throw new BusinessException("不能预约历史日期");
        }
        if (reserveDate.equals(LocalDate.now()) && endTime.isBefore(LocalTime.now().plusMinutes(15))) {
            throw new BusinessException("所选时段已过期，请选择当前或稍后的时段");
        }

        StudyRoom room = roomId != null ? studyRoomMapper.findById(roomId) : studyRoomMapper.findByRoomCode("201");
        if (room == null) {
            throw new BusinessException(404, "目标研讨自习室不存在");
        }
        if (!"DISCUSSION".equals(room.getRoomType())) {
            throw new BusinessException("小组连座组队仅面向协作研讨区（如 201 协作研讨室）开放");
        }
        if (startTime.isBefore(room.getOpenTime()) || endTime.isAfter(room.getCloseTime())) {
            throw new BusinessException("所选时段超出研讨室开放时间");
        }

        User leader = userMapper.findById(leaderId);
        if (leader == null || (leader.getStatus() != null && leader.getStatus() == 0)) {
            throw new BusinessException(403, "当前账号不可发起组队");
        }
        if (reservationMapper.countUserOverlap(leaderId, reserveDate, startTime, endTime, null) > 0) {
            throw new BusinessException("您在该时段已有其他预约，请调整时段后再发起组队");
        }

        List<Seat> roomSeats = seatMapper.findByRoomId(room.getId());
        Map<Integer, List<Seat>> byRow = new TreeMap<Integer, List<Seat>>();
        for (Seat s : roomSeats) {
            byRow.computeIfAbsent(s.getRowIdx(), k -> new ArrayList<Seat>()).add(s);
        }

        List<Seat> block = null;
        for (List<Seat> rowSeats : byRow.values()) {
            rowSeats.sort(Comparator.comparingInt(Seat::getColIdx));
            List<Seat> run = new ArrayList<Seat>();
            int prevCol = -99;
            for (Seat s : rowSeats) {
                boolean free = "AVAILABLE".equals(s.getStatus())
                        && reservationMapper.countSeatOverlap(s.getId(), reserveDate, startTime, endTime, null) == 0;
                if (free && (run.isEmpty() || s.getColIdx() == prevCol + 1)) {
                    run.add(s);
                    prevCol = s.getColIdx();
                    if (run.size() == memberLimit) {
                        block = new ArrayList<Seat>(run);
                        break;
                    }
                } else if (free) {
                    run.clear();
                    run.add(s);
                    prevCol = s.getColIdx();
                } else {
                    run.clear();
                    prevCol = -99;
                }
            }
            if (block != null) break;
        }

        if (block == null) {
            throw new BusinessException(409, room.getRoomName() + " 在该时段暂无 " + memberLimit + " 个物理相邻连座，请调整人数或时段");
        }

        block.sort(Comparator.comparingLong(Seat::getId));
        List<String> idParts = new ArrayList<String>();
        List<String> noParts = new ArrayList<String>();
        for (Seat s : block) {
            Seat locked = seatMapper.findByIdForUpdate(s.getId());
            if (locked == null || !"AVAILABLE".equals(locked.getStatus())
                    || reservationMapper.countSeatOverlap(locked.getId(), reserveDate, startTime, endTime, null) > 0) {
                throw new BusinessException(409, "连座并发争抢冲突，请重试");
            }
            seatMapper.bumpVersion(locked.getId(), locked.getVersion());
            idParts.add(String.valueOf(locked.getId()));
            noParts.add(locked.getSeatNo());
        }

        String teamCode = generateUniqueCode();
        StudyTeam team = new StudyTeam();
        team.setTeamCode(teamCode);
        team.setLeaderId(leaderId);
        team.setRoomId(room.getId());
        team.setReserveDate(reserveDate);
        team.setStartTime(startTime);
        team.setEndTime(endTime);
        team.setMemberLimit(memberLimit);
        team.setSeatIds(String.join(",", idParts));
        team.setSeatNos(String.join(",", noParts));
        team.setClaimedCount(1);
        team.setStatus("OPEN");
        studyTeamMapper.insert(team);

        Seat leaderSeat = block.get(0);
        Reservation leaderRes = insertTeamReservation(leaderId, room.getId(), leaderSeat.getId(),
                reserveDate, startTime, endTime, teamCode,
                "小组连座组队（队长 · 队码 " + teamCode + " · 连座 " + team.getSeatNos() + "）");

        authService.recordLog(leaderId, leader.getRealName(), "CREATE_TEAM", "STUDY_TEAM", teamCode,
                room.getRoomName() + " " + memberLimit + "人连座 " + team.getSeatNos());
        notificationService.send(leaderId, "TEAM",
                "小组连座组队已创建 · 队码 " + teamCode,
                "已锁定 " + room.getRoomName() + " 连座 " + team.getSeatNos() + "，请将 6 位组队码分享给队友认领各自座位。",
                "STUDY_TEAM", teamCode);
        realtimeEventService.publishAfterCommit("TEAM_CREATED",
                leader.getRealName() + " 在 " + room.getRoomCode() + " 室发起 " + memberLimit + " 人连座组队（" + team.getSeatNos() + "）",
                room.getId(), leaderId, null);

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("team", studyTeamMapper.findByCode(teamCode));
        out.put("leaderReservation", leaderRes);
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> joinTeam(Long userId, String rawCode) {
        if (rawCode == null || rawCode.trim().isEmpty()) {
            throw new BusinessException("请输入 6 位组队码");
        }
        String code = rawCode.trim().toUpperCase();
        StudyTeam lockedTeam = studyTeamMapper.findByCodeForUpdate(code);
        if (lockedTeam == null) {
            throw new BusinessException(404, "未找到组队码 " + code + "，请核对后重试");
        }
        if ("CANCELLED".equals(lockedTeam.getStatus())) {
            throw new BusinessException("该小组连座预约已解散");
        }
        if ("FULL".equals(lockedTeam.getStatus()) || lockedTeam.getClaimedCount() >= lockedTeam.getMemberLimit()) {
            throw new BusinessException("该组队人数已满，所有连座已被认领");
        }

        User member = userMapper.findById(userId);
        if (member == null || (member.getStatus() != null && member.getStatus() == 0)) {
            throw new BusinessException(403, "当前账号不可加入组队");
        }

        List<Reservation> existing = reservationMapper.findByTeamCode(code);
        Set<Long> claimedSeatIds = new HashSet<Long>();
        for (Reservation r : existing) {
            if (userId.equals(r.getUserId())) {
                throw new BusinessException("您已在该小组中，无需重复认领座位（您的座位：" + r.getSeatNo() + "）");
            }
            claimedSeatIds.add(r.getSeatId());
        }

        if (reservationMapper.countUserOverlap(userId, lockedTeam.getReserveDate(), lockedTeam.getStartTime(), lockedTeam.getEndTime(), null) > 0) {
            throw new BusinessException("您在该时段已有其他预约，无法加入此连座小组");
        }

        String[] seatIdArr = lockedTeam.getSeatIds().split(",");
        Seat assignedSeat = null;
        for (String sidStr : seatIdArr) {
            Long sid = Long.parseLong(sidStr.trim());
            if (claimedSeatIds.contains(sid)) continue;
            Seat lockedSeat = seatMapper.findByIdForUpdate(sid);
            if (lockedSeat != null && "AVAILABLE".equals(lockedSeat.getStatus())
                    && reservationMapper.countSeatOverlap(sid, lockedTeam.getReserveDate(),
                    lockedTeam.getStartTime(), lockedTeam.getEndTime(), null) == 0) {
                seatMapper.bumpVersion(lockedSeat.getId(), lockedSeat.getVersion());
                assignedSeat = lockedSeat;
                break;
            }
        }
        if (assignedSeat == null) {
            throw new BusinessException(409, "小组预留连座已无可用余位，请联系队长重新发起");
        }

        Reservation memberRes = insertTeamReservation(userId, lockedTeam.getRoomId(), assignedSeat.getId(),
                lockedTeam.getReserveDate(), lockedTeam.getStartTime(), lockedTeam.getEndTime(), code,
                "小组连座组队（队码 " + code + " · 认领 " + assignedSeat.getSeatNo() + " 座）");

        int nextClaimed = lockedTeam.getClaimedCount() + 1;
        String nextStatus = nextClaimed >= lockedTeam.getMemberLimit() ? "FULL" : "OPEN";
        studyTeamMapper.updateClaimedAndStatus(lockedTeam.getId(), nextClaimed, nextStatus);

        StudyRoom room = studyRoomMapper.findById(lockedTeam.getRoomId());
        authService.recordLog(userId, member.getRealName(), "JOIN_TEAM", "STUDY_TEAM", code,
                "加入组队 " + code + "，认领 " + room.getRoomCode() + " 室 " + assignedSeat.getSeatNo());
        notificationService.send(lockedTeam.getLeaderId(), "TEAM",
                "队友已加入连座小组 · " + code,
                member.getRealName() + " 已认领 " + room.getRoomName() + " " + assignedSeat.getSeatNo()
                        + " 座（当前 " + nextClaimed + "/" + lockedTeam.getMemberLimit() + " 人）。",
                "STUDY_TEAM", code);
        notificationService.send(userId, "TEAM",
                "已成功认领小组连座 · " + assignedSeat.getSeatNo(),
                "您已加入 " + room.getRoomName() + " 组队 " + code + "，分配座位 " + assignedSeat.getSeatNo()
                        + "，请在开场前后 10 分钟内扫桌贴码签到。",
                "STUDY_TEAM", code);
        realtimeEventService.publishAfterCommit("TEAM_JOINED",
                member.getRealName() + " 加入组队 " + code + "，锁定 " + room.getRoomCode() + "-" + assignedSeat.getSeatNo(),
                room.getId(), userId, null);

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("team", studyTeamMapper.findByCode(code));
        out.put("reservation", memberRes);
        return out;
    }

    public List<Map<String, Object>> listMyTeams(Long userId) {
        List<StudyTeam> teams = studyTeamMapper.findByUser(userId);
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (StudyTeam t : teams) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("team", t);
            row.put("members", reservationMapper.findByTeamCode(t.getTeamCode()));
            out.add(row);
        }
        return out;
    }

    private Reservation insertTeamReservation(Long userId, Long roomId, Long seatId, LocalDate date,
                                              LocalTime startTime, LocalTime endTime, String teamCode, String remark) {
        int timeout = authService.getRuleInt("checkin_timeout_minutes", 10);
        LocalDateTime startDt = LocalDateTime.of(date, startTime);
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime base = startDt.isBefore(now) ? now : startDt;

        Reservation r = new Reservation();
        r.setReservationNo("RSV" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                + UUID.randomUUID().toString().substring(0, 4).toUpperCase());
        r.setUserId(userId);
        r.setRoomId(roomId);
        r.setSeatId(seatId);
        r.setReserveDate(date);
        r.setStartTime(startTime);
        r.setEndTime(endTime);
        r.setStatus("PENDING_CHECKIN");
        r.setSource("TEAM");
        r.setCheckinDeadline(base.plusMinutes(timeout));
        r.setExtendCount(0);
        r.setTeamCode(teamCode);
        r.setRemark(remark);
        reservationMapper.insert(r);
        return reservationMapper.findById(r.getId());
    }

    private String generateUniqueCode() {
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder sb = new StringBuilder(6);
            for (int i = 0; i < 6; i++) {
                sb.append(CODE_CHARS.charAt(RNG.nextInt(CODE_CHARS.length())));
            }
            String code = sb.toString();
            if (studyTeamMapper.findByCode(code) == null) {
                return code;
            }
        }
        return UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }
}
