package pe.collectioneer.identity.application.dto;

import jakarta.validation.constraints.NotBlank;

/** A profile picture as base64 (or a data: URI): JPEG, PNG or WebP up to 2 MB. */
public record AvatarUploadRequest(
        @NotBlank(message = "El tipo de imagen es obligatorio.") String contentType,
        @NotBlank(message = "La imagen es obligatoria.") String content
) {
}
