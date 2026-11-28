package pe.collectioneer.sales.application.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record CreateSaleRequest(
        @NotNull(message = "Indica la pieza que quieres vender.")
        Long collectibleId,

        @NotNull(message = "Indica el precio de venta.")
        @DecimalMin(value = "0.01", message = "El precio de venta debe ser mayor a cero.")
        @Digits(integer = 10, fraction = 2, message = "El precio admite hasta 10 cifras enteras y 2 decimales.")
        BigDecimal price
) {
}
