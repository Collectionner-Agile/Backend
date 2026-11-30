package pe.collectioneer.identity.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateUserProfileRequest(
        @NotBlank(message = "El nombre no puede estar vacío.")
        String name,

        String bio,
        @Size(max = 100, message = "La ubicación admite hasta 100 caracteres.")
        String location,
        String avatarUrl
) {}
