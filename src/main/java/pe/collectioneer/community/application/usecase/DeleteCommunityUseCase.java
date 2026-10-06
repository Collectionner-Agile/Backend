package pe.collectioneer.community.application.usecase;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.community.domain.model.Community;
import pe.collectioneer.community.domain.repository.CommunityRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

@Service
public class DeleteCommunityUseCase {

    private final CommunityRepositoryPort communityRepository;

    public DeleteCommunityUseCase(CommunityRepositoryPort communityRepository) {
        this.communityRepository = communityRepository;
    }

    @Transactional
    public void execute(Long communityId) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        Community community = communityRepository.findById(communityId)
                .orElseThrow(() -> new EntityNotFoundException("Comunidad no encontrada con ID: " + communityId));

        if (!community.getFounderId().equals(currentUserId)) {
            throw new AccessDeniedException("Solo el fundador de la comunidad puede eliminarla.");
        }

        communityRepository.deleteById(communityId);
    }
}
