package pe.collectioneer.exchange.application.usecase;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.exchange.application.dto.CreateExchangeRequest;
import pe.collectioneer.exchange.application.dto.ExchangeResponse;
import pe.collectioneer.exchange.domain.model.Exchange;
import pe.collectioneer.exchange.domain.repository.ExchangeRepositoryPort;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.domain.ExchangeChanged;
import pe.collectioneer.shared.domain.ResourceConflictException;
import pe.collectioneer.shared.domain.UnauthorizedOperationException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** HU07: the owner of a piece offers it for someone else's; only the offered piece gets committed. */
@Service
public class ProposeExchangeUseCase {

    private final ExchangeRepositoryPort exchanges;
    private final CollectibleRepositoryPort collectibles;
    private final UserRepositoryPort users;
    private final ExchangeResponses responses;
    private final ApplicationEventPublisher events;

    ProposeExchangeUseCase(ExchangeRepositoryPort exchanges, CollectibleRepositoryPort collectibles,
                           UserRepositoryPort users, ExchangeResponses responses, ApplicationEventPublisher events) {
        this.exchanges = exchanges;
        this.collectibles = collectibles;
        this.users = users;
        this.responses = responses;
        this.events = events;
    }

    @Transactional
    public ExchangeResponse execute(CreateExchangeRequest request) {
        Long userId = SecurityUtils.getRequiredCurrentUserId();
        Long offeredId = request.offeredCollectibleId();
        Long requestedId = request.requestedCollectibleId();

        Map<Long, CollectibleItem> pieces = PieceLocks.lock(collectibles, List.of(offeredId, requestedId));
        CollectibleItem offered = require(pieces, offeredId);
        CollectibleItem requested = require(pieces, requestedId);
        if (!offered.getOwnerId().equals(userId)) {
            throw new UnauthorizedOperationException(
                    "Solo puedes ofrecer una pieza que sea tuya.", "EXCHANGE_NOT_OWNER");
        }
        if (requested.getOwnerId().equals(userId)) {
            throw new BusinessRuleValidationException(
                    "La pieza que pides ya es tuya.", "EXCHANGE_OWN_PIECE");
        }
        if (users.findById(requested.getOwnerId()).map(UserAccount::isDeleted).orElse(true)) {
            throw new BusinessRuleValidationException(
                    "El dueño de esa pieza ya no tiene cuenta, así que nadie podría responder.",
                    "EXCHANGE_OWNER_UNAVAILABLE");
        }
        if (offered.isLinkedToProcess()) {
            throw committed("Tu pieza ya está comprometida en una venta, subasta o intercambio.");
        }
        if (requested.isLinkedToProcess()) {
            throw committed("La pieza que pides ya está comprometida en una venta, subasta o intercambio.");
        }

        Exchange saved = exchanges.save(Exchange.propose(userId, requested.getOwnerId(), offeredId, offered.getName(),
                requestedId, requested.getName(), request.message(), Instant.now()));
        offered.linkToExchange(saved.getId());
        collectibles.save(offered);
        events.publishEvent(new ExchangeChanged(ExchangeChanged.Kind.PROPOSED, saved.getId(), saved.getProposerId(),
                saved.getRecipientId(), saved.getOfferedName(), saved.getRequestedName()));
        return responses.of(saved);
    }

    private static CollectibleItem require(Map<Long, CollectibleItem> pieces, Long id) {
        CollectibleItem piece = pieces.get(id);
        if (piece == null) throw new EntityNotFoundException("Coleccionable", id);
        return piece;
    }

    private static ResourceConflictException committed(String message) {
        return new ResourceConflictException(message, "EXCHANGE_PIECE_COMMITTED");
    }
}
