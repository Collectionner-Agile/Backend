package pe.collectioneer.sales.application.usecase;

import org.springframework.stereotype.Component;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.sales.application.dto.SaleResponse;
import pe.collectioneer.sales.domain.model.Sale;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Turns sales into responses with the piece and the usernames, looking each one up once. */
@Component
class SaleResponses {

    private final CollectibleRepositoryPort collectibles;
    private final UserRepositoryPort users;

    SaleResponses(CollectibleRepositoryPort collectibles, UserRepositoryPort users) {
        this.collectibles = collectibles;
        this.users = users;
    }

    SaleResponse of(Sale sale) {
        return of(List.of(sale)).get(0);
    }

    List<SaleResponse> of(List<Sale> sales) {
        Map<Long, Optional<CollectibleItem>> pieces = new HashMap<>();
        Map<Long, String> names = new HashMap<>();
        return sales.stream().map(sale -> {
            Optional<CollectibleItem> piece = pieces.computeIfAbsent(sale.getCollectibleId(), collectibles::findById);
            return SaleResponse.fromDomain(
                    sale,
                    piece.map(CollectibleItem::getName).orElse(null),
                    piece.map(CollectibleItem::getPrimaryImageUrl).orElse(null),
                    name(sale.getSellerId(), names),
                    name(sale.getBuyerId(), names));
        }).toList();
    }

    private String name(Long userId, Map<Long, String> names) {
        if (userId == null) return null;
        return names.computeIfAbsent(userId, id -> users.findById(id).map(u -> u.getUsername()).orElse("collector_" + id));
    }
}
