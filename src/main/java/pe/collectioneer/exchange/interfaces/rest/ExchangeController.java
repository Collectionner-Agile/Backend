package pe.collectioneer.exchange.interfaces.rest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pe.collectioneer.exchange.application.dto.CreateExchangeRequest;
import pe.collectioneer.exchange.application.dto.ExchangeResponse;
import pe.collectioneer.exchange.application.usecase.ExchangeTransitions;
import pe.collectioneer.exchange.application.usecase.GetExchangesUseCase;
import pe.collectioneer.exchange.application.usecase.ProposeExchangeUseCase;

import java.util.List;

@RestController
@RequestMapping("/api/v1/exchanges")
@Tag(name = "Exchanges", description = "Intercambio de piezas entre coleccionistas (HU07)")
public class ExchangeController {

    private final ProposeExchangeUseCase proposeExchange;
    private final GetExchangesUseCase getExchanges;
    private final ExchangeTransitions transitions;

    public ExchangeController(ProposeExchangeUseCase proposeExchange, GetExchangesUseCase getExchanges,
                              ExchangeTransitions transitions) {
        this.proposeExchange = proposeExchange;
        this.getExchanges = getExchanges;
        this.transitions = transitions;
    }

    @PostMapping
    @Operation(summary = "Proponer el intercambio de una pieza propia por la de otro coleccionista (Autenticado)")
    public ResponseEntity<ExchangeResponse> propose(@Valid @RequestBody CreateExchangeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(proposeExchange.execute(request));
    }

    @GetMapping("/mine")
    @Operation(summary = "Mis intercambios, propuestos o recibidos, más recientes primero")
    public ResponseEntity<List<ExchangeResponse>> mine() {
        return ResponseEntity.ok(getExchanges.mine());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Detalle y estado de un intercambio (solo participantes)")
    public ResponseEntity<ExchangeResponse> byId(@PathVariable Long id) {
        return ResponseEntity.ok(getExchanges.byId(id));
    }

    @PostMapping("/{id}/accept")
    @Operation(summary = "Aceptar: las piezas cambian de dueño (quien recibió la propuesta)")
    public ResponseEntity<ExchangeResponse> accept(@PathVariable Long id) {
        return ResponseEntity.ok(transitions.accept(id));
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Rechazar la propuesta (quien la recibió)")
    public ResponseEntity<ExchangeResponse> reject(@PathVariable Long id) {
        return ResponseEntity.ok(transitions.reject(id));
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancelar una propuesta pendiente (quien la hizo)")
    public ResponseEntity<ExchangeResponse> cancel(@PathVariable Long id) {
        return ResponseEntity.ok(transitions.cancel(id));
    }
}
