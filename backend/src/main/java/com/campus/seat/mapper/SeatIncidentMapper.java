package com.campus.seat.mapper;

import com.campus.seat.entity.SeatIncident;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface SeatIncidentMapper {
    SeatIncident findById(@Param("id") Long id);
    List<SeatIncident> findAll(@Param("status") String status, @Param("limit") Integer limit);
    List<SeatIncident> findByReporter(@Param("reporterId") Long reporterId, @Param("limit") Integer limit);
    int countPending();
    int insert(SeatIncident incident);
    int updateHandled(SeatIncident incident);
}
