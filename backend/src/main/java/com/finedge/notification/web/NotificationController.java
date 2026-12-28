package com.finedge.notification.web;

import com.finedge.common.web.CurrentUser;
import com.finedge.common.web.PageResponse;
import com.finedge.notification.domain.Notification;
import com.finedge.notification.domain.NotificationType;
import com.finedge.notification.service.NotificationService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Every logged-in user has a list, and only ever sees their own. */
@RestController
@RequestMapping("/api/v1/notifications")
@PreAuthorize("isAuthenticated()")
class NotificationController {

    record NotificationResponse(UUID id, NotificationType type, String title, String message, Instant createdAt,
                                Instant readAt) {

        static NotificationResponse from(Notification notification) {
            return new NotificationResponse(notification.getId(), notification.getType(), notification.getTitle(),
                    notification.getMessage(), notification.getCreatedAt(), notification.getReadAt());
        }
    }

    record UnreadCount(long unread) {
    }

    private final NotificationService notificationService;

    NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    PageResponse<NotificationResponse> list(@RequestParam(defaultValue = "0") @Min(0) int page,
                                            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
                                            Authentication authentication) {
        return PageResponse.from(notificationService.list(CurrentUser.id(authentication), page, size)
                .map(NotificationResponse::from));
    }

    @GetMapping("/unread-count")
    UnreadCount unread(Authentication authentication) {
        return new UnreadCount(notificationService.countUnread(CurrentUser.id(authentication)));
    }

    @PostMapping("/{id}/read")
    NotificationResponse markRead(@PathVariable UUID id, Authentication authentication) {
        return NotificationResponse.from(notificationService.markRead(CurrentUser.id(authentication), id));
    }
}
