package pe.collectioneer.identity.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResetPasswordRequest(
        @NotBlank(message = "El nombre de usuario es obligatorio.")
        String username,

        @NotBlank(message = "La nueva contraseña es obligatoria.")
        @Size(min = 6, message = "La nueva contraseña debe tener al menos 6 caracteres.")
        String newPassword,

        @NotBlank(message = "El token de recuperación es obligatorio.")
        String recoveryToken
) {}
