package pe.collectioneer.shared.domain;

/** A collector was rated for an operation (published inside its transaction). */
public record RatingReceived(Long ratingId, Long raterId, Long ratedId, int score) {
}
