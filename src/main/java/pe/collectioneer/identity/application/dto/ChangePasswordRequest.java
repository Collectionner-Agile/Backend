package pe.collectioneer.identity.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChangePasswordRequest(
        @NotBlank String currentPassword,
        @NotBlank
        @Size(min = 8, max = 128, message = "La nueva contraseña debe tener entre 8 y 128 caracteres.")
        String newPassword
) { }
