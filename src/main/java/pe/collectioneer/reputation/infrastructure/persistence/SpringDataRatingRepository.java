package pe.collectioneer.reputation.infrastructure.persistence;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SpringDataRatingRepository extends JpaRepository<RatingJpaEntity, Long> {

    Optional<RatingJpaEntity> findByOperationTypeAndOperationIdAndRaterId(String operationType, Long operationId,
                                                                          Long raterId);

    List<RatingJpaEntity> findByRatedIdOrderByCreatedAtDescIdDesc(Long ratedId, Pageable page);

    /** One row: [number of ratings received, their average or null]. */
    @Query("SELECT COUNT(r), AVG(r.score) FROM RatingJpaEntity r WHERE r.ratedId = :ratedId")
    List<Object[]> summarize(@Param("ratedId") Long ratedId);
}
