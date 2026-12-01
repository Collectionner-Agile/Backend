package pe.collectioneer.exchange.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;
import pe.collectioneer.exchange.domain.model.Exchange;
import pe.collectioneer.exchange.domain.model.ExchangePieces;
import pe.collectioneer.exchange.domain.model.ExchangeStatus;
import pe.collectioneer.exchange.domain.model.PendingExchangeRef;
import pe.collectioneer.exchange.domain.repository.ExchangeRepositoryPort;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Component
public class ExchangeRepositoryAdapter implements ExchangeRepositoryPort {

    private final SpringDataExchangeRepository repo;

    @PersistenceContext
    private EntityManager entityManager;

    public ExchangeRepositoryAdapter(SpringDataExchangeRepository repo) {
        this.repo = repo;
    }

    @Override
    public Exchange save(Exchange exchange) {
        // saveAndFlush: a stale version fails here, inside the use case, and maps to a 409.
        return toDomain(repo.saveAndFlush(toEntity(exchange)));
    }

    @Override
    public Optional<Exchange> findById(Long id) {
        return repo.findById(id).map(this::toDomain);
    }

    @Override
    public Optional<Exchange> findByIdForUpdate(Long id) {
        return Optional.ofNullable(entityManager.find(ExchangeJpaEntity.class, id, LockModeType.PESSIMISTIC_WRITE))
                .map(this::toDomain);
    }

    @Override
    public Optional<ExchangePieces> findPieces(Long id) {
        return repo.findPieces(id);
    }

    @Override
    public List<Exchange> findByParticipant(Long userId) {
        return repo.findByParticipant(userId).stream().map(this::toDomain).toList();
    }

    @Override
    public List<PendingExchangeRef> findPendingWithAnyPiece(Collection<Long> collectibleIds) {
        return repo.findPendingWithAnyPiece(collectibleIds);
    }

    @Override
    public List<PendingExchangeRef> findPendingRequesting(Long collectibleId) {
        return repo.findPendingRequesting(collectibleId);
    }

    @Override
    public List<PendingExchangeRef> findPendingByParticipant(Long userId) {
        return repo.findPendingByParticipant(userId);
    }

    private ExchangeJpaEntity toEntity(Exchange e) {
        return new ExchangeJpaEntity(e.getId(), e.getProposerId(), e.getRecipientId(), e.getOfferedCollectibleId(),
                e.getRequestedCollectibleId(), e.getOfferedName(), e.getRequestedName(), e.getMessage(),
                e.getStatus().name(), e.getCreatedAt(), e.getUpdatedAt(), e.getResolvedAt(), e.getVersion());
    }

    private Exchange toDomain(ExchangeJpaEntity e) {
        return new Exchange(e.getId(), e.getProposerId(), e.getRecipientId(), e.getOfferedCollectibleId(),
                e.getRequestedCollectibleId(), e.getOfferedName(), e.getRequestedName(), e.getMessage(),
                ExchangeStatus.valueOf(e.getStatus()), e.getCreatedAt(), e.getUpdatedAt(), e.getResolvedAt(),
                e.getVersion());
    }
}
