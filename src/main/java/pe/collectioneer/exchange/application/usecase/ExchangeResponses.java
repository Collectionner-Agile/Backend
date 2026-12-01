package pe.collectioneer.exchange.application.usecase;

import org.springframework.stereotype.Component;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.exchange.application.dto.ExchangeResponse;
import pe.collectioneer.exchange.domain.model.Exchange;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Turns exchanges into responses with the pieces and the usernames, looking each one up once. */
@Component
class ExchangeResponses {

    private final CollectibleRepositoryPort collectibles;
    private final UserRepositoryPort users;

    ExchangeResponses(CollectibleRepositoryPort collectibles, UserRepositoryPort users) {
        this.collectibles = collectibles;
        this.users = users;
    }

    ExchangeResponse of(Exchange exchange) {
        return of(List.of(exchange)).get(0);
    }

    List<ExchangeResponse> of(List<Exchange> exchanges) {
        Map<Long, Optional<CollectibleItem>> pieces = new HashMap<>();
        Map<Long, String> names = new HashMap<>();
        return exchanges.stream().map(exchange -> {
            Optional<CollectibleItem> offered =
                    pieces.computeIfAbsent(exchange.getOfferedCollectibleId(), collectibles::findById);
            Optional<CollectibleItem> requested =
                    pieces.computeIfAbsent(exchange.getRequestedCollectibleId(), collectibles::findById);
            return new ExchangeResponse(
                    exchange.getId(),
                    exchange.getStatus().apiName(),
                    exchange.getProposerId(),
                    name(exchange.getProposerId(), names),
                    exchange.getRecipientId(),
                    name(exchange.getRecipientId(), names),
                    exchange.getOfferedCollectibleId(),
                    offered.map(CollectibleItem::getName).orElse(exchange.getOfferedName()),
                    offered.map(CollectibleItem::getPrimaryImageUrl).orElse(null),
                    exchange.getRequestedCollectibleId(),
                    requested.map(CollectibleItem::getName).orElse(exchange.getRequestedName()),
                    requested.map(CollectibleItem::getPrimaryImageUrl).orElse(null),
                    exchange.getMessage(),
                    exchange.getCreatedAt().toString(),
                    exchange.getResolvedAt() != null ? exchange.getResolvedAt().toString() : null);
        }).toList();
    }

    private String name(Long userId, Map<Long, String> names) {
        return names.computeIfAbsent(userId, id -> users.findById(id).map(u -> u.getUsername()).orElse("collector_" + id));
    }
}
