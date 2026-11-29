package pe.collectioneer.community.application.usecase;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import pe.collectioneer.community.domain.repository.CommunityRepositoryPort;
import pe.collectioneer.shared.domain.UserAccountDeletionRequested;

/** A deleted account leaves its communities, so their member counts stay right. */
@Component
class CommunityAccountCleanup {

    private final CommunityRepositoryPort communities;

    CommunityAccountCleanup(CommunityRepositoryPort communities) {
        this.communities = communities;
    }

    @EventListener
    void on(UserAccountDeletionRequested event) {
        communities.findByUserId(event.userId())
                .forEach(community -> communities.removeMembership(community.getId(), event.userId()));
    }
}
