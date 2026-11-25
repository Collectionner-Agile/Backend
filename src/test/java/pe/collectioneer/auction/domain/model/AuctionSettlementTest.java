package pe.collectioneer.auction.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuctionSettlementTest {

    private static final Instant DEADLINE = Instant.parse("2026-11-20T18:00:00Z");

    /** A stored auction, as the repository rebuilds it (its deadline may be in the past). */
    private static Auction stored(List<Bid> bids) {
        BigDecimal top = bids.stream().map(Bid::getAmount).max(BigDecimal::compareTo).orElse(new BigDecimal("100.00"));
        return new Auction(1L, 10L, 2L, 5L, new BigDecimal("100.00"), top, bids.size(), DEADLINE, true, 3L,
                bids, DEADLINE.minus(3, ChronoUnit.DAYS), DEADLINE.minus(1, ChronoUnit.HOURS));
    }

    private static Bid bid(long bidder, String amount, Instant at) {
        return new Bid(null, 1L, bidder, new BigDecimal(amount), at);
    }

    @Test
    @DisplayName("Stored auctions past their deadline load; only creating one requires a future deadline")
    void restoreExpired() {
        Auction auction = stored(List.of());
        assertThat(auction.getDeadline()).isBefore(Instant.now());
        assertThatThrownBy(() -> Auction.createNew(10L, 2L, 5L, new BigDecimal("100.00"), DEADLINE))
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_AUCTION_DEADLINE");
    }

    @Test
    @DisplayName("The highest bid wins; the result is fixed with the closing time")
    void soldToHighestBidder() {
        Auction auction = stored(List.of(
                bid(8L, "180.00", DEADLINE.minus(5, ChronoUnit.MINUTES)),
                bid(7L, "150.00", DEADLINE.minus(1, ChronoUnit.HOURS)),
                bid(8L, "120.00", DEADLINE.minus(2, ChronoUnit.HOURS))));
        Instant now = DEADLINE.plusSeconds(30);

        assertThat(auction.settle(now)).isEqualTo(AuctionOutcome.SOLD);
        assertThat(auction.isOpen()).isFalse();
        assertThat(auction.getClosedAt()).isEqualTo(now);
        assertThat(auction.getWinnerId()).isEqualTo(8L);
        assertThat(auction.getWinningBid()).isEqualByComparingTo("180.00");
        assertThat(auction.bidderIds()).containsExactly(8L, 7L);
    }

    @Test
    @DisplayName("Of two equal bids the earlier one wins")
    void earliestOfEqualBids() {
        Auction auction = stored(List.of(
                bid(9L, "200.00", DEADLINE.minus(1, ChronoUnit.MINUTES)),
                bid(7L, "200.00", DEADLINE.minus(10, ChronoUnit.MINUTES))));
        auction.settle(DEADLINE.plusSeconds(1));
        assertThat(auction.getWinnerId()).isEqualTo(7L);
    }

    @Test
    @DisplayName("Without bids the piece is unsold and nobody wins")
    void unsold() {
        Auction auction = stored(List.of());
        assertThat(auction.settle(DEADLINE.plusSeconds(1))).isEqualTo(AuctionOutcome.UNSOLD);
        assertThat(auction.getWinnerId()).isNull();
        assertThat(auction.getWinningBid()).isNull();
        assertThat(auction.isOpen()).isFalse();
    }

    @Test
    @DisplayName("Not before the deadline, and only once")
    void guards() {
        Auction auction = stored(List.of());
        assertThatThrownBy(() -> auction.settle(DEADLINE))
                .isInstanceOf(BusinessRuleValidationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "AUCTION_NOT_EXPIRED");
        assertThat(auction.acceptsBidsAt(DEADLINE)).isTrue();
        assertThat(auction.acceptsBidsAt(DEADLINE.plusMillis(1))).isFalse();

        auction.settle(DEADLINE.plusSeconds(1));
        assertThatThrownBy(() -> auction.settle(DEADLINE.plusSeconds(2)))
                .hasFieldOrPropertyWithValue("errorCode", "AUCTION_ALREADY_CLOSED");
    }
}
