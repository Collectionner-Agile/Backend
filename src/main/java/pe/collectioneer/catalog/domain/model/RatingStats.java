package pe.collectioneer.catalog.domain.model;

import pe.collectioneer.shared.domain.BusinessRuleValidationException;

public record RatingStats(
        double averageRating,
        int totalReviews
) {
    public RatingStats {
        if (averageRating < 0.0 || averageRating > 5.0) {
            throw new BusinessRuleValidationException("La calificación promedio debe estar en el rango 0.0 a 5.0", "INVALID_RATING");
        }
        if (totalReviews < 0) {
            throw new BusinessRuleValidationException("El total de valoraciones no puede ser negativo", "INVALID_REVIEW_COUNT");
        }
    }

    public static RatingStats defaultNew() {
        return new RatingStats(5.0, 0);
    }

    public RatingStats addReview(int newRating) {
        if (newRating < 1 || newRating > 5) {
            throw new BusinessRuleValidationException("La calificación debe ser un entero entre 1 y 5", "INVALID_RATING");
        }
        int newTotal = this.totalReviews + 1;
        double newAvg = ((this.averageRating * this.totalReviews) + newRating) / newTotal;
        // Round to 2 decimals
        double roundedAvg = Math.round(newAvg * 100.0) / 100.0;
        return new RatingStats(roundedAvg, newTotal);
    }
}
