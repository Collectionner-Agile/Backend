package pe.collectioneer.auction.interfaces.rest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pe.collectioneer.auction.application.dto.AuctionResponse;
import pe.collectioneer.auction.application.dto.BidResponse;
import pe.collectioneer.auction.application.dto.CreateAuctionRequest;
import pe.collectioneer.auction.application.dto.PostBidRequest;
import pe.collectioneer.auction.application.usecase.CreateAuctionUseCase;
import pe.collectioneer.auction.application.usecase.GetAuctionByIdUseCase;
import pe.collectioneer.auction.application.usecase.GetAuctionsUseCase;
import pe.collectioneer.auction.application.usecase.PlaceBidUseCase;

import java.util.List;

@RestController
@RequestMapping("/api/v1/auctions")
@Tag(name = "Auctions", description = "Endpoints canónicos para el hub de subastas y pujas en tiempo real")
public class AuctionController {

    private final GetAuctionsUseCase getAuctionsUseCase;
    private final GetAuctionByIdUseCase getAuctionByIdUseCase;
    private final CreateAuctionUseCase createAuctionUseCase;
    private final PlaceBidUseCase placeBidUseCase;
    private final pe.collectioneer.auction.application.usecase.CancelAuctionUseCase cancelAuctionUseCase;

    public AuctionController(
            GetAuctionsUseCase getAuctionsUseCase,
            GetAuctionByIdUseCase getAuctionByIdUseCase,
            CreateAuctionUseCase createAuctionUseCase,
            PlaceBidUseCase placeBidUseCase,
            pe.collectioneer.auction.application.usecase.CancelAuctionUseCase cancelAuctionUseCase) {
        this.getAuctionsUseCase = getAuctionsUseCase;
        this.getAuctionByIdUseCase = getAuctionByIdUseCase;
        this.createAuctionUseCase = createAuctionUseCase;
        this.placeBidUseCase = placeBidUseCase;
        this.cancelAuctionUseCase = cancelAuctionUseCase;
    }

    @GetMapping
    @Operation(summary = "Listar todas las subastas activas")
    public ResponseEntity<List<AuctionResponse>> getAuctions() {
        List<AuctionResponse> list = getAuctionsUseCase.execute();
        return ResponseEntity.ok(list);
    }

    @GetMapping("/search")
    @Operation(summary = "Subastas paginadas por estado: open (cierran antes primero), closed o all")
    public ResponseEntity<pe.collectioneer.shared.domain.PageResult<AuctionResponse>> search(
            @RequestParam(defaultValue = "open") String status,
            @RequestParam(required = false) Long communityId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(getAuctionsUseCase.page(status, communityId, page, size));
    }

    @GetMapping("/mine")
    @Operation(summary = "Mis subastas: en las que pujé (bidder), las que creé (seller) o las que gané (won)")
    public ResponseEntity<List<AuctionResponse>> mine(@RequestParam(defaultValue = "bidder") String role) {
        return ResponseEntity.ok(getAuctionsUseCase.mine(
                pe.collectioneer.shared.infrastructure.security.SecurityUtils.getRequiredCurrentUserId(), role));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Obtener detalle de subasta por ID con historial de pujas")
    public ResponseEntity<AuctionResponse> getAuctionById(@PathVariable Long id) {
        AuctionResponse response = getAuctionByIdUseCase.execute(id);
        return ResponseEntity.ok(response);
    }

    @PostMapping
    @Operation(summary = "Crear nueva subasta para una pieza (Autenticado / Dueño)")
    public ResponseEntity<AuctionResponse> createAuction(@Valid @RequestBody CreateAuctionRequest request) {
        AuctionResponse created = createAuctionUseCase.execute(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping("/bids")
    @Operation(summary = "Registrar una nueva puja u oferta en subasta (Autenticado)")
    public ResponseEntity<BidResponse> placeBid(@Valid @RequestBody PostBidRequest request) {
        BidResponse bid = placeBidUseCase.execute(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(bid);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Cancelar o retirar una subasta sin ofertas registradas (Autenticado / Dueño)")
    public ResponseEntity<Void> cancelAuction(@PathVariable Long id) {
        cancelAuctionUseCase.execute(id);
        return ResponseEntity.noContent().build();
    }
}
