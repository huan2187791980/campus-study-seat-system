package com.campus.seat.service;

import com.campus.seat.entity.SysNotification;
import com.campus.seat.mapper.SysNotificationMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class NotificationService {
    private static final DateTimeFormatter FULL_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private final SysNotificationMapper notificationMapper;
    private final RealtimeEventService realtimeEventService;

    public NotificationService(SysNotificationMapper notificationMapper,
                               RealtimeEventService realtimeEventService) {
        this.notificationMapper = notificationMapper;
        this.realtimeEventService = realtimeEventService;
    }

    @Transactional(rollbackFor = Exception.class)
    public SysNotification send(Long userId, String category, String title, String content, String relatedType, String relatedId) {
        if (userId == null) return null;
        SysNotification n = new SysNotification();
        n.setUserId(userId);
        n.setCategory(category == null ? "SYSTEM" : category);
        n.setTitle(title);
        n.setContent(content);
        n.setRelatedType(relatedType == null ? "" : relatedType);
        n.setRelatedId(relatedId == null ? "" : relatedId);
        n.setIsRead(0);
        notificationMapper.insert(n);

        int unread = notificationMapper.countUnread(userId);
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("id", n.getId());
        payload.put("userId", userId);
        payload.put("category", n.getCategory());
        payload.put("title", n.getTitle());
        payload.put("content", n.getContent());
        payload.put("relatedType", n.getRelatedType());
        payload.put("relatedId", n.getRelatedId());
        payload.put("isRead", 0);
        payload.put("createdAt", LocalDateTime.now().format(FULL_FMT));
        payload.put("unreadCount", unread);
        realtimeEventService.pushUserNotificationAfterCommit(userId, payload);
        return n;
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean sendOnce(Long userId, String category, String title, String content, String relatedType, String relatedId) {
        if (userId == null) return false;
        if (notificationMapper.countByRelated(userId, relatedType, relatedId) > 0) {
            return false;
        }
        send(userId, category, title, content, relatedType, relatedId);
        return true;
    }

    public Map<String, Object> listMine(Long userId, int limit) {
        List<SysNotification> items = notificationMapper.findByUserId(userId, limit);
        int unread = notificationMapper.countUnread(userId);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("unreadCount", unread);
        out.put("items", items);
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public int markRead(Long userId, Long id) {
        notificationMapper.markRead(id, userId);
        return notificationMapper.countUnread(userId);
    }

    @Transactional(rollbackFor = Exception.class)
    public int markAllRead(Long userId) {
        notificationMapper.markAllRead(userId);
        return 0;
    }
}
