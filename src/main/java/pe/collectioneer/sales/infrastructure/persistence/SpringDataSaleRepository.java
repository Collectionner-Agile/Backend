package pe.collectioneer.sales.infrastructure.persistence;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface SpringDataSaleRepository extends JpaRepository<SaleJpaEntity, Long> {

    List<SaleJpaEntity> findByStatusOrderByCreatedAtDescIdDesc(String status, Pageable page);

    List<SaleJpaEntity> findBySellerIdOrderByCreatedAtDescIdDesc(Long sellerId);

    List<SaleJpaEntity> findByBuyerIdOrderByReservedAtDescIdDesc(Long buyerId);

    @Query("SELECT s FROM SaleJpaEntity s WHERE s.status IN :statuses AND (s.sellerId = :userId OR s.buyerId = :userId)")
    List<SaleJpaEntity> findInvolving(@Param("userId") Long userId, @Param("statuses") Collection<String> statuses);
}
