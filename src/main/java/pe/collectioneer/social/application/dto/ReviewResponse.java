package pe.collectioneer.social.application.dto;

import pe.collectioneer.social.domain.model.Review;

public record ReviewResponse(
        Long id,
        Long userId,
        String userName,
        Long collectibleId,
        String content,
        Integer rating,
        String createdAt,
        String updatedAt
) {
    public static ReviewResponse fromDomain(Review review, String userName) {
        return new ReviewResponse(
                review.getId(),
                review.getReviewerId(),
                userName != null ? userName : "collector_" + review.getReviewerId(),
                review.getCollectibleId(),
                review.getContent(),
                review.getRating(),
                review.getCreatedAt() != null ? review.getCreatedAt().toString() : null,
                review.getUpdatedAt() != null ? review.getUpdatedAt().toString() : null
        );
    }
}
