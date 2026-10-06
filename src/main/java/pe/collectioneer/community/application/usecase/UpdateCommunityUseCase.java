package pe.collectioneer.community.application.usecase;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.community.application.dto.CommunityResponse;
import pe.collectioneer.community.application.dto.UpdateCommunityRequest;
import pe.collectioneer.community.domain.model.Community;
import pe.collectioneer.community.domain.repository.CommunityRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

@Service
public class UpdateCommunityUseCase {

    private final CommunityRepositoryPort communityRepository;

    public UpdateCommunityUseCase(CommunityRepositoryPort communityRepository) {
        this.communityRepository = communityRepository;
    }

    @Transactional
    public CommunityResponse execute(Long id, UpdateCommunityRequest request) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        Community community = communityRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Comunidad no encontrada con ID: " + id));

        if (!community.getFounderId().equals(currentUserId)) {
            throw new AccessDeniedException("Solo el fundador de la comunidad puede modificar su información.");
        }

        community.updateDetails(request.name(), request.description(), request.imageUrl());
        Community updated = communityRepository.save(community);

        return CommunityResponse.fromDomain(updated, true);
    }
}
