package pe.collectioneer.social.application.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import pe.collectioneer.social.domain.model.Comment;

public record CommentResponse(
        Long id,
        Long authorId,
        String authorName,
        String body,
        @JsonProperty("profileURI")
        String profileURI,
        String createdAt
) {
    public static CommentResponse fromDomain(Comment comment, String authorName, String profileURI) {
        return new CommentResponse(
                comment.getId(),
                comment.getAuthorId(),
                authorName != null ? authorName : "collector_" + comment.getAuthorId(),
                comment.getBody(),
                profileURI,
                comment.getCreatedAt() != null ? comment.getCreatedAt().toString() : null
        );
    }
}
