package com.campus.seat.mapper;

import com.campus.seat.entity.CreditLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface CreditLogMapper {
    List<CreditLog> findByUserId(@Param("userId") Long userId, @Param("limit") Integer limit);
    int insert(CreditLog log);
}
