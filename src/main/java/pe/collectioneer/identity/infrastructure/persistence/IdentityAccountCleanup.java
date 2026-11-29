package pe.collectioneer.identity.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import pe.collectioneer.shared.domain.UserAccountDeletionRequested;

import java.util.List;

/** Removes a deleted account's ways back in. Runs inside the deletion transaction. */
@Component
class IdentityAccountCleanup {

    private final EntityManager entityManager;

    IdentityAccountCleanup(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @EventListener
    void on(UserAccountDeletionRequested event) {
        for (String entity : List.of("ExternalIdentityJpaEntity", "OAuthLoginTicketJpaEntity",
                "PasswordResetTokenJpaEntity")) {
            entityManager.createQuery("DELETE FROM " + entity + " e WHERE e.userId = :userId")
                    .setParameter("userId", event.userId())
                    .executeUpdate();
        }
    }
}
