package pe.collectioneer.reputation.application.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateRatingRequest(
        @NotBlank(message = "Indica el tipo de operación: sale o exchange.")
        String operationType,

        @NotNull(message = "Indica la operación que calificas.")
        Long operationId,

        @NotNull(message = "Indica la calificación.")
        @Min(value = 1, message = "La calificación va de 1 a 5.")
        @Max(value = 5, message = "La calificación va de 1 a 5.")
        Integer score,

        @Size(max = 500, message = "El comentario admite hasta 500 caracteres.")
        String comment
) {
}
