package pe.collectioneer.reputation.application.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Replaces both: a missing comment removes it. */
public record UpdateRatingRequest(
        @NotNull(message = "Indica la calificación.")
        @Min(value = 1, message = "La calificación va de 1 a 5.")
        @Max(value = 5, message = "La calificación va de 1 a 5.")
        Integer score,

        @Size(max = 500, message = "El comentario admite hasta 500 caracteres.")
        String comment
) {
}
