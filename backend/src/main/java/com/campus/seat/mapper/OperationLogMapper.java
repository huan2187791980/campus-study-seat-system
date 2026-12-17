package com.campus.seat.mapper;

import com.campus.seat.entity.OperationLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface OperationLogMapper {
    List<OperationLog> findRecent(@Param("limit") Integer limit);
    int insert(OperationLog log);
}
