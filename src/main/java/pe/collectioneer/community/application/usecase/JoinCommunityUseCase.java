package pe.collectioneer.community.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.community.application.dto.JoinCommunityRequest;
import pe.collectioneer.community.domain.repository.CommunityRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

@Service
public class JoinCommunityUseCase {

    private final CommunityRepositoryPort communityRepository;

    public JoinCommunityUseCase(CommunityRepositoryPort communityRepository) {
        this.communityRepository = communityRepository;
    }

    @Transactional
    public void execute(JoinCommunityRequest request) {
        Long communityId = request.getParsedCommunityId();
        if (communityId == null) {
            throw new IllegalArgumentException("El identificador de la comunidad es inválido.");
        }

        if (!communityRepository.findById(communityId).isPresent()) {
            throw new EntityNotFoundException("Comunidad", communityId);
        }

        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();
        communityRepository.addMembership(communityId, currentUserId);
    }
}
