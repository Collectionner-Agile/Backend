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
@Tag(name = "Legacy Catalog", description = "Endpoints de compatibilidad con clientes existentes para coleccionables y media")
public class LegacyCollectibleController {

    private final GetCollectiblesUseCase getCollectiblesUseCase;
    private final GetCollectibleByIdUseCase getCollectibleByIdUseCase;
    private final CreateCollectibleUseCase createCollectibleUseCase;
    private final UploadMediaUseCase uploadMediaUseCase;
    private final GetCollectibleMediaUseCase getCollectibleMediaUseCase;

    public LegacyCollectibleController(
            GetCollectiblesUseCase getCollectiblesUseCase,
            GetCollectibleByIdUseCase getCollectibleByIdUseCase,
            CreateCollectibleUseCase createCollectibleUseCase,
            UploadMediaUseCase uploadMediaUseCase,
            GetCollectibleMediaUseCase getCollectibleMediaUseCase) {
        this.getCollectiblesUseCase = getCollectiblesUseCase;
        this.getCollectibleByIdUseCase = getCollectibleByIdUseCase;
        this.createCollectibleUseCase = createCollectibleUseCase;
        this.uploadMediaUseCase = uploadMediaUseCase;
        this.getCollectibleMediaUseCase = getCollectibleMediaUseCase;
    }

    @GetMapping("/collectibles")
    @Operation(summary = "Compatibilidad: Listar coleccionables")
    public ResponseEntity<List<CollectibleResponse>> legacyGetCollectibles(
            @RequestParam(required = false) String category) {
        List<CollectibleResponse> items = getCollectiblesUseCase.execute(category);
        return ResponseEntity.ok(items);
    }

    @GetMapping("/collectibles/{id}")
    @Operation(summary = "Compatibilidad: Obtener coleccionable por ID")
    public ResponseEntity<CollectibleResponse> legacyGetCollectibleById(@PathVariable Long id) {
        CollectibleResponse item = getCollectibleByIdUseCase.execute(id);
        return ResponseEntity.ok(item);
    }

    @PostMapping("/collectibles")
    @Operation(summary = "Compatibilidad: Crear coleccionable")
    public ResponseEntity<CollectibleResponse> legacyCreateCollectible(
            @Valid @RequestBody CreateCollectibleRequest request) {
        CollectibleResponse created = createCollectibleUseCase.execute(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/media")
    @Operation(summary = "Compatibilidad: Obtener galería multimedia")
    public ResponseEntity<List<MediaAssetResponse>> legacyGetMedia(
            @RequestParam("ElementId") Long elementId,
            @RequestParam(value = "ElementType", defaultValue = "collectible") String elementType) {
        List<MediaAssetResponse> media = getCollectibleMediaUseCase.execute(elementId);
        return ResponseEntity.ok(media);
    }

    @PostMapping("/upload-media")
    @Operation(summary = "Compatibilidad: Subir multimedia")
    public ResponseEntity<MediaAssetResponse> legacyUploadMedia(
            @Valid @RequestBody UploadMediaRequest request) {
        MediaAssetResponse response = uploadMediaUseCase.execute(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
