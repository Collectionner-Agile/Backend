package pe.collectioneer.notification.domain.repository;

import pe.collectioneer.notification.domain.model.Notification;
import pe.collectioneer.shared.domain.PageResult;

import java.util.List;

public interface NotificationRepositoryPort {

    void saveAll(List<Notification> notifications);

    /** The user's notifications, newest first. */
    PageResult<Notification> page(Long userId, int page, int size);

    long unreadCount(Long userId);

    /** False when the notification does not exist or belongs to someone else. */
    boolean markRead(Long userId, Long notificationId);

    int markAllRead(Long userId);
}
