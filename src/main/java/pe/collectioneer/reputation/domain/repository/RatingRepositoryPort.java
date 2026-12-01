package pe.collectioneer.reputation.domain.repository;

import pe.collectioneer.reputation.domain.model.RatedOperationType;
import pe.collectioneer.reputation.domain.model.Rating;
import pe.collectioneer.reputation.domain.model.ReputationSummary;

import java.util.List;
import java.util.Optional;

public interface RatingRepositoryPort {
    /**
     * @throws pe.collectioneer.shared.domain.ResourceConflictException RATING_DUPLICATE when this
     *         person already rated the operation, even if that was committed a moment ago
     */
    Rating save(Rating rating);

    Optional<Rating> findById(Long id);

    Optional<Rating> findByOperationAndRater(RatedOperationType type, Long operationId, Long raterId);

    /** The newest ratings the user received, at most {@code limit}. */
    List<Rating> findNewestReceived(Long ratedId, int limit);

    /** Over every rating the user received. */
    ReputationSummary summaryOf(Long ratedId);
}
