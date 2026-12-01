package pe.collectioneer.exchange.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pe.collectioneer.exchange.domain.model.ExchangePieces;
import pe.collectioneer.exchange.domain.model.PendingExchangeRef;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SpringDataExchangeRepository extends JpaRepository<ExchangeJpaEntity, Long> {

    // These select columns, not entities: an entity read here would be stale once its row is locked.

    @Query("SELECT new pe.collectioneer.exchange.domain.model.ExchangePieces(e.offeredCollectibleId, "
            + "e.requestedCollectibleId) FROM ExchangeJpaEntity e WHERE e.id = :id")
    Optional<ExchangePieces> findPieces(@Param("id") Long id);

    @Query("SELECT new pe.collectioneer.exchange.domain.model.PendingExchangeRef(e.id, e.offeredCollectibleId) "
            + "FROM ExchangeJpaEntity e WHERE e.status = 'PENDING' "
            + "AND (e.offeredCollectibleId IN :ids OR e.requestedCollectibleId IN :ids)")
    List<PendingExchangeRef> findPendingWithAnyPiece(@Param("ids") Collection<Long> ids);

    @Query("SELECT new pe.collectioneer.exchange.domain.model.PendingExchangeRef(e.id, e.offeredCollectibleId) "
            + "FROM ExchangeJpaEntity e WHERE e.status = 'PENDING' AND e.requestedCollectibleId = :id")
    List<PendingExchangeRef> findPendingRequesting(@Param("id") Long collectibleId);

    @Query("SELECT new pe.collectioneer.exchange.domain.model.PendingExchangeRef(e.id, e.offeredCollectibleId) "
            + "FROM ExchangeJpaEntity e WHERE e.status = 'PENDING' "
            + "AND (e.proposerId = :userId OR e.recipientId = :userId)")
    List<PendingExchangeRef> findPendingByParticipant(@Param("userId") Long userId);

    @Query("SELECT e FROM ExchangeJpaEntity e WHERE e.proposerId = :userId OR e.recipientId = :userId "
            + "ORDER BY e.createdAt DESC, e.id DESC")
    List<ExchangeJpaEntity> findByParticipant(@Param("userId") Long userId);
}
