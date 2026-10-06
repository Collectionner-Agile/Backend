package pe.collectioneer.community.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.community.application.dto.CommunityResponse;
import pe.collectioneer.community.domain.model.Community;
import pe.collectioneer.community.domain.repository.CommunityRepositoryPort;

import java.util.List;

@Service
public class GetUserCommunitiesUseCase {

    private final CommunityRepositoryPort communityRepository;

    public GetUserCommunitiesUseCase(CommunityRepositoryPort communityRepository) {
        this.communityRepository = communityRepository;
    }

    @Transactional(readOnly = true)
    public List<CommunityResponse> execute(Long userId) {
        List<Community> list = communityRepository.findByUserId(userId);
        return list.stream()
                .map(c -> CommunityResponse.fromDomain(c, true))
                .toList();
    }
}
