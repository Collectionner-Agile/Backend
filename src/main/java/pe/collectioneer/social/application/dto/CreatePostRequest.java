package pe.collectioneer.social.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import pe.collectioneer.social.domain.model.Post;

public record CreatePostRequest(
        @NotBlank(message = "El título de la publicación es obligatorio.")
        String title,

        @NotBlank(message = "El contenido de la publicación es obligatorio.")
        String content,

        @NotNull(message = "El identificador de la comunidad es obligatorio.")
        Long communityId,

        Long authorId // Optional in body, authenticated user takes precedence
) {}
