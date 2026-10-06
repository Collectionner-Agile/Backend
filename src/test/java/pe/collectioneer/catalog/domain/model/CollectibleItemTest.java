package pe.collectioneer.catalog.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CollectibleItemTest {

    @Test
    @DisplayName("createNew creates a valid CollectibleItem with defaults")
    void shouldCreateCollectibleSuccessfully() {
        CollectibleItem item = CollectibleItem.createNew(
                1L, 2L, "Charizard Base Set 1st Edition",
                "Mint condition shadowless holofoil",
                new BigDecimal("15000.00"),
                "Cartas TCG", 1999,
                "https://images.unsplash.com/charizard.jpg"
        );

        assertThat(item.getName()).isEqualTo("Charizard Base Set 1st Edition");
        assertThat(item.getValue()).isEqualByComparingTo("15000.00");
        assertThat(item.getCategory()).isEqualTo("Cartas TCG");
        assertThat(item.isLinkedToProcess()).isFalse();
        assertThat(item.getActiveAuctionId()).isNull();
        assertThat(item.getRatingStats().averageRating()).isEqualTo(5.0);
        assertThat(item.getRatingStats().totalReviews()).isEqualTo(0);
    }

    @Test
    @DisplayName("Should reject blank name")
    void shouldRejectBlankName() {
        assertThatThrownBy(() -> CollectibleItem.createNew(
                1L, 2L, "   ", "Desc", BigDecimal.TEN, "Cat", 2000, null))
                .isInstanceOf(BusinessRuleValidationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_COLLECTIBLE_NAME");
    }

    @Test
    @DisplayName("Should reject negative value")
    void shouldRejectNegativeValue() {
        assertThatThrownBy(() -> CollectibleItem.createNew(
                1L, 2L, "Valid Name", "Desc", new BigDecimal("-1.00"), "Cat", 2000, null))
                .isInstanceOf(BusinessRuleValidationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_COLLECTIBLE_VALUE");
    }

    @Test
    @DisplayName("linkToAuction sets linked status and activeAuctionId")
    void shouldLinkToAuction() {
        CollectibleItem item = CollectibleItem.createNew(
                1L, 2L, "Item", "Desc", BigDecimal.TEN, "Cat", 2000, null);

        item.linkToAuction(100L);
        assertThat(item.isLinkedToProcess()).isTrue();
        assertThat(item.getActiveAuctionId()).isEqualTo(100L);

        // Attempting to link again when already in process should throw exception
        assertThatThrownBy(() -> item.linkToAuction(101L))
                .isInstanceOf(BusinessRuleValidationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "ALREADY_IN_PROCESS");
    }

    @Test
    @DisplayName("unlinkFromAuction resets process state")
    void shouldUnlinkFromAuction() {
        CollectibleItem item = CollectibleItem.createNew(
                1L, 2L, "Item", "Desc", BigDecimal.TEN, "Cat", 2000, null);
        item.linkToAuction(100L);

        item.unlinkFromAuction();
        assertThat(item.isLinkedToProcess()).isFalse();
        assertThat(item.getActiveAuctionId()).isNull();
    }

    @Test
    @DisplayName("recordReview updates RatingStats atomically")
    void shouldUpdateRatingStatsOnReview() {
        CollectibleItem item = CollectibleItem.createNew(
                1L, 2L, "Item", "Desc", BigDecimal.TEN, "Cat", 2000, null);

        item.recordReview(5);
        assertThat(item.getRatingStats().totalReviews()).isEqualTo(1);
        assertThat(item.getRatingStats().averageRating()).isEqualTo(5.0);

        item.recordReview(3);
        assertThat(item.getRatingStats().totalReviews()).isEqualTo(2);
        assertThat(item.getRatingStats().averageRating()).isEqualTo(4.0);
    }

    @Test
    @DisplayName("addMediaAsset appends to media list and sets primary image if null")
    void shouldAddMediaAsset() {
        CollectibleItem item = CollectibleItem.createNew(
                1L, 2L, "Item", "Desc", BigDecimal.TEN, "Cat", 2000, null);

        MediaAsset asset = MediaAsset.create(1L, 2L, "image.png", "https://cloud.com/image.png", "image/png");
        item.addMediaAsset(asset);

        assertThat(item.getMediaAssets()).hasSize(1);
        assertThat(item.getPrimaryImageUrl()).isEqualTo("https://cloud.com/image.png");
    }
}
