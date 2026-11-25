package pe.collectioneer.catalog.interfaces.rest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pe.collectioneer.catalog.application.dto.CollectibleResponse;
import pe.collectioneer.catalog.application.dto.CreateCollectibleRequest;
import pe.collectioneer.catalog.application.dto.MediaAssetResponse;
import pe.collectioneer.catalog.application.dto.UploadMediaRequest;
import pe.collectioneer.catalog.application.usecase.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Catalog & Collectibles", description = "Endpoints canónicos para gestión de piezas de colección y multimedia")
public class CollectibleController {

    private final GetCollectiblesUseCase getCollectiblesUseCase;
    @org.springframework.beans.factory.annotation.Autowired
    private pe.collectioneer.catalog.application.usecase.SearchCatalogUseCase searchCatalogUseCase;
    private final GetCollectibleByIdUseCase getCollectibleByIdUseCase;
    private final CreateCollectibleUseCase createCollectibleUseCase;
    private final UploadMediaUseCase uploadMediaUseCase;
    private final GetCollectibleMediaUseCase getCollectibleMediaUseCase;
    private final UpdateCollectibleUseCase updateCollectibleUseCase;
    private final DeleteCollectibleUseCase deleteCollectibleUseCase;

    public CollectibleController(
            GetCollectiblesUseCase getCollectiblesUseCase,
            GetCollectibleByIdUseCase getCollectibleByIdUseCase,
            CreateCollectibleUseCase createCollectibleUseCase,
            UploadMediaUseCase uploadMediaUseCase,
            GetCollectibleMediaUseCase getCollectibleMediaUseCase,
            UpdateCollectibleUseCase updateCollectibleUseCase,
            DeleteCollectibleUseCase deleteCollectibleUseCase) {
        this.getCollectiblesUseCase = getCollectiblesUseCase;
        this.getCollectibleByIdUseCase = getCollectibleByIdUseCase;
        this.createCollectibleUseCase = createCollectibleUseCase;
        this.uploadMediaUseCase = uploadMediaUseCase;
        this.getCollectibleMediaUseCase = getCollectibleMediaUseCase;
        this.updateCollectibleUseCase = updateCollectibleUseCase;
        this.deleteCollectibleUseCase = deleteCollectibleUseCase;
    }

    @GetMapping("/collectibles")
    @Operation(summary = "Listar coleccionables con filtro opcional de categoría")
    public ResponseEntity<List<CollectibleResponse>> getCollectibles(
            @RequestParam(required = false) String category) {
        List<CollectibleResponse> items = getCollectiblesUseCase.execute(category);
        return ResponseEntity.ok(items);
    }

    @GetMapping("/collectibles/search")
    @Operation(summary = "Buscar piezas con paginación: texto (q), categoría (slug o texto), dueño y orden")
    public ResponseEntity<pe.collectioneer.shared.domain.PageResult<CollectibleResponse>> searchCollectibles(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) Long ownerId,
            @RequestParam(defaultValue = "recent") String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(searchCatalogUseCase.search(q, category, ownerId, sort, page, size));
    }

    @GetMapping("/collectibles/stats")
    @Operation(summary = "Total de piezas y valor estimado por categoría (de todos o de un dueño)")
    public ResponseEntity<pe.collectioneer.catalog.application.usecase.SearchCatalogUseCase.CatalogueStats> stats(
            @RequestParam(required = false) Long ownerId) {
        return ResponseEntity.ok(searchCatalogUseCase.stats(ownerId));
    }

    @GetMapping("/collectibles/{id}")
    @Operation(summary = "Obtener detalle de una pieza por ID")
    public ResponseEntity<CollectibleResponse> getCollectibleById(@PathVariable Long id) {
        CollectibleResponse item = getCollectibleByIdUseCase.execute(id);
        return ResponseEntity.ok(item);
    }

    @PostMapping("/collectibles")
    @Operation(summary = "Registrar una nueva pieza de colección (Autenticado)")
    public ResponseEntity<CollectibleResponse> createCollectible(
            @Valid @RequestBody CreateCollectibleRequest request) {
        CollectibleResponse created = createCollectibleUseCase.execute(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/collectibles/{id}")
    @Operation(summary = "Actualizar información de una pieza de colección (Autenticado / Dueño)")
    public ResponseEntity<CollectibleResponse> updateCollectible(
            @PathVariable Long id,
            @Valid @RequestBody pe.collectioneer.catalog.application.dto.UpdateCollectibleRequest request) {
        CollectibleResponse updated = updateCollectibleUseCase.execute(id, request);
        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/collectibles/{id}")
    @Operation(summary = "Eliminar una pieza de colección (Autenticado / Dueño)")
    public ResponseEntity<Void> deleteCollectible(@PathVariable Long id) {
        deleteCollectibleUseCase.execute(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/media")
    @Operation(summary = "Obtener galería multimedia asociada a una pieza")
    public ResponseEntity<List<MediaAssetResponse>> getMedia(
            @RequestParam("ElementId") Long elementId,
            @RequestParam(value = "ElementType", defaultValue = "collectible") String elementType) {
        List<MediaAssetResponse> media = getCollectibleMediaUseCase.execute(elementId);
        return ResponseEntity.ok(media);
    }

    @PostMapping("/media/upload")
    @Operation(summary = "Subir fotografía multimedia asociada a una pieza (Autenticado)")
    public ResponseEntity<MediaAssetResponse> uploadMedia(
            @Valid @RequestBody UploadMediaRequest request) {
        MediaAssetResponse response = uploadMediaUseCase.execute(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
