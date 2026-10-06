package pe.collectioneer.community.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.community.application.dto.CommunityResponse;
import pe.collectioneer.community.application.dto.CreateCommunityRequest;
import pe.collectioneer.community.domain.model.Community;
import pe.collectioneer.community.domain.repository.CommunityRepositoryPort;
import pe.collectioneer.shared.domain.ResourceConflictException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

@Service
public class CreateCommunityUseCase {

    private final CommunityRepositoryPort communityRepository;

    public CreateCommunityUseCase(CommunityRepositoryPort communityRepository) {
        this.communityRepository = communityRepository;
    }

    @Transactional
    public CommunityResponse execute(CreateCommunityRequest request) {
        if (communityRepository.existsByName(request.name())) {
            throw new ResourceConflictException("Ya existe una comunidad con el nombre '" + request.name() + "'.");
        }

        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        Community newCommunity = Community.createNew(
                request.name(),
                request.description(),
                request.imageUrl(),
                currentUserId
        );

        Community saved = communityRepository.save(newCommunity);
        communityRepository.addMembership(saved.getId(), currentUserId);

        return CommunityResponse.fromDomain(saved, true);
    }
}
