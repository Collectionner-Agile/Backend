package pe.collectioneer.social.application.dto;

import jakarta.validation.constraints.NotBlank;

public record UpdatePostRequest(
        @NotBlank(message = "El título de la publicación es obligatorio.")
        String title,

        @NotBlank(message = "El contenido de la publicación es obligatorio.")
        String content
) {}
