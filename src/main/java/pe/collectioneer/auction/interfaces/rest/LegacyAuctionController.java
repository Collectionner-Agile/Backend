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
@Tag(name = "Legacy Auctions", description = "Endpoints de compatibilidad con frontend existente para subastas")
public class LegacyAuctionController {

    private final GetAuctionsUseCase getAuctionsUseCase;
    private final GetAuctionByIdUseCase getAuctionByIdUseCase;
    private final CreateAuctionUseCase createAuctionUseCase;
    private final PlaceBidUseCase placeBidUseCase;

    public LegacyAuctionController(
            GetAuctionsUseCase getAuctionsUseCase,
            GetAuctionByIdUseCase getAuctionByIdUseCase,
            CreateAuctionUseCase createAuctionUseCase,
            PlaceBidUseCase placeBidUseCase) {
        this.getAuctionsUseCase = getAuctionsUseCase;
        this.getAuctionByIdUseCase = getAuctionByIdUseCase;
        this.createAuctionUseCase = createAuctionUseCase;
        this.placeBidUseCase = placeBidUseCase;
    }

    @GetMapping("/auctions")
    @Operation(summary = "Compatibilidad: Listar subastas")
    public ResponseEntity<List<AuctionResponse>> legacyGetAuctions() {
        List<AuctionResponse> list = getAuctionsUseCase.execute();
        return ResponseEntity.ok(list);
    }

    @GetMapping("/auctions/{id}")
    @Operation(summary = "Compatibilidad: Obtener subasta por ID")
    public ResponseEntity<AuctionResponse> legacyGetAuctionById(@PathVariable Long id) {
        AuctionResponse response = getAuctionByIdUseCase.execute(id);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/auctions")
    @Operation(summary = "Compatibilidad: Crear subasta")
    public ResponseEntity<AuctionResponse> legacyCreateAuction(@Valid @RequestBody CreateAuctionRequest request) {
        AuctionResponse created = createAuctionUseCase.execute(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping("/auctions/bids")
    @Operation(summary = "Compatibilidad: Enviar puja")
    public ResponseEntity<BidResponse> legacyPlaceBid(@Valid @RequestBody PostBidRequest request) {
        BidResponse bid = placeBidUseCase.execute(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(bid);
    }
}
