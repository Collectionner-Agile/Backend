package pe.collectioneer.auction.application.dto;

import pe.collectioneer.auction.domain.model.Auction;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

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
        List<BidResponse> bids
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
                auction.isOpen(),
                auction.getCreatedAt() != null ? auction.getCreatedAt().toString() : null,
                auction.getUpdatedAt() != null ? auction.getUpdatedAt().toString() : null,
                bidList
        );
    }
}
