package pe.collectioneer.recognition.application.usecase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import pe.collectioneer.auction.domain.repository.AuctionRepositoryPort;
import pe.collectioneer.catalog.domain.repository.CategoryRepositoryPort;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.catalog.domain.service.CategoryResolver;
import pe.collectioneer.recognition.domain.model.RecognitionAnalysis;
import pe.collectioneer.recognition.domain.model.VisualIdentification;
import pe.collectioneer.recognition.domain.repository.VisionModelPort;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RecognitionRecordingTest {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0, 1, 1};

    private final VisionModelPort vision = mock(VisionModelPort.class);
    private final RecognitionAnalysisRecorder recorder = mock(RecognitionAnalysisRecorder.class);
    private final RecognizeProductUseCase useCase;

    RecognitionRecordingTest() {
        CollectibleRepositoryPort collectibles = mock(CollectibleRepositoryPort.class);
        AuctionRepositoryPort auctions = mock(AuctionRepositoryPort.class);
        when(collectibles.findDistinctCategories()).thenReturn(List.of());
        when(vision.isConfigured()).thenReturn(true);
        when(vision.identify(any(), any(), anyList(), any())).thenReturn(new VisualIdentification(
                true, true, "Game Boy", "handheld", null, "Nintendo", "DMG-01",
                List.of(), List.of(), 0.8, List.of(), List.of(), true, "gemini-test"));
        RecognitionRateLimiter limiter = mock(RecognitionRateLimiter.class);
        when(limiter.acquire(any())).thenReturn(new RecognitionRateLimiter.Permit(1L));
        RecognitionResultCache cache = mock(RecognitionResultCache.class);
        when(cache.get(any(), any())).thenReturn(Optional.empty());
        CategoryRepositoryPort categories = mock(CategoryRepositoryPort.class);
        when(categories.resolver()).thenReturn(new CategoryResolver(List.of()));
        useCase = new RecognizeProductUseCase(vision, collectibles, categories, auctions,
                mock(pe.collectioneer.sales.domain.repository.SaleRepositoryPort.class), limiter, cache, recorder, 5_242_880);
    }

    @Test
    @DisplayName("The analysis is recorded with the consent the app sent")
    void recordsWithConsent() {
        var response = useCase.execute(7L, JPEG, null, Locale.ROOT, true);
        ArgumentCaptor<RecognitionAnalysis> captor = ArgumentCaptor.forClass(RecognitionAnalysis.class);
        verify(recorder).record(captor.capture(), eq(JPEG), eq("image/jpeg"));
        assertThat(captor.getValue().id().toString()).isEqualTo(response.analysisId());
        assertThat(captor.getValue().userId()).isEqualTo(7L);
        assertThat(captor.getValue().trainingConsent()).isTrue();
    }

    @Test
    @DisplayName("A failure while recording never fails the user's analysis")
    void recordingFailureIsSwallowed() {
        doThrow(new IllegalStateException("database down")).when(recorder).record(any(), any(), any());
        var response = useCase.execute(7L, JPEG, null, Locale.ROOT, false);
        assertThat(response.productName()).isEqualTo("Game Boy");
    }

    @Test
    @DisplayName("Free-text model output is capped to the column sizes")
    void longModelOutputIsCapped() {
        RecognitionAnalysis analysis = new RecognitionAnalysis(UUID.randomUUID(), 1L, true, "n".repeat(400),
                "c".repeat(300), null, "b".repeat(121), "m", null, null, "not_in_catalog", "v".repeat(90),
                false, null, Instant.now());
        assertThat(analysis.productName()).hasSize(255);
        assertThat(analysis.category()).hasSize(120);
        assertThat(analysis.brand()).hasSize(120);
        assertThat(analysis.model()).isEqualTo("m");
        assertThat(analysis.modelVersion()).hasSize(80);
    }
}
