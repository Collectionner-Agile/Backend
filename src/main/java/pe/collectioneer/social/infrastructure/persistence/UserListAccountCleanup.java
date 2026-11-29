package pe.collectioneer.social.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import pe.collectioneer.shared.domain.UserAccountDeletionRequested;

import java.util.List;

/**
 * A deleted account's favorites and watched auctions go with it. What it published (notes,
 * comments, reviews) stays under the anonymous account. Runs inside the deletion transaction.
 */
@Component
class UserListAccountCleanup {

    private final EntityManager entityManager;

    UserListAccountCleanup(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @EventListener
    void on(UserAccountDeletionRequested event) {
        for (String entity : List.of("Favorite", "AuctionWatch")) {
            entityManager.createQuery("DELETE FROM " + entity + " e WHERE e.userId = :userId")
                    .setParameter("userId", event.userId())
                    .executeUpdate();
        }
    }
}
