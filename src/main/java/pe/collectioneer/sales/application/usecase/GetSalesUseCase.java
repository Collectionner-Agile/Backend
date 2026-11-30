package pe.collectioneer.sales.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.sales.application.dto.SaleResponse;
import pe.collectioneer.sales.domain.model.SaleStatus;
import pe.collectioneer.sales.domain.repository.SaleRepositoryPort;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.EntityNotFoundException;

import java.util.List;
import java.util.Locale;

@Service
public class GetSalesUseCase {

    static final int MAX_LIST = 100;

    private final SaleRepositoryPort sales;
    private final SaleResponses responses;

    public GetSalesUseCase(SaleRepositoryPort sales, SaleResponses responses) {
        this.sales = sales;
        this.responses = responses;
    }

    /** Public list by status ("active" by default), newest first; {@code page} starts at 0. */
    @Transactional(readOnly = true)
    public List<SaleResponse> list(String status, int page, int limit) {
        if (page < 0) throw new BusinessRuleValidationException("page debe ser 0 o mayor.", "INVALID_PAGE");
        SaleStatus parsed;
        try {
            parsed = SaleStatus.valueOf((status == null ? "active" : status).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleValidationException(
                    "status debe ser active, reserved, completed o cancelled.", "INVALID_SALE_STATUS");
        }
        return responses.of(sales.findByStatus(parsed, page, Math.max(1, Math.min(limit, MAX_LIST))));
    }

    @Transactional(readOnly = true)
    public SaleResponse byId(Long id) {
        return sales.findById(id).map(responses::of)
                .orElseThrow(() -> new EntityNotFoundException("Venta no encontrada con identificador: " + id));
    }

    /** The user's sales as seller (listed) or as buyer (bought or reserved). */
    @Transactional(readOnly = true)
    public List<SaleResponse> mine(Long userId, String role) {
        return switch (role == null ? "buyer" : role) {
            case "buyer" -> responses.of(sales.findByBuyerId(userId));
            case "seller" -> responses.of(sales.findBySellerId(userId));
            default -> throw new BusinessRuleValidationException("role debe ser buyer o seller.", "INVALID_SALE_ROLE");
        };
    }
}
