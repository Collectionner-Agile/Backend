package pe.collectioneer.community.interfaces.rest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pe.collectioneer.community.application.dto.*;
import pe.collectioneer.community.application.usecase.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/communities")
@Tag(name = "Communities", description = "Endpoints canónicos para gremios de coleccionistas y feed de muro")
public class CommunityController {

    private final GetCommunitiesUseCase getCommunitiesUseCase;
    private final GetUserCommunitiesUseCase getUserCommunitiesUseCase;
    private final SearchCommunitiesUseCase searchCommunitiesUseCase;
    private final CreateCommunityUseCase createCommunityUseCase;
    private final JoinCommunityUseCase joinCommunityUseCase;
    private final GetCommunityFeedUseCase getCommunityFeedUseCase;
    private final GetCommunityByIdUseCase getCommunityByIdUseCase;
    private final UpdateCommunityUseCase updateCommunityUseCase;
    private final LeaveCommunityUseCase leaveCommunityUseCase;
    private final DeleteCommunityUseCase deleteCommunityUseCase;

    public CommunityController(
            GetCommunitiesUseCase getCommunitiesUseCase,
            GetUserCommunitiesUseCase getUserCommunitiesUseCase,
            SearchCommunitiesUseCase searchCommunitiesUseCase,
            CreateCommunityUseCase createCommunityUseCase,
            JoinCommunityUseCase joinCommunityUseCase,
            GetCommunityFeedUseCase getCommunityFeedUseCase,
            GetCommunityByIdUseCase getCommunityByIdUseCase,
            UpdateCommunityUseCase updateCommunityUseCase,
            LeaveCommunityUseCase leaveCommunityUseCase,
            DeleteCommunityUseCase deleteCommunityUseCase) {
        this.getCommunitiesUseCase = getCommunitiesUseCase;
        this.getUserCommunitiesUseCase = getUserCommunitiesUseCase;
        this.searchCommunitiesUseCase = searchCommunitiesUseCase;
        this.createCommunityUseCase = createCommunityUseCase;
        this.joinCommunityUseCase = joinCommunityUseCase;
        this.getCommunityFeedUseCase = getCommunityFeedUseCase;
        this.getCommunityByIdUseCase = getCommunityByIdUseCase;
        this.updateCommunityUseCase = updateCommunityUseCase;
        this.leaveCommunityUseCase = leaveCommunityUseCase;
        this.deleteCommunityUseCase = deleteCommunityUseCase;
    }

    @GetMapping
    @Operation(summary = "Listar todas las comunidades")
    public ResponseEntity<List<CommunityResponse>> getCommunities() {
        return ResponseEntity.ok(getCommunitiesUseCase.execute());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Obtener detalle de una comunidad por ID")
    public ResponseEntity<CommunityResponse> getCommunityById(@PathVariable Long id) {
        return ResponseEntity.ok(getCommunityByIdUseCase.execute(id));
    }

    @GetMapping("/user/{userId}")
    @Operation(summary = "Listar comunidades suscritas por un usuario")
    public ResponseEntity<List<CommunityResponse>> getUserCommunities(@PathVariable Long userId) {
        return ResponseEntity.ok(getUserCommunitiesUseCase.execute(userId));
    }

    @GetMapping("/search")
    @Operation(summary = "Buscar comunidades por término o palabra clave")
    public ResponseEntity<List<CommunityResponse>> searchCommunities(@RequestParam(value = "SearchTerm", defaultValue = "") String term) {
        return ResponseEntity.ok(searchCommunitiesUseCase.execute(term));
    }

    @PostMapping
    @Operation(summary = "Fundar una nueva comunidad temática (Autenticado)")
    public ResponseEntity<CommunityResponse> createCommunity(@Valid @RequestBody CreateCommunityRequest request) {
        CommunityResponse created = createCommunityUseCase.execute(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Actualizar información de la comunidad (Autenticado / Fundador)")
    public ResponseEntity<CommunityResponse> updateCommunity(
            @PathVariable Long id,
            @Valid @RequestBody UpdateCommunityRequest request) {
        CommunityResponse updated = updateCommunityUseCase.execute(id, request);
        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Eliminar una comunidad (Autenticado / Fundador)")
    public ResponseEntity<Void> deleteCommunity(@PathVariable Long id) {
        deleteCommunityUseCase.execute(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/join")
    @Operation(summary = "Unirse a una comunidad (Autenticado)")
    public ResponseEntity<Map<String, String>> joinCommunity(@PathVariable Long id) {
        joinCommunityUseCase.execute(new JoinCommunityRequest(id, null));
        return ResponseEntity.ok(Map.of("message", "Te has unido a la comunidad con éxito."));
    }

    @DeleteMapping("/{id}/join")
    @Operation(summary = "Abandonar una comunidad (Autenticado)")
    public ResponseEntity<Map<String, String>> leaveCommunityByJoinPath(@PathVariable Long id) {
        leaveCommunityUseCase.execute(id);
        return ResponseEntity.ok(Map.of("message", "Has abandonado la comunidad con éxito."));
    }

    @DeleteMapping("/{id}/leave")
    @Operation(summary = "Abandonar una comunidad (Autenticado)")
    public ResponseEntity<Map<String, String>> leaveCommunity(@PathVariable Long id) {
        leaveCommunityUseCase.execute(id);
        return ResponseEntity.ok(Map.of("message", "Has abandonado la comunidad con éxito."));
    }

    @GetMapping("/{id}/feed")
    @Operation(summary = "Obtener el muro de contenido unificado de la comunidad")
    public ResponseEntity<List<FeedItemResponse>> getFeed(
            @PathVariable Long id,
            @RequestParam(value = "query", required = false) String query) {
        return ResponseEntity.ok(getCommunityFeedUseCase.execute(id, query));
    }
}
