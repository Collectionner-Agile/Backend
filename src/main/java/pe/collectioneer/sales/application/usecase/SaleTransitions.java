package pe.collectioneer.sales.application.usecase;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.sales.application.dto.SaleResponse;
import pe.collectioneer.sales.domain.model.Sale;
import pe.collectioneer.sales.domain.model.SaleStatus;
import pe.collectioneer.sales.domain.repository.SaleRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.domain.SaleChanged;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

import java.time.Instant;

/**
 * Everything that moves a sale after it is listed: purchase, the two confirmations and
 * cancellation. Each runs in one transaction with the piece, so the sale and the piece never
 * disagree; the rules themselves are in {@link Sale}.
 */
@Service
public class SaleTransitions {

    private final SaleRepositoryPort sales;
    private final CollectibleRepositoryPort collectibles;
    private final SaleResponses responses;
    private final ApplicationEventPublisher events;

    public SaleTransitions(SaleRepositoryPort sales, CollectibleRepositoryPort collectibles,
                           SaleResponses responses, ApplicationEventPublisher events) {
        this.sales = sales;
        this.collectibles = collectibles;
        this.responses = responses;
        this.events = events;
    }

    /** HU05: reserve the piece for the current user. */
    @Transactional
    public SaleResponse purchase(Long saleId) {
        Long userId = SecurityUtils.getRequiredCurrentUserId();
        Sale sale = load(saleId);
        sale.purchase(userId, Instant.now());
        Sale saved = sales.save(sale);
        publish(SaleChanged.Kind.PURCHASED, saved, userId);
        return responses.of(saved);
    }

    @Transactional
    public SaleResponse confirmDelivery(Long saleId) {
        Long userId = SecurityUtils.getRequiredCurrentUserId();
        Sale sale = load(saleId);
        boolean wasConfirmed = sale.getSellerConfirmedAt() != null;
        boolean completed = sale.confirmDelivery(userId, Instant.now());
        return afterConfirmation(sale, userId, completed, wasConfirmed, SaleChanged.Kind.DELIVERY_CONFIRMED);
    }

    @Transactional
    public SaleResponse confirmReceipt(Long saleId) {
        Long userId = SecurityUtils.getRequiredCurrentUserId();
        Sale sale = load(saleId);
        boolean wasConfirmed = sale.getBuyerConfirmedAt() != null;
        boolean completed = sale.confirmReceipt(userId, Instant.now());
        return afterConfirmation(sale, userId, completed, wasConfirmed, SaleChanged.Kind.RECEIPT_CONFIRMED);
    }

    @Transactional
    public SaleResponse cancel(Long saleId) {
        Long userId = SecurityUtils.getRequiredCurrentUserId();
        Sale sale = load(saleId);
        boolean wasReserved = sale.getStatus() == SaleStatus.RESERVED;
        sale.cancel(userId, Instant.now());
        Sale saved = sales.save(sale);
        release(saved);
        if (wasReserved) publish(SaleChanged.Kind.CANCELLED, saved, userId);
        return responses.of(saved);
    }

    private SaleResponse afterConfirmation(Sale sale, Long userId, boolean completed, boolean wasConfirmed,
                                           SaleChanged.Kind kind) {
        if (wasConfirmed) return responses.of(sale); // repeated tap: nothing changed, nothing to save or announce
        Sale saved = sales.save(sale);
        if (completed) {
            collectibles.findByIdForUpdate(saved.getCollectibleId()).ifPresent(piece -> {
                piece.unlinkFromSale(saved.getId());
                piece.transferTo(saved.getBuyerId());
                collectibles.save(piece);
            });
            publish(SaleChanged.Kind.COMPLETED, saved, userId);
        } else {
            publish(kind, saved, userId);
        }
        return responses.of(saved);
    }

    /** The piece is free again once its sale is cancelled. */
    private void release(Sale sale) {
        collectibles.findByIdForUpdate(sale.getCollectibleId()).ifPresent(piece -> {
            if (sale.getId().equals(piece.getActiveSaleId())) {
                piece.unlinkFromSale(sale.getId());
                collectibles.save(piece);
            }
        });
    }

    private Sale load(Long saleId) {
        return sales.findById(saleId)
                .orElseThrow(() -> new EntityNotFoundException("Venta no encontrada con identificador: " + saleId));
    }

    private void publish(SaleChanged.Kind kind, Sale sale, Long actorId) {
        events.publishEvent(new SaleChanged(kind, sale.getId(), sale.getCollectibleId(), sale.getSellerId(),
                sale.getBuyerId(), sale.getPrice(), actorId));
    }
}
