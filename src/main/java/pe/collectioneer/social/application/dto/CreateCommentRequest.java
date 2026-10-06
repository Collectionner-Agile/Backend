package pe.collectioneer.social.application.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;

public record CreateCommentRequest(
        @NotBlank(message = "El texto del comentario no puede estar vacío.")
        @JsonAlias({"content", "body"})
        String body,

        Long authorId
) {}
