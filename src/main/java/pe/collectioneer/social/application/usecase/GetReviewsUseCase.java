package pe.collectioneer.social.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.social.application.dto.ReviewResponse;
import pe.collectioneer.social.domain.model.Review;
import pe.collectioneer.social.domain.repository.ReviewRepositoryPort;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class GetReviewsUseCase {

    private final ReviewRepositoryPort reviewRepository;
    private final UserRepositoryPort userRepository;

    public GetReviewsUseCase(ReviewRepositoryPort reviewRepository, UserRepositoryPort userRepository) {
        this.reviewRepository = reviewRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public List<ReviewResponse> execute(Long collectibleId) {
        List<Review> reviews = reviewRepository.findByCollectibleId(collectibleId);

        Map<Long, String> userNames = reviews.stream()
                .map(Review::getReviewerId)
                .distinct()
                .collect(Collectors.toMap(
                        id -> id,
                        id -> userRepository.findById(id).map(UserAccount::getUsername).orElse("collector_" + id)
                ));

        return reviews.stream()
                .map(r -> ReviewResponse.fromDomain(r, userNames.get(r.getReviewerId())))
                .toList();
    }
}
