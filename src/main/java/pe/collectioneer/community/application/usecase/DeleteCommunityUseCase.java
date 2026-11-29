package pe.collectioneer.community.application.usecase;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.auction.domain.repository.AuctionRepositoryPort;
import pe.collectioneer.community.domain.model.Community;
import pe.collectioneer.community.domain.repository.CommunityRepositoryPort;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

@Service
public class DeleteCommunityUseCase {

    private final CommunityRepositoryPort communityRepository;

    private final AuctionRepositoryPort auctionRepository;

    public DeleteCommunityUseCase(CommunityRepositoryPort communityRepository, AuctionRepositoryPort auctionRepository) {
        this.communityRepository = communityRepository;
        this.auctionRepository = auctionRepository;
    }

    @Transactional
    public void execute(Long communityId) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        Community community = communityRepository.findById(communityId)
                .orElseThrow(() -> new EntityNotFoundException("Comunidad no encontrada con ID: " + communityId));

        if (!community.getFounderId().equals(currentUserId)) {
            throw new AccessDeniedException("Solo el fundador de la comunidad puede eliminarla.");
        }

        // Auctions keep their community (the database refuses to remove it), also once they have ended.
        if (!auctionRepository.findByCommunityId(communityId).isEmpty()) {
            throw new BusinessRuleValidationException(
                    "No se puede eliminar una comunidad que tiene subastas, aunque ya hayan terminado.",
                    "COMMUNITY_HAS_AUCTIONS");
        }

        communityRepository.deleteById(communityId);
    }
}
