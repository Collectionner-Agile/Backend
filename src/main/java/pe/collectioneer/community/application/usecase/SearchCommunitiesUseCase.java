package pe.collectioneer.community.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.community.application.dto.CommunityResponse;
import pe.collectioneer.community.domain.model.Community;
import pe.collectioneer.community.domain.repository.CommunityRepositoryPort;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

import java.util.List;

@Service
public class SearchCommunitiesUseCase {

    private final CommunityRepositoryPort communityRepository;

    public SearchCommunitiesUseCase(CommunityRepositoryPort communityRepository) {
        this.communityRepository = communityRepository;
    }

    @Transactional(readOnly = true)
    public List<CommunityResponse> execute(String term) {
        Long currentUserId = SecurityUtils.getCurrentUserId().orElse(null);
        List<Community> list = (term == null || term.isBlank())
                ? communityRepository.findAll()
                : communityRepository.searchByTerm(term.trim());

        return list.stream()
                .map(c -> CommunityResponse.fromDomain(c, currentUserId != null && c.isMember(currentUserId)))
                .toList();
    }
}
