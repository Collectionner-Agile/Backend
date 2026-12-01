package pe.collectioneer.reputation.interfaces.rest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pe.collectioneer.reputation.application.dto.CreateRatingRequest;
import pe.collectioneer.reputation.application.dto.RatingEligibilityResponse;
import pe.collectioneer.reputation.application.dto.RatingResponse;
import pe.collectioneer.reputation.application.dto.ReputationResponse;
import pe.collectioneer.reputation.application.dto.UpdateRatingRequest;
import pe.collectioneer.reputation.application.usecase.RatingUseCases;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Reputation", description = "Calificaciones tras una venta completada o un intercambio aceptado (HU09)")
public class RatingController {

    private final RatingUseCases ratings;

    public RatingController(RatingUseCases ratings) {
        this.ratings = ratings;
    }

    @GetMapping("/ratings/eligibility")
    @Operation(summary = "Si puedo calificar una operación ahora, a quién y mi calificación si ya la di (Participante)")
    public ResponseEntity<RatingEligibilityResponse> eligibility(@RequestParam String operationType,
                                                                 @RequestParam Long operationId) {
        return ResponseEntity.ok(ratings.eligibility(operationType, operationId));
    }

    @PostMapping("/ratings")
    @Operation(summary = "Calificar a la otra parte de una operación terminada, una sola vez (Participante)")
    public ResponseEntity<RatingResponse> create(@Valid @RequestBody CreateRatingRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ratings.create(request));
    }

    @PutMapping("/ratings/{id}")
    @Operation(summary = "Corregir una calificación propia durante los 7 días siguientes (Autor)")
    public ResponseEntity<RatingResponse> update(@PathVariable Long id, @Valid @RequestBody UpdateRatingRequest request) {
        return ResponseEntity.ok(ratings.update(id, request));
    }

    @GetMapping("/users/{userId}/reputation")
    @Operation(summary = "Reputación de un coleccionista: promedio, total y las 20 calificaciones más recientes")
    public ResponseEntity<ReputationResponse> reputation(@PathVariable Long userId) {
        return ResponseEntity.ok(ratings.reputation(userId));
    }
}
