package pe.collectioneer.identity.application.usecase;

import org.springframework.context.ApplicationEventPublisher;
import pe.collectioneer.shared.domain.UserAccountDeletionRequested;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.auction.domain.model.Auction;
import pe.collectioneer.auction.domain.repository.AuctionRepositoryPort;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

@Service
public class DeleteUserAccountUseCase {

    private final UserRepositoryPort userRepository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher events;
    private final AuctionRepositoryPort auctions;

    public DeleteUserAccountUseCase(UserRepositoryPort userRepository, PasswordEncoder passwordEncoder, ApplicationEventPublisher events,
                                    AuctionRepositoryPort auctions) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.events = events;
        this.auctions = auctions;
    }

    private boolean takesPartInAnOpenAuction(Long userId) {
        return auctions.findByAuctioneerId(userId).stream().anyMatch(a -> a.isOpen() && a.getBidCount() > 0)
                || auctions.findByBidderId(userId).stream().anyMatch(Auction::isOpen);
    }

    @Transactional
    public void execute(Long targetUserId, String currentPassword) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();
        if (!targetUserId.equals(currentUserId)) {
            throw new AccessDeniedException("No tienes permisos para eliminar la cuenta de otro usuario.");
        }

        var user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new EntityNotFoundException("Usuario no encontrado con ID: " + targetUserId));
        if (user.getPasswordHash() == null ||
                !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            // Not a 401: the session is fine, and clients end it when they see one.
            throw new BusinessRuleValidationException("La contraseña actual es incorrecta.", "CURRENT_PASSWORD_INCORRECT");
        }
        // Checked before any listener runs: some delete files, which no rollback brings back.
        if (takesPartInAnOpenAuction(targetUserId)) {
            throw new BusinessRuleValidationException(
                    "No puedes eliminar tu cuenta mientras tengas una subasta abierta con ofertas "
                            + "o una puja en una subasta abierta. Inténtalo cuando cierren.",
                    "ACCOUNT_HAS_OPEN_AUCTIONS");
        }
        // Each module removes the private data it holds. The row itself stays, anonymized: pieces,
        // notes, bids and sales point at it, and other people share that history.
        events.publishEvent(new UserAccountDeletionRequested(targetUserId));
        user.anonymize();
        userRepository.save(user);
    }
}
