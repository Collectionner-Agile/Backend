package pe.collectioneer.community.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.community.domain.repository.CommunityRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

@Service
public class LeaveCommunityUseCase {

    private final CommunityRepositoryPort communityRepository;

    public LeaveCommunityUseCase(CommunityRepositoryPort communityRepository) {
        this.communityRepository = communityRepository;
    }

    @Transactional
    public void execute(Long communityId) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        communityRepository.findById(communityId)
                .orElseThrow(() -> new EntityNotFoundException("Comunidad no encontrada con ID: " + communityId));

        communityRepository.removeMembership(communityId, currentUserId);
    }
}
