package com.campus.seat.mapper;

import java.time.*;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface RoomUsageMapper {
    class Row {
        public Long roomId, seatId;
        public String roomCode, roomName, seatNo;
        public LocalTime openTime, closeTime, endTime;
        public LocalDate day;
        public LocalDateTime entered, exited;
    }

    // 以当前可用座位为基准。没有签到记录的座位也需要出现在分母中。
    @Select("SELECT rm.id roomId, rm.room_code roomCode, rm.room_name roomName, "
        + "rm.open_time openTime, rm.close_time closeTime, s.id seatId, s.seat_no seatNo, "
        + "r.reserve_date day, r.checkin_time entered, r.checkout_time exited, r.end_time endTime "
        + "FROM study_room rm JOIN seat s ON s.room_id=rm.id AND s.status='AVAILABLE' "
        + "LEFT JOIN reservation r ON r.seat_id=s.id AND r.room_id=rm.id "
        + "AND r.reserve_date>=#{start} AND r.reserve_date<#{until} "
        + "AND r.checkin_time IS NOT NULL AND r.checkout_time>r.checkin_time "
        + "AND r.status NOT IN ('CANCELLED','NO_SHOW_VIOLATION') "
        + "WHERE rm.status=1 AND rm.close_time>rm.open_time "
        + "ORDER BY rm.floor,rm.room_code,s.row_idx,s.col_idx,s.id,r.reserve_date,r.checkin_time,r.id")
    List<Row> rows(@Param("start") LocalDate start, @Param("until") LocalDate until);
}
