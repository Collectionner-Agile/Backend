package pe.collectioneer.sales.domain.repository;

import pe.collectioneer.sales.domain.model.Sale;
import pe.collectioneer.sales.domain.model.SaleStatus;

import java.util.List;
import java.util.Optional;

public interface SaleRepositoryPort {
    Sale save(Sale sale);
    Optional<Sale> findById(Long id);
    /** Newest first: page {@code page} (from 0) of at most {@code limit} each. */
    List<Sale> findByStatus(SaleStatus status, int page, int limit);
    /** Sales the user listed, newest first. */
    List<Sale> findBySellerId(Long sellerId);
    /** Sales the user bought or reserved, newest first. */
    List<Sale> findByBuyerId(Long buyerId);
    /** Active or reserved sales where the user is the seller or the buyer. */
    List<Sale> findOpenInvolving(Long userId);
}
