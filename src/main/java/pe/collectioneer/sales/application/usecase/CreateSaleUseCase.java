package pe.collectioneer.sales.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.sales.application.dto.CreateSaleRequest;
import pe.collectioneer.sales.application.dto.SaleResponse;
import pe.collectioneer.sales.domain.model.Sale;
import pe.collectioneer.sales.domain.repository.SaleRepositoryPort;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.domain.UnauthorizedOperationException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

import java.time.Instant;

/** The owner offers a piece at a fixed price; the piece is blocked for auctions and other sales. */
@Service
public class CreateSaleUseCase {

    private final SaleRepositoryPort sales;
    private final CollectibleRepositoryPort collectibles;
    private final SaleResponses responses;

    public CreateSaleUseCase(SaleRepositoryPort sales, CollectibleRepositoryPort collectibles, SaleResponses responses) {
        this.sales = sales;
        this.collectibles = collectibles;
        this.responses = responses;
    }

    @Transactional
    public SaleResponse execute(CreateSaleRequest request) {
        Long userId = SecurityUtils.getRequiredCurrentUserId();
        CollectibleItem piece = collectibles.findByIdForUpdate(request.collectibleId())
                .orElseThrow(() -> new EntityNotFoundException("Coleccionable", request.collectibleId()));
        if (!piece.getOwnerId().equals(userId)) {
            throw new UnauthorizedOperationException("Solo el propietario puede poner esta pieza en venta.");
        }
        if (piece.isLinkedToProcess()) {
            throw new BusinessRuleValidationException(
                    "La pieza ya se encuentra vinculada a un proceso de subasta o venta activa.", "ALREADY_IN_PROCESS");
        }
        Sale saved = sales.save(Sale.list(piece.getId(), userId, request.price(), Instant.now()));
        piece.linkToSale(saved.getId());
        collectibles.save(piece);
        return responses.of(saved);
    }
}
