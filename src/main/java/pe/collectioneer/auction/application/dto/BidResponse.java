package pe.collectioneer.auction.application.dto;

import pe.collectioneer.auction.domain.model.Bid;

import java.math.BigDecimal;

public record BidResponse(
        Long id,
        Long auctionId,
        BigDecimal amount,
        Long bidderId,
        String bidderName,
        String createdAt
) {
    public static BidResponse fromDomain(Bid bid, String bidderName) {
        return new BidResponse(
                bid.getId(),
                bid.getAuctionId(),
                bid.getAmount(),
                bid.getBidderId(),
                bidderName != null ? bidderName : "collector_" + bid.getBidderId(),
                bid.getCreatedAt() != null ? bid.getCreatedAt().toString() : null
        );
    }
}
