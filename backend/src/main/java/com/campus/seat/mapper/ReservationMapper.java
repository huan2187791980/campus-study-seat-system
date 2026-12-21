package com.campus.seat.mapper;

import com.campus.seat.entity.Reservation;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface ReservationMapper {
    Reservation findById(@Param("id") Long id);
    Reservation findByIdForUpdate(@Param("id") Long id);
    List<Reservation> findActiveByRoomAndDate(@Param("roomId") Long roomId, @Param("reserveDate") LocalDate reserveDate);
    List<Reservation> findActiveBySeatAndDate(@Param("seatId") Long seatId, @Param("reserveDate") LocalDate reserveDate);
    List<Reservation> findHolds(@Param("date") LocalDate date);
    List<Reservation> findActiveByDate(@Param("reserveDate") LocalDate reserveDate);
    int countSeatOverlap(@Param("seatId") Long seatId,
                         @Param("reserveDate") LocalDate reserveDate,
                         @Param("startTime") LocalTime startTime,
                         @Param("endTime") LocalTime endTime,
                         @Param("excludeId") Long excludeId);
    int countUserOverlap(@Param("userId") Long userId,
                         @Param("reserveDate") LocalDate reserveDate,
                         @Param("startTime") LocalTime startTime,
                         @Param("endTime") LocalTime endTime,
                         @Param("excludeId") Long excludeId);
    Integer sumUserReservedMinutesOnDate(@Param("userId") Long userId, @Param("reserveDate") LocalDate reserveDate);
    List<Reservation> findByUser(@Param("userId") Long userId, @Param("status") String status, @Param("limit") Integer limit);
    List<Reservation> findRecentHistoryByUser(@Param("userId") Long userId, @Param("days") int days);
    List<Reservation> findRecentAll(@Param("days") int days);
    List<Reservation> findExpiredPendingCheckin(@Param("now") LocalDateTime now);
    List<Reservation> findExpiredTempLeave(@Param("now") LocalDateTime now);
    List<Reservation> findOverdueInUse(@Param("today") LocalDate today, @Param("nowTime") LocalTime nowTime);
    int insert(Reservation reservation);
    int updateStatusAndTimes(Reservation reservation);
    int extendReservation(@Param("id") Long id, @Param("newEndTime") LocalTime newEndTime, @Param("version") Integer version);
    int reassignSeat(@Param("id") Long id, @Param("newSeatId") Long newSeatId, @Param("remark") String remark, @Param("version") Integer version);
    Reservation findLatestEndedOnSeatToday(@Param("seatId") Long seatId, @Param("today") LocalDate today, @Param("excludeUserId") Long excludeUserId);
    List<Reservation> findAllActiveLive(@Param("today") LocalDate today, @Param("roomId") Long roomId, @Param("status") String status);
    Map<String, Object> countTodayPulse(@Param("today") LocalDate today);
    List<Map<String, Object>> countByRoomLastDays(@Param("days") int days);
    List<Map<String, Object>> countBySourceLastDays(@Param("days") int days);
    List<Map<String, Object>> countDailyTrendLastDays(@Param("days") int days);
    List<Map<String, Object>> findHotSeatsLastDays(@Param("days") int days, @Param("limit") int limit);
    List<Map<String, Object>> findUserBehaviorStatsLastDays(@Param("days") int days);
    List<Reservation> findByTeamCode(@Param("teamCode") String teamCode);
    List<Map<String, Object>> findSeatHeatByRoom(@Param("roomId") Long roomId, @Param("days") int days);
    List<Map<String, Object>> findUserDailyStudyHeatmap(@Param("userId") Long userId, @Param("days") int days);
    List<Reservation> findStartingSoonPending(@Param("today") LocalDate today, @Param("fromTime") LocalTime fromTime, @Param("toTime") LocalTime toTime);
    List<Reservation> findEndingSoonInUse(@Param("today") LocalDate today, @Param("fromTime") LocalTime fromTime, @Param("toTime") LocalTime toTime);
}
