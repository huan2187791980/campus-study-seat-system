package com.campus.seat.mapper;

import com.campus.seat.entity.StudyRoom;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface StudyRoomMapper {
    List<StudyRoom> findAll(@Param("onlyOpen") Boolean onlyOpen);
    StudyRoom findById(@Param("id") Long id);
    StudyRoom findByRoomCode(@Param("roomCode") String roomCode);
    int insert(StudyRoom room);
    int update(StudyRoom room);
    int updateStatus(@Param("id") Long id, @Param("status") Integer status);
}
