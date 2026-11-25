package pe.collectioneer.recognition.application.usecase;

import org.springframework.stereotype.Service;
import pe.collectioneer.recognition.application.dto.RecognitionHistoryResponse;
import pe.collectioneer.recognition.domain.model.AnalysisPage;
import pe.collectioneer.recognition.domain.model.RecognitionAnalysis;
import pe.collectioneer.recognition.domain.model.RecognitionFeedback;
import pe.collectioneer.recognition.domain.repository.RecognitionAnalysisRepositoryPort;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** A page of the caller's own analyses; another user's analyses are never reachable here. */
@Service
public class GetRecognitionHistoryUseCase {

    public static final int MAX_PAGE_SIZE = 50;

    private final RecognitionAnalysisRepositoryPort analyses;

    public GetRecognitionHistoryUseCase(RecognitionAnalysisRepositoryPort analyses) {
        this.analyses = analyses;
    }

    public RecognitionHistoryResponse execute(Long userId, int page, int size) {
        if (page < 0 || page > 10_000 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessRuleValidationException(
                    "page debe ser >= 0 y size entre 1 y " + MAX_PAGE_SIZE + ".", "INVALID_PAGE");
        }
        AnalysisPage result = analyses.findByUser(userId, page, size);
        List<RecognitionAnalysis> pageRows = result.items();
        List<UUID> ids = pageRows.stream().map(RecognitionAnalysis::id).toList();
        Map<UUID, RecognitionFeedback> feedback = analyses.findFeedback(ids);
        Set<UUID> withPhoto = analyses.findWithTrainingImage(ids);
        return new RecognitionHistoryResponse(
                pageRows.stream()
                        .map(a -> RecognitionHistoryResponse.Item.from(a, feedback.get(a.id()), withPhoto.contains(a.id())))
                        .toList(),
                page,
                size,
                result.hasMore());
    }
}
