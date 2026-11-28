package pe.collectioneer.auction.interfaces.rest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import pe.collectioneer.auction.domain.repository.AuctionRepositoryPort;
import pe.collectioneer.auction.infrastructure.realtime.AuctionStreamHub;
import pe.collectioneer.shared.domain.EntityNotFoundException;

import java.util.List;
import java.util.Set;

/**
 * Live auction updates as Server-Sent Events (public, like reading an auction). Events:
 * {@code ready}, {@code bid}, {@code closed}, {@code cancelled}; see AuctionLiveEvent.
 */
@RestController
@RequestMapping("/api/v1/auctions")
@Tag(name = "Auctions live", description = "Pujas en tiempo real (Server-Sent Events)")
public class AuctionLiveController {

    private final AuctionStreamHub hub;
    private final AuctionRepositoryPort auctions;

    public AuctionLiveController(AuctionStreamHub hub, AuctionRepositoryPort auctions) {
        this.hub = hub;
        this.auctions = auctions;
    }

    @GetMapping(path = "/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Seguir una subasta en vivo: nuevas pujas, cierre y cancelación (SSE)")
    public ResponseEntity<SseEmitter> one(@PathVariable Long id, HttpServletRequest request) {
        if (!auctions.exists(id)) throw new EntityNotFoundException("Subasta", id);
        return stream(hub.subscribe(Set.of(id), client(request)));
    }

    @GetMapping(path = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Seguir varias subastas en vivo (ids=1,2,3; hasta 50) (SSE)")
    public ResponseEntity<SseEmitter> many(@RequestParam List<Long> ids, HttpServletRequest request) {
        return stream(hub.subscribe(ids, client(request)));
    }

    /** The caller's address; behind a trusted proxy the container has already restored the real one. */
    private static String client(HttpServletRequest request) {
        return AuctionStreamHub.clientKey(request.getRemoteAddr());
    }

    private static ResponseEntity<SseEmitter> stream(SseEmitter emitter) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                // Nginx and similar proxies must not buffer the stream.
                .header("X-Accel-Buffering", "no")
                .body(emitter);
    }
}
