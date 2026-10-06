package pe.collectioneer.social.domain.model;

import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import java.time.Instant;

public class Comment {

    private Long id;
    private Long authorId;
    private String targetType; // 'POST' or 'COLLECTIBLE'
    private Long targetId;
    private String body;
    private Instant createdAt;

    public Comment(Long id, Long authorId, String targetType, Long targetId, String body, Instant createdAt) {
        if (body == null || body.isBlank()) {
            throw new BusinessRuleValidationException("El comentario no puede estar vacío.", "INVALID_COMMENT_BODY");
        }
        if (!"POST".equalsIgnoreCase(targetType) && !"COLLECTIBLE".equalsIgnoreCase(targetType)) {
            throw new BusinessRuleValidationException("El tipo de destino debe ser POST o COLLECTIBLE.", "INVALID_TARGET_TYPE");
        }

        this.id = id;
        this.authorId = authorId;
        this.targetType = targetType.toUpperCase();
        this.targetId = targetId;
        this.body = body.trim();
        this.createdAt = createdAt != null ? createdAt : Instant.now();
    }

    public static Comment create(Long authorId, String targetType, Long targetId, String body) {
        return new Comment(null, authorId, targetType, targetId, body, Instant.now());
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getAuthorId() { return authorId; }
    public String getTargetType() { return targetType; }
    public Long getTargetId() { return targetId; }
    public String getBody() { return body; }
    public Instant getCreatedAt() { return createdAt; }
}
