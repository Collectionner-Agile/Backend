package pe.collectioneer.identity.application.dto;

import jakarta.validation.constraints.NotBlank;

public record UpdateUserProfileRequest(
        @NotBlank(message = "El nombre no puede estar vacío.")
        String name,

        String bio,
        String location,
        String avatarUrl
) {}
