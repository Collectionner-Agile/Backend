package pe.collectioneer.sales.application.dto;

import pe.collectioneer.sales.domain.model.Sale;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A sale as clients see it. {@code status} is "active", "reserved", "completed" or "cancelled";
 * {@code sellerConfirmed}/{@code buyerConfirmed} tell each side what is still missing while the
 * sale is reserved.
 */
public record SaleResponse(
        Long id,
        Long collectibleId,
        String collectibleName,
        String collectibleImage,
        Long sellerId,
        String sellerName,
        Long buyerId,
        String buyerName,
        BigDecimal price,
        String status,
        boolean sellerConfirmed,
        boolean buyerConfirmed,
        String createdAt,
        String reservedAt,
        String sellerConfirmedAt,
        String buyerConfirmedAt,
        String completedAt,
        String cancelledAt
) {
    public static SaleResponse fromDomain(Sale sale, String collectibleName, String collectibleImage,
                                          String sellerName, String buyerName) {
        return new SaleResponse(
                sale.getId(),
                sale.getCollectibleId(),
                collectibleName != null ? collectibleName : "Pieza #" + sale.getCollectibleId(),
                collectibleImage,
                sale.getSellerId(),
                sellerName,
                sale.getBuyerId(),
                buyerName,
                sale.getPrice(),
                sale.getStatus().apiName(),
                sale.getSellerConfirmedAt() != null,
                sale.getBuyerConfirmedAt() != null,
                text(sale.getCreatedAt()),
                text(sale.getReservedAt()),
                text(sale.getSellerConfirmedAt()),
                text(sale.getBuyerConfirmedAt()),
                text(sale.getCompletedAt()),
                text(sale.getCancelledAt())
        );
    }

    private static String text(Instant instant) {
        return instant != null ? instant.toString() : null;
    }
}
