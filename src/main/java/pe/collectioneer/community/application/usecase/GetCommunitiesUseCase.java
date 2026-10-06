package pe.collectioneer.community.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.community.application.dto.CommunityResponse;
import pe.collectioneer.community.domain.model.Community;
import pe.collectioneer.community.domain.repository.CommunityRepositoryPort;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

import java.util.List;

@Service
public class GetCommunitiesUseCase {

    private final CommunityRepositoryPort communityRepository;

    public GetCommunitiesUseCase(CommunityRepositoryPort communityRepository) {
        this.communityRepository = communityRepository;
    }

    @Transactional(readOnly = true)
    public List<CommunityResponse> execute() {
        Long currentUserId = SecurityUtils.getCurrentUserId().orElse(null);
        List<Community> list = communityRepository.findAll();

        return list.stream()
                .map(c -> CommunityResponse.fromDomain(c, currentUserId != null && c.isMember(currentUserId)))
                .toList();
    }
}
