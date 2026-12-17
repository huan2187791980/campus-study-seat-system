package com.campus.seat.mapper;

import com.campus.seat.entity.ViolationAppeal;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface ViolationAppealMapper {
    ViolationAppeal findById(@Param("id") Long id);
    ViolationAppeal findByReservationId(@Param("reservationId") Long reservationId);
    List<ViolationAppeal> findByUserId(@Param("userId") Long userId);
    List<ViolationAppeal> findAll(@Param("status") String status);
    int insert(ViolationAppeal appeal);
    int updateReview(ViolationAppeal appeal);
}
