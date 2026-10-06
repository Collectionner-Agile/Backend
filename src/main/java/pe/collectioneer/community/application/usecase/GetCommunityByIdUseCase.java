package pe.collectioneer.community.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.community.application.dto.CommunityResponse;
import pe.collectioneer.community.domain.model.Community;
import pe.collectioneer.community.domain.repository.CommunityRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

@Service
public class GetCommunityByIdUseCase {

    private final CommunityRepositoryPort communityRepository;

    public GetCommunityByIdUseCase(CommunityRepositoryPort communityRepository) {
        this.communityRepository = communityRepository;
    }

    @Transactional(readOnly = true)
    public CommunityResponse execute(Long id) {
        Community community = communityRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Comunidad no encontrada con ID: " + id));

        Long currentUserId = SecurityUtils.getCurrentUserId().orElse(null);
        boolean isMember = currentUserId != null && communityRepository.isMember(id, currentUserId);

        return CommunityResponse.fromDomain(community, isMember);
    }
}
