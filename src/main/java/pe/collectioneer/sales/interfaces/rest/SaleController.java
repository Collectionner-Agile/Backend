package pe.collectioneer.sales.interfaces.rest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pe.collectioneer.sales.application.dto.CreateSaleRequest;
import pe.collectioneer.sales.application.dto.SaleResponse;
import pe.collectioneer.sales.application.usecase.CreateSaleUseCase;
import pe.collectioneer.sales.application.usecase.GetSalesUseCase;
import pe.collectioneer.sales.application.usecase.SaleTransitions;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

import java.util.List;

@RestController
@RequestMapping("/api/v1/sales")
@Tag(name = "Sales", description = "Compra y venta de piezas a precio fijo (HU05). Sin pasarela de pago: registra la operación y las confirmaciones de ambas partes")
public class SaleController {

    private final CreateSaleUseCase createSale;
    private final GetSalesUseCase getSales;
    private final SaleTransitions transitions;

    public SaleController(CreateSaleUseCase createSale, GetSalesUseCase getSales, SaleTransitions transitions) {
        this.createSale = createSale;
        this.getSales = getSales;
        this.transitions = transitions;
    }

    @GetMapping
    @Operation(summary = "Ventas por estado (active por defecto), más recientes primero")
    public ResponseEntity<List<SaleResponse>> list(
            @RequestParam(defaultValue = "active") String status,
            @RequestParam(defaultValue = "50") int limit,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseEntity.ok(getSales.list(status, page, limit));
    }

    @GetMapping("/mine")
    @Operation(summary = "Mis operaciones: compras y reservas (buyer) o piezas que puse en venta (seller)")
    public ResponseEntity<List<SaleResponse>> mine(@RequestParam(defaultValue = "buyer") String role) {
        return ResponseEntity.ok(getSales.mine(SecurityUtils.getRequiredCurrentUserId(), role));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Detalle y estado de una venta")
    public ResponseEntity<SaleResponse> byId(@PathVariable Long id) {
        return ResponseEntity.ok(getSales.byId(id));
    }

    @PostMapping
    @Operation(summary = "Poner una pieza propia en venta a precio fijo (Autenticado / Dueño)")
    public ResponseEntity<SaleResponse> create(@Valid @RequestBody CreateSaleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(createSale.execute(request));
    }

    @PostMapping("/{id}/purchase")
    @Operation(summary = "Comprar: reserva la pieza para quien compra (no la propia, no una ya tomada)")
    public ResponseEntity<SaleResponse> purchase(@PathVariable Long id) {
        return ResponseEntity.ok(transitions.purchase(id));
    }

    @PostMapping("/{id}/confirm-delivery")
    @Operation(summary = "El vendedor confirma la entrega")
    public ResponseEntity<SaleResponse> confirmDelivery(@PathVariable Long id) {
        return ResponseEntity.ok(transitions.confirmDelivery(id));
    }

    @PostMapping("/{id}/confirm-receipt")
    @Operation(summary = "El comprador confirma la recepción; con ambas confirmaciones la venta queda completada")
    public ResponseEntity<SaleResponse> confirmReceipt(@PathVariable Long id) {
        return ResponseEntity.ok(transitions.confirmReceipt(id));
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Retirar una venta activa (vendedor) o anular una reserva sin confirmaciones (cualquiera de las partes)")
    public ResponseEntity<SaleResponse> cancel(@PathVariable Long id) {
        return ResponseEntity.ok(transitions.cancel(id));
    }
}
