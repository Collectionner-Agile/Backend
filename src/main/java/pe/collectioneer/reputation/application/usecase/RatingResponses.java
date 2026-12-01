package pe.collectioneer.reputation.application.usecase;

import org.springframework.stereotype.Component;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.reputation.application.dto.RatingResponse;
import pe.collectioneer.reputation.domain.model.Rating;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Adds the author's current username, which is the anonymised one once the account is deleted. */
@Component
class RatingResponses {

    private final UserRepositoryPort users;

    RatingResponses(UserRepositoryPort users) {
        this.users = users;
    }

    RatingResponse of(Rating rating) {
        return of(List.of(rating)).get(0);
    }

    List<RatingResponse> of(List<Rating> ratings) {
        Map<Long, String> names = new HashMap<>();
        return ratings.stream().map(rating -> new RatingResponse(
                rating.getId(),
                rating.getOperationType().apiName(),
                rating.getOperationId(),
                rating.getScore(),
                rating.getComment(),
                rating.getRaterId(),
                names.computeIfAbsent(rating.getRaterId(), this::name),
                rating.getRatedId(),
                rating.getCreatedAt().toString(),
                rating.getUpdatedAt().toString(),
                rating.editableUntil().toString())).toList();
    }

    String name(Long userId) {
        return users.findById(userId).map(u -> u.getUsername()).orElse("collector_" + userId);
    }
}
