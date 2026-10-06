package pe.collectioneer.auction.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuctionTest {

    @Test
    @DisplayName("createNew initializes auction correctly with starting price")
    void shouldCreateAuctionSuccessfully() {
        Instant deadline = Instant.now().plus(7, ChronoUnit.DAYS);
        Auction auction = Auction.createNew(10L, 2L, 5L, new BigDecimal("500.00"), deadline);

        assertThat(auction.getCollectibleId()).isEqualTo(10L);
        assertThat(auction.getAuctioneerId()).isEqualTo(5L);
        assertThat(auction.getStartingPrice()).isEqualByComparingTo("500.00");
        assertThat(auction.getCurrentHighestBid()).isEqualByComparingTo("500.00");
        assertThat(auction.getBidCount()).isZero();
        assertThat(auction.isOpen()).isTrue();
        assertThat(auction.getBids()).isEmpty();
    }

    @Test
    @DisplayName("Should reject starting price <= 0")
    void shouldRejectNonPositiveStartingPrice() {
        Instant deadline = Instant.now().plus(7, ChronoUnit.DAYS);
        assertThatThrownBy(() -> Auction.createNew(10L, 2L, 5L, BigDecimal.ZERO, deadline))
                .isInstanceOf(BusinessRuleValidationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_STARTING_PRICE");
    }

    @Test
    @DisplayName("Should reject past deadline")
    void shouldRejectPastDeadline() {
        Instant pastDeadline = Instant.now().minus(1, ChronoUnit.DAYS);
        assertThatThrownBy(() -> Auction.createNew(10L, 2L, 5L, new BigDecimal("100.00"), pastDeadline))
                .isInstanceOf(BusinessRuleValidationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_AUCTION_DEADLINE");
    }

    @Test
    @DisplayName("placeBid should register valid bid and update auction state")
    void shouldPlaceValidBid() {
        Instant deadline = Instant.now().plus(7, ChronoUnit.DAYS);
        Auction auction = Auction.createNew(10L, 2L, 5L, new BigDecimal("500.00"), deadline);
        auction.setId(1L);

        Bid bid1 = auction.placeBid(6L, new BigDecimal("550.00"), Instant.now());
        assertThat(auction.getCurrentHighestBid()).isEqualByComparingTo("550.00");
        assertThat(auction.getBidCount()).isEqualTo(1);
        assertThat(auction.getBids()).hasSize(1);
        assertThat(bid1.getAmount()).isEqualByComparingTo("550.00");

        Bid bid2 = auction.placeBid(7L, new BigDecimal("600.00"), Instant.now());
        assertThat(auction.getCurrentHighestBid()).isEqualByComparingTo("600.00");
        assertThat(auction.getBidCount()).isEqualTo(2);
        assertThat(auction.getBids().get(0)).isEqualTo(bid2); // Newest first
    }

    @Test
    @DisplayName("placeBid forbids auctioneer from bidding on own auction")
    void shouldForbidSelfBidding() {
        Instant deadline = Instant.now().plus(7, ChronoUnit.DAYS);
        Auction auction = Auction.createNew(10L, 2L, 5L, new BigDecimal("500.00"), deadline);

        assertThatThrownBy(() -> auction.placeBid(5L, new BigDecimal("600.00"), Instant.now()))
                .isInstanceOf(BusinessRuleValidationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "SELF_BIDDING_FORBIDDEN");
    }

    @Test
    @DisplayName("placeBid forbids bid amount less than or equal to current highest bid")
    void shouldRejectBidBelowCurrent() {
        Instant deadline = Instant.now().plus(7, ChronoUnit.DAYS);
        Auction auction = Auction.createNew(10L, 2L, 5L, new BigDecimal("500.00"), deadline);
        auction.placeBid(6L, new BigDecimal("550.00"), Instant.now());

        // Bid equal to current highest
        assertThatThrownBy(() -> auction.placeBid(7L, new BigDecimal("550.00"), Instant.now()))
                .isInstanceOf(BusinessRuleValidationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "BID_AMOUNT_TOO_LOW");

        // Bid lower than current highest
        assertThatThrownBy(() -> auction.placeBid(7L, new BigDecimal("520.00"), Instant.now()))
                .isInstanceOf(BusinessRuleValidationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "BID_AMOUNT_TOO_LOW");
    }

    @Test
    @DisplayName("placeBid rejects bids on expired or closed auctions")
    void shouldRejectBidOnClosedOrExpiredAuction() {
        Instant deadline = Instant.now().plus(1, ChronoUnit.HOURS);
        Auction auction = Auction.createNew(10L, 2L, 5L, new BigDecimal("500.00"), deadline);

        // Bidding after deadline
        Instant afterDeadline = deadline.plus(1, ChronoUnit.MINUTES);
        assertThatThrownBy(() -> auction.placeBid(6L, new BigDecimal("600.00"), afterDeadline))
                .isInstanceOf(BusinessRuleValidationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "AUCTION_CLOSED");

        // Bidding after manual close
        auction.closeAuction();
        assertThatThrownBy(() -> auction.placeBid(6L, new BigDecimal("600.00"), Instant.now()))
                .isInstanceOf(BusinessRuleValidationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "AUCTION_CLOSED");
    }
}
