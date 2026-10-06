package pe.collectioneer.catalog.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record UploadMediaRequest(
        @NotBlank(message = "El nombre del archivo multimedia es obligatorio.")
        String mediaName,

        @NotBlank(message = "El contenido binario base64 es obligatorio.")
        String content,

        @NotBlank(message = "El tipo de contenido (MIME) es obligatorio.")
        String contentType,

        @NotNull(message = "El ID del elemento asociado es obligatorio.")
        Long attachedToId,

        String attachedToType
) {}
