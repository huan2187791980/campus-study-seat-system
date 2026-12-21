package com.campus.seat.mapper;

import com.campus.seat.entity.StudyTeam;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface StudyTeamMapper {
    int insert(StudyTeam team);
    StudyTeam findByCode(@Param("teamCode") String teamCode);
    StudyTeam findByCodeForUpdate(@Param("teamCode") String teamCode);
    List<StudyTeam> findByUser(@Param("userId") Long userId);
    int updateClaimedAndStatus(@Param("id") Long id, @Param("claimedCount") int claimedCount, @Param("status") String status);
}
