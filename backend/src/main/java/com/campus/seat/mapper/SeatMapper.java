package com.campus.seat.mapper;

import com.campus.seat.entity.Seat;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface SeatMapper {
    List<Seat> findByRoomId(@Param("roomId") Long roomId);
    List<Seat> findAllAvailable();
    List<Seat> findRecommendationLayout();
    Seat findById(@Param("id") Long id);
    Seat findByIdForUpdate(@Param("id") Long id);
    Seat findByQrToken(@Param("qrToken") String qrToken);
    int insert(Seat seat);
    int update(Seat seat);
    int updateStatusWithVersion(@Param("id") Long id, @Param("status") String status, @Param("version") Integer version);
    int bumpVersion(@Param("id") Long id, @Param("version") Integer version);
}
