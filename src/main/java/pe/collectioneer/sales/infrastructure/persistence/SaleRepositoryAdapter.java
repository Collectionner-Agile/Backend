package pe.collectioneer.sales.infrastructure.persistence;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import pe.collectioneer.sales.domain.model.Sale;
import pe.collectioneer.sales.domain.model.SaleStatus;
import pe.collectioneer.sales.domain.repository.SaleRepositoryPort;

import java.util.List;
import java.util.Optional;

@Component
public class SaleRepositoryAdapter implements SaleRepositoryPort {

    private static final List<String> OPEN = List.of(SaleStatus.ACTIVE.name(), SaleStatus.RESERVED.name());

    private final SpringDataSaleRepository repo;

    public SaleRepositoryAdapter(SpringDataSaleRepository repo) {
        this.repo = repo;
    }

    @Override
    public Sale save(Sale sale) {
        // saveAndFlush: a stale version fails here, inside the use case, and maps to a 409.
        return toDomain(repo.saveAndFlush(toEntity(sale)));
    }

    @Override
    public Optional<Sale> findById(Long id) {
        return repo.findById(id).map(this::toDomain);
    }

    @Override
    public List<Sale> findByStatus(SaleStatus status, int page, int limit) {
        return repo.findByStatusOrderByCreatedAtDescIdDesc(status.name(), PageRequest.of(page, limit))
                .stream().map(this::toDomain).toList();
    }

    @Override
    public List<Sale> findBySellerId(Long sellerId) {
        return repo.findBySellerIdOrderByCreatedAtDescIdDesc(sellerId).stream().map(this::toDomain).toList();
    }

    @Override
    public List<Sale> findByBuyerId(Long buyerId) {
        return repo.findByBuyerIdOrderByReservedAtDescIdDesc(buyerId).stream().map(this::toDomain).toList();
    }

    @Override
    public List<Sale> findOpenInvolving(Long userId) {
        return repo.findInvolving(userId, OPEN).stream().map(this::toDomain).toList();
    }

    private SaleJpaEntity toEntity(Sale s) {
        return new SaleJpaEntity(s.getId(), s.getCollectibleId(), s.getSellerId(), s.getBuyerId(), s.getPrice(),
                s.getStatus().name(), s.getCreatedAt(), s.getUpdatedAt(), s.getReservedAt(), s.getSellerConfirmedAt(),
                s.getBuyerConfirmedAt(), s.getCompletedAt(), s.getCancelledAt(), s.getCancelledBy(), s.getVersion());
    }

    private Sale toDomain(SaleJpaEntity e) {
        return new Sale(e.getId(), e.getCollectibleId(), e.getSellerId(), e.getBuyerId(), e.getPrice(),
                SaleStatus.valueOf(e.getStatus()), e.getCreatedAt(), e.getUpdatedAt(), e.getReservedAt(),
                e.getSellerConfirmedAt(), e.getBuyerConfirmedAt(), e.getCompletedAt(), e.getCancelledAt(),
                e.getCancelledBy(), e.getVersion());
    }
}
