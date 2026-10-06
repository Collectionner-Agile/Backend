package pe.collectioneer.social.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReviewTest {

    @Test
    @DisplayName("create creates a valid Review with valid rating and content")
    void shouldCreateReviewSuccessfully() {
        Review review = Review.create(1L, 2L, 5, "Excelente pieza de colección, 100% auténtica.");

        assertThat(review.getCollectibleId()).isEqualTo(1L);
        assertThat(review.getReviewerId()).isEqualTo(2L);
        assertThat(review.getRating()).isEqualTo(5);
        assertThat(review.getContent()).isEqualTo("Excelente pieza de colección, 100% auténtica.");
        assertThat(review.getCreatedAt()).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 6, 10})
    @DisplayName("Review ratings outside [1, 5] should throw BusinessRuleValidationException")
    void shouldRejectInvalidRatings(int invalidRating) {
        assertThatThrownBy(() -> Review.create(1L, 2L, invalidRating, "Contenido válido"))
                .isInstanceOf(BusinessRuleValidationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_RATING");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    @DisplayName("Blank review content should throw BusinessRuleValidationException")
    void shouldRejectBlankContent(String blankContent) {
        assertThatThrownBy(() -> Review.create(1L, 2L, 4, blankContent))
                .isInstanceOf(BusinessRuleValidationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_REVIEW_CONTENT");
    }
}
