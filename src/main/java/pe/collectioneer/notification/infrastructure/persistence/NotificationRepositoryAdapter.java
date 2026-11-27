package pe.collectioneer.notification.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.notification.domain.model.Notification;
import pe.collectioneer.notification.domain.repository.NotificationRepositoryPort;
import pe.collectioneer.shared.domain.PageResult;

import java.time.Instant;
import java.util.List;

@Component
public class NotificationRepositoryAdapter implements NotificationRepositoryPort {

    @PersistenceContext
    private EntityManager entityManager;

    /**
     * Its own transaction: a failure here must not affect anything else. Do not call it from an
     * after-commit callback: the finished transaction still holds its connection there, so this
     * would need a second one from the pool.
     */
    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void saveAll(List<Notification> notifications) {
        for (Notification n : notifications) {
            entityManager.persist(new NotificationJpaEntity(n.userId(), n.type(), n.title(), n.body(), n.targetType(),
                    n.targetId(), n.createdAt()));
        }
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<Notification> page(Long userId, int page, int size) {
        List<NotificationJpaEntity> rows = entityManager.createQuery(
                        "SELECT n FROM NotificationJpaEntity n WHERE n.userId = :user ORDER BY n.createdAt DESC, n.id DESC",
                        NotificationJpaEntity.class)
                .setParameter("user", userId)
                .setFirstResult(page * size)
                .setMaxResults(size + 1)
                .getResultList();
        List<Notification> items = rows.stream().limit(size).map(e -> new Notification(e.getId(), e.getUserId(), e.getType(),
                e.getTitle(), e.getBody(), e.getTargetType(), e.getTargetId(), e.getCreatedAt(), e.getReadAt())).toList();
        return new PageResult<>(items, page, size, rows.size() > size);
    }

    @Override
    @Transactional(readOnly = true)
    public long unreadCount(Long userId) {
        return entityManager.createQuery("SELECT COUNT(n) FROM NotificationJpaEntity n WHERE n.userId = :user AND n.readAt IS NULL",
                Long.class).setParameter("user", userId).getSingleResult();
    }

    @Override
    @Transactional
    public boolean markRead(Long userId, Long notificationId) {
        // The owner check is in the WHERE clause: someone else's id simply matches nothing.
        int updated = entityManager.createQuery("UPDATE NotificationJpaEntity n SET n.readAt = :now "
                        + "WHERE n.id = :id AND n.userId = :user AND n.readAt IS NULL")
                .setParameter("now", Instant.now()).setParameter("id", notificationId).setParameter("user", userId)
                .executeUpdate();
        if (updated > 0) return true;
        return !entityManager.createQuery("SELECT n.id FROM NotificationJpaEntity n WHERE n.id = :id AND n.userId = :user", Long.class)
                .setParameter("id", notificationId).setParameter("user", userId).getResultList().isEmpty();
    }

    @Override
    @Transactional
    public int markAllRead(Long userId) {
        return entityManager.createQuery("UPDATE NotificationJpaEntity n SET n.readAt = :now WHERE n.userId = :user AND n.readAt IS NULL")
                .setParameter("now", Instant.now()).setParameter("user", userId).executeUpdate();
    }
}
