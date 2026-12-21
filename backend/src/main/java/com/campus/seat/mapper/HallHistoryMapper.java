package com.campus.seat.mapper;

import com.campus.seat.entity.Reservation;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface HallHistoryMapper {
    // 日期列表与记录投影使用相同的有效签到条件，避免出现无法打开的日期。
    String VALID_VISIT = "r.status NOT IN ('CANCELLED','NO_SHOW_VIOLATION') "
            + "AND r.checkin_time BETWEEN r.reserve_date AND #{now} "
            + "AND r.checkin_time < TIMESTAMP(r.reserve_date,'21:00:00') "
            + "AND TIMESTAMP(r.reserve_date,'08:00:00') <= #{now} "
            + "AND ((r.reserve_date = DATE(#{now}) AND (r.checkout_time IS NULL OR r.checkout_time > #{now})) "
            + "OR (r.checkout_time <= #{now} AND TIMESTAMPDIFF(MINUTE,r.reserve_date,r.checkout_time) "
            + "> GREATEST(480,TIMESTAMPDIFF(MINUTE,r.reserve_date,r.checkin_time)))) ";
    String TABLES = " FROM reservation r JOIN study_room rm ON rm.id = r.room_id JOIN seat s ON s.id = r.seat_id ";

    @Select("SELECT DISTINCT r.reserve_date" + TABLES + "WHERE r.reserve_date <= DATE(#{now}) AND " + VALID_VISIT + "ORDER BY r.reserve_date DESC")
    List<LocalDate> availableDates(@Param("now") LocalDateTime now);

    @Select("SELECT rm.room_code AS roomCode, s.seat_no AS seatNo, r.seat_id AS seatId, "
            + "r.start_time AS startTime, r.end_time AS endTime, CASE WHEN " + VALID_VISIT
            + "THEN r.checkin_time END AS checkinTime, "
            + "CASE WHEN r.checkout_time <= #{now} THEN r.checkout_time END AS checkoutTime"
            + TABLES + "WHERE r.reserve_date = #{day} AND r.status <> 'CANCELLED' ORDER BY r.checkin_time,r.id")
    List<Reservation> dayRows(@Param("day") LocalDate day, @Param("now") LocalDateTime now);
}
