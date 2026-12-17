package com.campus.seat.mapper;

import com.campus.seat.entity.Notice;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface NoticeMapper {
    List<Notice> findAll(@Param("limit") Integer limit);
    int insert(Notice notice);
    int deleteById(@Param("id") Long id);
}
