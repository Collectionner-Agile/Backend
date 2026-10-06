package pe.collectioneer.catalog.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

public record CreateCollectibleRequest(
        Long communityId,

        @NotBlank(message = "El nombre de la pieza es obligatorio.")
        String name,

        @NotBlank(message = "La descripción de la pieza es obligatoria.")
        String description,

        Long userId, // Optional in body, authenticated user takes precedence

        @NotNull(message = "El valor o precio es obligatorio.")
        @PositiveOrZero(message = "El valor debe ser mayor o igual a cero.")
        BigDecimal value,

        String category,
        Integer eraYear,
        String primaryImageUrl
) {}
