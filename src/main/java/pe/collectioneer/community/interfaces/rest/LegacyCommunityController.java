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
@Tag(name = "Legacy Communities", description = "Endpoints de compatibilidad con frontend existente para gremios y feed")
public class LegacyCommunityController {

    private final GetCommunitiesUseCase getCommunitiesUseCase;
    private final GetUserCommunitiesUseCase getUserCommunitiesUseCase;
    private final SearchCommunitiesUseCase searchCommunitiesUseCase;
    private final CreateCommunityUseCase createCommunityUseCase;
    private final JoinCommunityUseCase joinCommunityUseCase;
    private final GetCommunityFeedUseCase getCommunityFeedUseCase;

    public LegacyCommunityController(
            GetCommunitiesUseCase getCommunitiesUseCase,
            GetUserCommunitiesUseCase getUserCommunitiesUseCase,
            SearchCommunitiesUseCase searchCommunitiesUseCase,
            CreateCommunityUseCase createCommunityUseCase,
            JoinCommunityUseCase joinCommunityUseCase,
            GetCommunityFeedUseCase getCommunityFeedUseCase) {
        this.getCommunitiesUseCase = getCommunitiesUseCase;
        this.getUserCommunitiesUseCase = getUserCommunitiesUseCase;
        this.searchCommunitiesUseCase = searchCommunitiesUseCase;
        this.createCommunityUseCase = createCommunityUseCase;
        this.joinCommunityUseCase = joinCommunityUseCase;
        this.getCommunityFeedUseCase = getCommunityFeedUseCase;
    }

    @GetMapping("/communities")
    @Operation(summary = "Compatibilidad: Listar todas las comunidades")
    public ResponseEntity<List<CommunityResponse>> legacyGetCommunities() {
        return ResponseEntity.ok(getCommunitiesUseCase.execute());
    }

    @GetMapping("/communities/{userId}")
    @Operation(summary = "Compatibilidad: Comunidades suscritas por usuario")
    public ResponseEntity<List<CommunityResponse>> legacyGetUserCommunities(@PathVariable Long userId) {
        return ResponseEntity.ok(getUserCommunitiesUseCase.execute(userId));
    }

    @GetMapping("/search/communities")
    @Operation(summary = "Compatibilidad: Buscar comunidades por SearchTerm")
    public ResponseEntity<List<CommunityResponse>> legacySearchCommunities(
            @RequestParam(value = "SearchTerm", defaultValue = "") String searchTerm) {
        return ResponseEntity.ok(searchCommunitiesUseCase.execute(searchTerm));
    }

    @PostMapping("/new-community")
    @Operation(summary = "Compatibilidad: Crear comunidad (retorna { id })")
    public ResponseEntity<Map<String, Object>> legacyCreateCommunity(@Valid @RequestBody CreateCommunityRequest request) {
        CommunityResponse created = createCommunityUseCase.execute(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", created.id()));
    }

    @PostMapping("/join-community")
    @Operation(summary = "Compatibilidad: Unirse a comunidad")
    public ResponseEntity<Map<String, String>> legacyJoinCommunity(@RequestBody JoinCommunityRequest request) {
        joinCommunityUseCase.execute(request);
        return ResponseEntity.ok(Map.of("message", "Joined community successfully."));
    }

    @GetMapping("/{communityId}/feed")
    @Operation(summary = "Compatibilidad: Obtener feed de comunidad")
    public ResponseEntity<List<FeedItemResponse>> legacyGetFeed(@PathVariable Long communityId) {
        return ResponseEntity.ok(getCommunityFeedUseCase.execute(communityId, null));
    }

    @GetMapping("/community/{communityId}/search")
    @Operation(summary = "Compatibilidad: Búsqueda dentro del feed de comunidad")
    public ResponseEntity<List<FeedItemResponse>> legacySearchInCommunity(
            @PathVariable Long communityId,
            @RequestParam(value = "query", defaultValue = "") String query) {
        return ResponseEntity.ok(getCommunityFeedUseCase.execute(communityId, query));
    }
}
