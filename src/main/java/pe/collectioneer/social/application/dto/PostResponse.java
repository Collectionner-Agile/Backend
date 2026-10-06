package pe.collectioneer.social.application.dto;

import pe.collectioneer.social.domain.model.Post;

public record PostResponse(
        Long id,
        String title,
        String content,
        Long authorId,
        String authorName,
        String authorAvatar,
        Long communityId,
        String createdAt,
        String updatedAt,
        Integer likesCount,
        Integer commentsCount
) {
    public static PostResponse fromDomain(Post post, String authorName, String authorAvatar) {
        return new PostResponse(
                post.getId(),
                post.getTitle(),
                post.getContent(),
                post.getAuthorId(),
                authorName != null ? authorName : "collector_" + post.getAuthorId(),
                authorAvatar,
                post.getCommunityId(),
                post.getCreatedAt() != null ? post.getCreatedAt().toString() : null,
                post.getUpdatedAt() != null ? post.getUpdatedAt().toString() : null,
                post.getLikesCount(),
                post.getCommentsCount()
        );
    }
}
