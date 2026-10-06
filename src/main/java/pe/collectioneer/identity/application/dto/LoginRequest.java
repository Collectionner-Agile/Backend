package pe.collectioneer.identity.application.dto;

import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @NotBlank(message = "El nombre de usuario o correo no puede estar en blanco.")
        String username,

        @NotBlank(message = "La contraseña no puede estar en blanco.")
        String password
) {}
