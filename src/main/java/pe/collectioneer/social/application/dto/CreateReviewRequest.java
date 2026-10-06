package pe.collectioneer.social.application.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CreateReviewRequest(
        Long collectibleId,

        @NotBlank(message = "El contenido de la reseña es obligatorio.")
        String content,

        @NotNull(message = "La calificación es obligatoria.")
        @Min(value = 1, message = "La calificación mínima es 1 estrella.")
        @Max(value = 5, message = "La calificación máxima es 5 estrellas.")
        Integer rating,

        Long reviewerId
) {}
