package pe.collectioneer.exchange.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.exchange.application.dto.ExchangeResponse;
import pe.collectioneer.exchange.domain.model.Exchange;
import pe.collectioneer.exchange.domain.repository.ExchangeRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.domain.UnauthorizedOperationException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

import java.util.List;

/** Exchanges are private: only their two participants read them. */
@Service
public class GetExchangesUseCase {

    private final ExchangeRepositoryPort exchanges;
    private final ExchangeResponses responses;

    GetExchangesUseCase(ExchangeRepositoryPort exchanges, ExchangeResponses responses) {
        this.exchanges = exchanges;
        this.responses = responses;
    }

    @Transactional(readOnly = true)
    public List<ExchangeResponse> mine() {
        return responses.of(exchanges.findByParticipant(SecurityUtils.getRequiredCurrentUserId()));
    }

    @Transactional(readOnly = true)
    public ExchangeResponse byId(Long id) {
        Long userId = SecurityUtils.getRequiredCurrentUserId();
        Exchange exchange = exchanges.findById(id).orElseThrow(() -> new EntityNotFoundException("Intercambio", id));
        if (!exchange.involves(userId)) {
            throw new UnauthorizedOperationException("Solo quienes participan pueden ver este intercambio.");
        }
        return responses.of(exchange);
    }
}
