package com.campus.seat.mapper;

import com.campus.seat.entity.SysNotification;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface SysNotificationMapper {
    int insert(SysNotification notification);
    List<SysNotification> findByUserId(@Param("userId") Long userId, @Param("limit") int limit);
    int countUnread(@Param("userId") Long userId);
    int markRead(@Param("id") Long id, @Param("userId") Long userId);
    int markAllRead(@Param("userId") Long userId);
    int countByRelated(@Param("userId") Long userId, @Param("relatedType") String relatedType, @Param("relatedId") String relatedId);
}
