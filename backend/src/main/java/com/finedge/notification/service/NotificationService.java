package com.finedge.notification.service;

import com.finedge.common.error.ApiException;
import com.finedge.notification.domain.Notification;
import com.finedge.notification.domain.NotificationRepository;
import java.time.Clock;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reading one's own notifications. NotificationWriter creates them. */
@Service
public class NotificationService {

    private final NotificationRepository notifications;
    private final Clock clock;

    NotificationService(NotificationRepository notifications, Clock clock) {
        this.notifications = notifications;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Page<Notification> list(UUID userId, int page, int size) {
        return notifications.findByUserIdOrderByCreatedAtDescId(userId, PageRequest.of(page, size));
    }

    @Transactional(readOnly = true)
    public long countUnread(UUID userId) {
        return notifications.countByUserIdAndReadAtIsNull(userId);
    }

    @Transactional
    public Notification markRead(UUID userId, UUID notificationId) {
        Notification notification = notifications.findByIdAndUserId(notificationId, userId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "NOTIFICATION_NOT_FOUND", "Notification not found."));
        notification.markRead(clock.instant());
        return notification;
    }
}
