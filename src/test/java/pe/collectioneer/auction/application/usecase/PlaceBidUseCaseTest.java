package pe.collectioneer.auction.application.usecase;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import pe.collectioneer.auction.application.dto.BidResponse;
import pe.collectioneer.auction.application.dto.PostBidRequest;
import pe.collectioneer.auction.domain.model.Auction;
import pe.collectioneer.auction.domain.model.Bid;
import pe.collectioneer.auction.domain.repository.AuctionRepositoryPort;
import pe.collectioneer.auction.domain.repository.BidRepositoryPort;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.infrastructure.security.UserPrincipal;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PlaceBidUseCaseTest {

    @Mock
    private AuctionRepositoryPort auctionRepository;

    @Mock
    private BidRepositoryPort bidRepository;

    @Mock
    private UserRepositoryPort userRepository;

    private PlaceBidUseCase placeBidUseCase;

    @BeforeEach
    void setUp() {
        placeBidUseCase = new PlaceBidUseCase(auctionRepository, bidRepository, userRepository);

        UserPrincipal principal = new UserPrincipal(99L, "bidder_bob", "bob@example.com", "pass", "ROLE_USER");
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("PlaceBidUseCase successfully places bid and saves auction state")
    void shouldPlaceBidSuccessfully() {
        Instant futureDeadline = Instant.now().plus(5, ChronoUnit.DAYS);
        Auction auction = Auction.createNew(10L, 1L, 5L, new BigDecimal("100.00"), futureDeadline);
        auction.setId(100L);

        when(auctionRepository.findById(100L)).thenReturn(Optional.of(auction));
        when(auctionRepository.save(any(Auction.class))).thenAnswer(i -> i.getArgument(0));
        when(bidRepository.save(any(Bid.class))).thenAnswer(i -> {
            Bid b = i.getArgument(0);
            b.setId(1L);
            return b;
        });

        UserAccount user = UserAccount.createNew("bidder_bob", "bob@example.com", "hash", "Bob Builder");
        when(userRepository.findById(99L)).thenReturn(Optional.of(user));

        PostBidRequest request = new PostBidRequest(100L, new BigDecimal("150.00"), 99L);
        BidResponse response = placeBidUseCase.execute(request);

        assertThat(response.amount()).isEqualByComparingTo("150.00");
        assertThat(response.bidderName()).isEqualTo("bidder_bob");
        assertThat(auction.getCurrentHighestBid()).isEqualByComparingTo("150.00");
        assertThat(auction.getBidCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("PlaceBidUseCase throws EntityNotFoundException for non-existent auction")
    void shouldThrowWhenAuctionNotFound() {
        when(auctionRepository.findById(999L)).thenReturn(Optional.empty());

        PostBidRequest request = new PostBidRequest(999L, new BigDecimal("150.00"), 99L);
        assertThatThrownBy(() -> placeBidUseCase.execute(request))
                .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    @DisplayName("PlaceBidUseCase propagates domain BusinessRuleValidationException when bid is too low")
    void shouldPropagateDomainExceptionWhenBidTooLow() {
        Instant futureDeadline = Instant.now().plus(5, ChronoUnit.DAYS);
        Auction auction = Auction.createNew(10L, 1L, 5L, new BigDecimal("100.00"), futureDeadline);
        auction.setId(100L);

        when(auctionRepository.findById(100L)).thenReturn(Optional.of(auction));

        PostBidRequest request = new PostBidRequest(100L, new BigDecimal("50.00"), 99L);
        assertThatThrownBy(() -> placeBidUseCase.execute(request))
                .isInstanceOf(BusinessRuleValidationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "BID_AMOUNT_TOO_LOW");
    }
}
