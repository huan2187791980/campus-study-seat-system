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
    List<Map<String, Object>> countByRoomLastDays(@Param("days") int days);
    List<Map<String, Object>> countBySourceLastDays(@Param("days") int days);
    List<Map<String, Object>> countDailyTrendLastDays(@Param("days") int days);
    List<Map<String, Object>> findHotSeatsLastDays(@Param("days") int days, @Param("limit") int limit);
    List<Map<String, Object>> findUserBehaviorStatsLastDays(@Param("days") int days);
}
