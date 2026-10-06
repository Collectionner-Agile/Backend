package pe.collectioneer.community.application.dto;

import jakarta.validation.constraints.NotBlank;

public record UpdateCommunityRequest(
        @NotBlank(message = "El nombre de la comunidad no puede estar vacío.")
        String name,

        @NotBlank(message = "La descripción de la comunidad no puede estar vacía.")
        String description,

        String imageUrl
) {}
