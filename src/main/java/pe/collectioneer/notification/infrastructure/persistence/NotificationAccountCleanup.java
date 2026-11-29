package pe.collectioneer.notification.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import pe.collectioneer.shared.domain.UserAccountDeletionRequested;

/** A deleted account's notifications go with it. Runs inside the deletion transaction. */
@Component
class NotificationAccountCleanup {

    private final EntityManager entityManager;

    NotificationAccountCleanup(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @EventListener
    void on(UserAccountDeletionRequested event) {
        entityManager.createQuery("DELETE FROM NotificationJpaEntity n WHERE n.userId = :userId")
                .setParameter("userId", event.userId())
                .executeUpdate();
    }
}
