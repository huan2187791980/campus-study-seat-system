package com.campus.seat.mapper;

import com.campus.seat.entity.Waitlist;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface WaitlistMapper {
    Waitlist findById(@Param("id") Long id);
    List<Waitlist> findByUserId(@Param("userId") Long userId);
    List<Waitlist> findWaitingCandidates(@Param("roomId") Long roomId, @Param("reserveDate") LocalDate reserveDate);
    List<Waitlist> findExpiredOffers(@Param("now") LocalDateTime now);
    int insert(Waitlist waitlist);
    Waitlist lockById(@Param("id") Long id);
    Long lockUser(@Param("id") Long id);
    int change(@Param("w") Waitlist w, @Param("expected") String expected, @Param("next") String next);
    int expireWaiting(@Param("now") LocalDateTime now, @Param("grace") int grace);
    int overlapForUser(@Param("w") Waitlist w);
}
