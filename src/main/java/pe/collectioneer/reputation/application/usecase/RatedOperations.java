package pe.collectioneer.reputation.application.usecase;

import org.springframework.stereotype.Component;
import pe.collectioneer.exchange.domain.model.ExchangeStatus;
import pe.collectioneer.exchange.domain.repository.ExchangeRepositoryPort;
import pe.collectioneer.reputation.domain.model.RatedOperation;
import pe.collectioneer.reputation.domain.model.RatedOperationType;
import pe.collectioneer.sales.domain.model.SaleStatus;
import pe.collectioneer.sales.domain.repository.SaleRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.domain.UnauthorizedOperationException;

import java.util.Optional;

/** Looks a sale or an exchange up as something to rate. */
@Component
class RatedOperations {

    private final SaleRepositoryPort sales;
    private final ExchangeRepositoryPort exchanges;

    RatedOperations(SaleRepositoryPort sales, ExchangeRepositoryPort exchanges) {
        this.sales = sales;
        this.exchanges = exchanges;
    }

    /**
     * The operation, for one of its participants only: nobody else learns even how it stands.
     */
    RatedOperation forParticipant(RatedOperationType type, Long operationId, Long userId) {
        Optional<RatedOperation> found = switch (type) {
            case SALE -> sales.findById(operationId).map(sale -> new RatedOperation(type, sale.getId(),
                    sale.getSellerId(), sale.getBuyerId(), sale.getStatus() == SaleStatus.COMPLETED));
            case EXCHANGE -> exchanges.findById(operationId).map(exchange -> new RatedOperation(type, exchange.getId(),
                    exchange.getProposerId(), exchange.getRecipientId(), exchange.getStatus() == ExchangeStatus.ACCEPTED));
        };
        RatedOperation operation = found.orElseThrow(() -> new EntityNotFoundException(
                type == RatedOperationType.SALE ? "Venta" : "Intercambio", operationId));
        if (!operation.isParticipant(userId)) {
            throw new UnauthorizedOperationException(
                    "Solo quienes participaron en la operación pueden calificarse.", "RATING_NOT_PARTICIPANT");
        }
        return operation;
    }
}
