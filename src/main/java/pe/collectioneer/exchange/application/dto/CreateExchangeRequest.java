package pe.collectioneer.exchange.application.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateExchangeRequest(
        @NotNull(message = "Indica la pieza que ofreces.")
        Long offeredCollectibleId,

        @NotNull(message = "Indica la pieza que quieres recibir.")
        Long requestedCollectibleId,

        @Size(max = 500, message = "El mensaje admite hasta 500 caracteres.")
        String message
) {
}
