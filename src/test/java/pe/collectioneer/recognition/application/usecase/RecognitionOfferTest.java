package pe.collectioneer.recognition.application.usecase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.collectioneer.auction.domain.model.Auction;
import pe.collectioneer.auction.domain.repository.AuctionRepositoryPort;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.repository.CategoryRepositoryPort;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.catalog.domain.service.CategoryResolver;
import pe.collectioneer.recognition.application.dto.RecognitionResponse;
import pe.collectioneer.recognition.domain.model.VisualIdentification;
import pe.collectioneer.recognition.domain.repository.VisionModelPort;
import pe.collectioneer.sales.domain.model.Sale;
import pe.collectioneer.sales.domain.repository.SaleRepositoryPort;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** What a scan answers about the piece it recognised: how it is offered, and whether it is yours. */
class RecognitionOfferTest {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0, 1, 1};
    private static final long OWNER = 3L;
    private static final long VISITOR = 7L;
    private static final long PIECE = 40L;

    private final CollectibleItem piece = mock(CollectibleItem.class);
    private final AuctionRepositoryPort auctions = mock(AuctionRepositoryPort.class);
    private final SaleRepositoryPort sales = mock(SaleRepositoryPort.class);
    private final RecognizeProductUseCase useCase;

    RecognitionOfferTest() {
        when(piece.getId()).thenReturn(PIECE);
        when(piece.getOwnerId()).thenReturn(OWNER);
        when(piece.getName()).thenReturn("Nintendo Game Boy DMG");
        when(piece.getDescription()).thenReturn("Consola portátil");
        when(piece.getCategory()).thenReturn("Consolas");
        CollectibleRepositoryPort collectibles = mock(CollectibleRepositoryPort.class);
        when(collectibles.findDistinctCategories()).thenReturn(List.of());
        when(collectibles.findSearchCandidates(anyList(), anyInt())).thenReturn(List.of(piece));
        VisionModelPort vision = mock(VisionModelPort.class);
        when(vision.isConfigured()).thenReturn(true);
        when(vision.identify(any(), any(), anyList(), any())).thenReturn(new VisualIdentification(
                true, true, "Nintendo Game Boy DMG", "handheld", null, "Nintendo", null,
                List.of(), List.of(), 0.95, List.of(), List.of(), true, "gemini-test"));
        RecognitionRateLimiter limiter = mock(RecognitionRateLimiter.class);
        when(limiter.acquire(any())).thenReturn(new RecognitionRateLimiter.Permit(1L));
        RecognitionResultCache cache = mock(RecognitionResultCache.class);
        when(cache.get(any(), any())).thenReturn(Optional.empty());
        CategoryRepositoryPort categories = mock(CategoryRepositoryPort.class);
        when(categories.resolver()).thenReturn(new CategoryResolver(List.of()));
        useCase = new RecognizeProductUseCase(vision, collectibles, categories, auctions, sales, limiter, cache,
                mock(RecognitionAnalysisRecorder.class), 5_242_880);
    }

    private RecognitionResponse scanAs(long userId) {
        return useCase.execute(userId, JPEG, null, Locale.forLanguageTag("es"), false);
    }

    private void listedForSale(boolean reserved) {
        Sale sale = Sale.list(PIECE, OWNER, new BigDecimal("350.00"), Instant.now());
        if (reserved) sale.purchase(99L, Instant.now());
        sale.setId(12L);
        when(piece.getActiveSaleId()).thenReturn(12L);
        when(sales.findById(12L)).thenReturn(Optional.of(sale));
    }

    private void inOpenAuction() {
        Auction auction = mock(Auction.class);
        when(auction.getId()).thenReturn(8L);
        when(auction.isOpen()).thenReturn(true);
        when(auction.getDeadline()).thenReturn(Instant.now().plus(2, ChronoUnit.DAYS));
        when(piece.getActiveAuctionId()).thenReturn(8L);
        when(auctions.findById(8L)).thenReturn(Optional.of(auction));
    }

    @Test
    @DisplayName("A piece on sale is reported as on sale, with where to buy it and for how much")
    void pieceOnSale() {
        listedForSale(false);
        RecognitionResponse response = scanAs(VISITOR);
        assertThat(response.reasonCode()).isEqualTo("ON_SALE");
        assertThat(response.purchaseStatus()).isEqualTo("available");
        // Opening the record is where it is bought, and older apps understand it.
        assertThat(response.suggestedAction()).isEqualTo("view_record");
        assertThat(response.catalogMatch().saleId()).isEqualTo(12L);
        assertThat(response.catalogMatch().saleStatus()).isEqualTo("active");
        assertThat(response.catalogMatch().salePrice()).isEqualByComparingTo("350");
        assertThat(response.reason()).contains("venta");
    }

    @Test
    @DisplayName("A piece someone already bought is reported as reserved, not as never offered")
    void reservedPiece() {
        listedForSale(true);
        RecognitionResponse response = scanAs(VISITOR);
        assertThat(response.reasonCode()).isEqualTo("SALE_RESERVED");
        assertThat(response.purchaseStatus()).isEqualTo("unavailable");
        assertThat(response.suggestedAction()).isEqualTo("view_record");
        assertThat(response.catalogMatch().saleStatus()).isEqualTo("reserved");
        assertThat(response.reason()).contains("reservada");
    }

    @Test
    @DisplayName("A sale that already ended leaves the piece as not offered")
    void endedSale() {
        listedForSale(false);
        sales.findById(12L).orElseThrow().cancel(OWNER, Instant.now());
        RecognitionResponse response = scanAs(VISITOR);
        assertThat(response.reasonCode()).isEqualTo("NOT_OFFERED");
        assertThat(response.catalogMatch().saleId()).isNull();
    }

    @Test
    @DisplayName("A piece nobody offers says so to a visitor")
    void notOffered() {
        RecognitionResponse response = scanAs(VISITOR);
        assertThat(response.reasonCode()).isEqualTo("NOT_OFFERED");
        assertThat(response.catalogMatch().ownedByMe()).isFalse();
    }

    @Test
    @DisplayName("Scanning your own piece says it is yours")
    void ownPiece() {
        RecognitionResponse response = scanAs(OWNER);
        assertThat(response.reasonCode()).isEqualTo("OWN_NOT_OFFERED");
        assertThat(response.purchaseStatus()).isEqualTo("unavailable");
        assertThat(response.suggestedAction()).isEqualTo("view_record");
        assertThat(response.catalogMatch().ownedByMe()).isTrue();
    }

    @Test
    @DisplayName("Your own piece in an open auction never invites you to bid")
    void ownAuction() {
        inOpenAuction();
        RecognitionResponse response = scanAs(OWNER);
        assertThat(response.reasonCode()).isEqualTo("OWN_OPEN_AUCTION");
        assertThat(response.purchaseStatus()).isEqualTo("available");
        assertThat(response.suggestedAction()).isEqualTo("view_record");
        assertThat(response.catalogMatch().auctionId()).isEqualTo(8L);
    }

    @Test
    @DisplayName("Someone else's piece in an open auction still invites you to bid")
    void othersAuction() {
        inOpenAuction();
        RecognitionResponse response = scanAs(VISITOR);
        assertThat(response.reasonCode()).isEqualTo("OPEN_AUCTION");
        assertThat(response.suggestedAction()).isEqualTo("place_bid");
    }

    @Test
    @DisplayName("Your own piece on sale never invites you to buy it")
    void ownSale() {
        listedForSale(false);
        RecognitionResponse response = scanAs(OWNER);
        assertThat(response.reasonCode()).isEqualTo("OWN_ON_SALE");
        assertThat(response.purchaseStatus()).isEqualTo("available");
        assertThat(response.suggestedAction()).isEqualTo("view_record");
    }

    @Test
    @DisplayName("Every new answer has a text in both languages, never the bare code")
    void everyReasonHasText() {
        for (String code : List.of("ON_SALE", "SALE_RESERVED", "OWN_OPEN_AUCTION", "OWN_ON_SALE", "OWN_NOT_OFFERED")) {
            assertThat(RecognitionReasons.describe(code, Locale.forLanguageTag("es"))).isNotEqualTo(code);
            assertThat(RecognitionReasons.describe(code, Locale.ENGLISH)).isNotEqualTo(code)
                    .isNotEqualTo(RecognitionReasons.describe(code, Locale.forLanguageTag("es")));
        }
    }
}
