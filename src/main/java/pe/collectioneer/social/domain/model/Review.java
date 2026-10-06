package pe.collectioneer.social.domain.model;

import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import java.time.Instant;

public class Review {

    private Long id;
    private Long collectibleId;
    private Long reviewerId;
    private int rating;
    private String content;
    private Instant createdAt;
    private Instant updatedAt;

    public Review(Long id, Long collectibleId, Long reviewerId, int rating, String content, Instant createdAt, Instant updatedAt) {
        if (rating < 1 || rating > 5) {
            throw new BusinessRuleValidationException("La calificación debe estar entre 1 y 5 estrellas.", "INVALID_RATING");
        }
        if (content == null || content.isBlank()) {
            throw new BusinessRuleValidationException("El contenido de la reseña no puede estar vacío.", "INVALID_REVIEW_CONTENT");
        }

        this.id = id;
        this.collectibleId = collectibleId;
        this.reviewerId = reviewerId;
        this.rating = rating;
        this.content = content.trim();
        this.createdAt = createdAt != null ? createdAt : Instant.now();
        this.updatedAt = updatedAt != null ? updatedAt : Instant.now();
    }

    public static Review create(Long collectibleId, Long reviewerId, int rating, String content) {
        Instant now = Instant.now();
        return new Review(null, collectibleId, reviewerId, rating, content, now, now);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getCollectibleId() { return collectibleId; }
    public Long getReviewerId() { return reviewerId; }
    public int getRating() { return rating; }
    public String getContent() { return content; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
