package pe.collectioneer.identity.application.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record ForgotPasswordRequest(
        @NotBlank(message = "El correo electrónico es obligatorio.")
        @Email(message = "El formato de correo electrónico es inválido.")
        String email
) {}
