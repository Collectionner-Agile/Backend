package pe.collectioneer.auction.application.dto;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.time.Instant;

public record CreateAuctionRequest(
        @NotNull(message = "El ID del coleccionable es obligatorio.")
        Long collectibleId,

        @NotNull(message = "El precio de salida es obligatorio.")
        @Positive(message = "El precio de salida debe ser mayor a cero.")
        BigDecimal startingPrice,

        Instant deadline,
        Integer durationHours,

        Long communityId,
        Long auctioneerId // Optional in body, authenticated user takes precedence
) {}
