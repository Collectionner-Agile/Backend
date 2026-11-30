package pe.collectioneer.community.application.dto;

import java.math.BigDecimal;

public record FeedItemResponse(
        Long id,
        String title,
        String description,
        String createdAt,
        String username,
        Long userId,
        Long communityId,
        String communityName,
        String itemType, // 'collectible' | 'post' | 'auction' | 'sale' | 'exchange'
        String imageUrl,
        BigDecimal value,
        Double rating,
        Boolean auctionOpen // only for "auction": whether it still takes bids
) {}
