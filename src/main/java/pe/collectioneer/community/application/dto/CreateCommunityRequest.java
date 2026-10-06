package pe.collectioneer.community.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateCommunityRequest(
        @NotBlank(message = "El nombre de la comunidad es obligatorio.")
        @Size(min = 3, max = 150, message = "El nombre debe tener entre 3 y 150 caracteres.")
        String name,

        @NotBlank(message = "La descripción de la comunidad es obligatoria.")
        String description,

        String imageUrl,
        Long userId // Optional in body, authenticated user takes precedence
) {}
