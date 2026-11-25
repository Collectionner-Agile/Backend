package pe.collectioneer.auction.application.dto;

import pe.collectioneer.auction.domain.model.Auction;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * An auction as clients see it. {@code isOpen} means "accepts bids now" (also false between the
 * deadline and the settlement run). {@code status} is "open" or "closed"; once the auction is
 * settled, {@code closedAt} is set and {@code winnerId}/{@code winnerName}/{@code winningBid} name
 * the official winner (null when nobody bid), so clients no longer work it out themselves.
 */
public record AuctionResponse(
        Long id,
        Long communityId,
        Long auctioneerId,
        String auctioneerName,
        Long collectibleId,
        String collectibleName,
        String collectibleImage,
        BigDecimal startingPrice,
        BigDecimal currentHighestBid,
        Integer bidCount,
        String deadline,
        boolean isOpen,
        String createdAt,
        String updatedAt,
        List<BidResponse> bids,
        String status,
        String closedAt,
        Long winnerId,
        String winnerName,
        BigDecimal winningBid
) {
    public static AuctionResponse fromDomain(
            Auction auction,
            String auctioneerName,
            String collectibleName,
            String collectibleImage,
            Map<Long, String> bidderNames) {

        List<BidResponse> bidList = auction.getBids().stream()
                .map(b -> BidResponse.fromDomain(b, bidderNames.get(b.getBidderId())))
                .toList();
        boolean acceptsBids = auction.acceptsBidsAt(Instant.now());
        Long winnerId = auction.getWinnerId();

        return new AuctionResponse(
                auction.getId(),
                auction.getCommunityId(),
                auction.getAuctioneerId(),
                auctioneerName != null ? auctioneerName : "collector_" + auction.getAuctioneerId(),
                auction.getCollectibleId(),
                collectibleName != null ? collectibleName : "Pieza #" + auction.getCollectibleId(),
                collectibleImage,
                auction.getStartingPrice(),
                auction.getCurrentHighestBid(),
                auction.getBidCount(),
                auction.getDeadline() != null ? auction.getDeadline().toString() : null,
                acceptsBids,
                auction.getCreatedAt() != null ? auction.getCreatedAt().toString() : null,
                auction.getUpdatedAt() != null ? auction.getUpdatedAt().toString() : null,
                bidList,
                acceptsBids ? "open" : "closed",
                auction.getClosedAt() != null ? auction.getClosedAt().toString() : null,
                winnerId,
                winnerId == null ? null : bidderNames.getOrDefault(winnerId, "collector_" + winnerId),
                auction.getWinningBid()
        );
    }
}
