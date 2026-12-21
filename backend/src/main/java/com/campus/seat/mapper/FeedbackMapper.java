package com.campus.seat.mapper;

import com.campus.seat.entity.Feedback;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface FeedbackMapper {
    void ensureTableExists();
    int countAll();
    Feedback lockTicket(@Param("id") Long id);
    Long lockSeat(@Param("roomId") Long roomId, @Param("seatNo") String seatNo);
    int countDuplicate(Feedback feedback);
    int commitments(@Param("seatId") Long seatId);
    int openRepairs(@Param("seatId") Long seatId);
    List<Feedback> repairStates(@Param("roomId") Long roomId);
    int insert(Feedback feedback);
    Feedback findById(@Param("id") Long id);
    List<Feedback> findByUser(@Param("userId") Long userId);
    List<Feedback> findAll(@Param("status") String status);
    int updateReply(@Param("id") Long id,
                    @Param("status") String status,
                    @Param("adminReply") String adminReply,
                    @Param("handlerId") Long handlerId,
                    @Param("handledAt") LocalDateTime handledAt);
}
