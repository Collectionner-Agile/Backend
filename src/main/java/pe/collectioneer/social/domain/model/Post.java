package pe.collectioneer.social.domain.model;

import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import java.time.Instant;

public class Post {

    private Long id;
    private Long communityId;
    private Long authorId;
    private String title;
    private String content;
    private int likesCount;
    private int commentsCount;
    private Instant createdAt;
    private Instant updatedAt;

    public Post(
            Long id,
            Long communityId,
            Long authorId,
            String title,
            String content,
            int likesCount,
            int commentsCount,
            Instant createdAt,
            Instant updatedAt) {

        if (title == null || title.isBlank()) {
            throw new BusinessRuleValidationException("El título del debate no puede estar vacío.", "INVALID_POST_TITLE");
        }
        if (content == null || content.isBlank()) {
            throw new BusinessRuleValidationException("El contenido del debate no puede estar vacío.", "INVALID_POST_CONTENT");
        }

        this.id = id;
        this.communityId = communityId;
        this.authorId = authorId;
        this.title = title.trim();
        this.content = content.trim();
        this.likesCount = Math.max(0, likesCount);
        this.commentsCount = Math.max(0, commentsCount);
        this.createdAt = createdAt != null ? createdAt : Instant.now();
        this.updatedAt = updatedAt != null ? updatedAt : Instant.now();
    }

    public static Post createNew(Long communityId, Long authorId, String title, String content) {
        Instant now = Instant.now();
        return new Post(null, communityId, authorId, title, content, 0, 0, now, now);
    }

    public void updateContent(String title, String content) {
        if (title == null || title.isBlank()) {
            throw new BusinessRuleValidationException("El título del debate no puede estar vacío.", "INVALID_POST_TITLE");
        }
        if (content == null || content.isBlank()) {
            throw new BusinessRuleValidationException("El contenido del debate no puede estar vacío.", "INVALID_POST_CONTENT");
        }
        this.title = title.trim();
        this.content = content.trim();
        this.updatedAt = Instant.now();
    }

    public void incrementComments() {
        this.commentsCount++;
        this.updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getCommunityId() { return communityId; }
    public Long getAuthorId() { return authorId; }
    public String getTitle() { return title; }
    public String getContent() { return content; }
    public int getLikesCount() { return likesCount; }
    public int getCommentsCount() { return commentsCount; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
