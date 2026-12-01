package pe.collectioneer.social.application.usecase;

import org.springframework.stereotype.Component;
import pe.collectioneer.community.domain.repository.CommunityRepositoryPort;
import pe.collectioneer.shared.domain.UnauthorizedOperationException;

/** HU08: only a community's members write in it. */
@Component
public class CommunityWriteAccess {

    private final CommunityRepositoryPort communityRepository;

    public CommunityWriteAccess(CommunityRepositoryPort communityRepository) {
        this.communityRepository = communityRepository;
    }

    public void requireMember(Long communityId, Long userId) {
        if (!communityRepository.isMember(communityId, userId)) {
            throw new UnauthorizedOperationException(
                    "Solo los miembros de la comunidad pueden publicar y comentar.", "COMMUNITY_MEMBERSHIP_REQUIRED");
        }
    }
}
