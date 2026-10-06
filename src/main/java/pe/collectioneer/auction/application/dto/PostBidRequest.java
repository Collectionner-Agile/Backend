package pe.collectioneer.auction.application.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record PostBidRequest(
        @NotNull(message = "El ID de la subasta es obligatorio.")
        Long auctionId,

        @NotNull(message = "El monto de la oferta es obligatorio.")
        @Positive(message = "El monto de la oferta debe ser mayor a cero.")
        BigDecimal amount,

        Long userId // Optional in body, authenticated user takes precedence
) {}
