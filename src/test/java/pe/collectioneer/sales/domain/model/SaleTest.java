package pe.collectioneer.sales.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.DomainException;
import pe.collectioneer.shared.domain.ResourceConflictException;
import pe.collectioneer.shared.domain.UnauthorizedOperationException;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SaleTest {

    private static final Long SELLER = 1L;
    private static final Long BUYER = 2L;
    private static final Long STRANGER = 3L;
    private static final Instant NOW = Instant.parse("2026-11-26T15:00:00Z");

    private static Sale active() {
        Sale sale = Sale.list(10L, SELLER, new BigDecimal("250.00"), NOW);
        sale.setId(5L);
        return sale;
    }

    private static Sale reserved() {
        Sale sale = active();
        sale.purchase(BUYER, NOW);
        return sale;
    }

    private static String code(Throwable ex) {
        return ((DomainException) ex).getErrorCode();
    }

    @Nested
    @DisplayName("Listing")
    class Listing {
        @Test
        void startsActiveWithoutBuyer() {
            Sale sale = active();
            assertThat(sale.getStatus()).isEqualTo(SaleStatus.ACTIVE);
            assertThat(sale.getBuyerId()).isNull();
            assertThat(sale.getStatus().apiName()).isEqualTo("active");
        }

        @Test
        void rejectsZeroNegativeOrOverPrecisePrices() {
            assertThatThrownBy(() -> Sale.list(10L, SELLER, BigDecimal.ZERO, NOW))
                    .satisfies(ex -> assertThat(code(ex)).isEqualTo("INVALID_SALE_PRICE"));
            assertThatThrownBy(() -> Sale.list(10L, SELLER, new BigDecimal("-1"), NOW))
                    .satisfies(ex -> assertThat(code(ex)).isEqualTo("INVALID_SALE_PRICE"));
            assertThatThrownBy(() -> Sale.list(10L, SELLER, new BigDecimal("1.005"), NOW))
                    .satisfies(ex -> assertThat(code(ex)).isEqualTo("INVALID_SALE_PRICE"));
            assertThatThrownBy(() -> Sale.list(10L, SELLER, null, NOW))
                    .satisfies(ex -> assertThat(code(ex)).isEqualTo("INVALID_SALE_PRICE"));
        }
    }

    @Nested
    @DisplayName("HU05 purchase")
    class Purchase {
        @Test
        @DisplayName("E1: buying an active sale reserves the piece for the buyer")
        void reservesForBuyer() {
            Sale sale = reserved();
            assertThat(sale.getStatus()).isEqualTo(SaleStatus.RESERVED);
            assertThat(sale.getBuyerId()).isEqualTo(BUYER);
            assertThat(sale.getReservedAt()).isEqualTo(NOW);
        }

        @Test
        @DisplayName("E2: a sale already taken, finished or withdrawn is not available")
        void notAvailable() {
            Sale taken = reserved();
            assertThatThrownBy(() -> taken.purchase(STRANGER, NOW))
                    .isInstanceOf(ResourceConflictException.class)
                    .satisfies(ex -> assertThat(code(ex)).isEqualTo("SALE_NOT_AVAILABLE"));

            Sale withdrawn = active();
            withdrawn.cancel(SELLER, NOW);
            assertThatThrownBy(() -> withdrawn.purchase(BUYER, NOW))
                    .satisfies(ex -> assertThat(code(ex)).isEqualTo("SALE_NOT_AVAILABLE"));
        }

        @Test
        @DisplayName("E3: nobody buys their own listing")
        void notOwn() {
            Sale sale = active();
            assertThatThrownBy(() -> sale.purchase(SELLER, NOW))
                    .isInstanceOf(BusinessRuleValidationException.class)
                    .satisfies(ex -> assertThat(code(ex)).isEqualTo("SELF_PURCHASE_FORBIDDEN"));
            assertThat(sale.getStatus()).isEqualTo(SaleStatus.ACTIVE);
        }
    }

    @Nested
    @DisplayName("Closing the operation")
    class Closing {
        @Test
        @DisplayName("Completes only with both confirmations, in either order")
        void bothConfirmations() {
            Sale sellerFirst = reserved();
            assertThat(sellerFirst.confirmDelivery(SELLER, NOW)).isFalse();
            assertThat(sellerFirst.getStatus()).isEqualTo(SaleStatus.RESERVED);
            assertThat(sellerFirst.confirmReceipt(BUYER, NOW.plusSeconds(60))).isTrue();
            assertThat(sellerFirst.getStatus()).isEqualTo(SaleStatus.COMPLETED);
            assertThat(sellerFirst.getCompletedAt()).isEqualTo(NOW.plusSeconds(60));

            Sale buyerFirst = reserved();
            assertThat(buyerFirst.confirmReceipt(BUYER, NOW)).isFalse();
            assertThat(buyerFirst.confirmDelivery(SELLER, NOW)).isTrue();
        }

        @Test
        @DisplayName("Repeating a confirmation keeps the first time and changes nothing")
        void idempotent() {
            Sale sale = reserved();
            sale.confirmDelivery(SELLER, NOW);
            sale.confirmDelivery(SELLER, NOW.plusSeconds(600));
            assertThat(sale.getSellerConfirmedAt()).isEqualTo(NOW);
            assertThat(sale.getStatus()).isEqualTo(SaleStatus.RESERVED);
        }

        @Test
        @DisplayName("Each side confirms only its own step")
        void ownStepOnly() {
            Sale sale = reserved();
            assertThatThrownBy(() -> sale.confirmDelivery(BUYER, NOW)).isInstanceOf(UnauthorizedOperationException.class);
            assertThatThrownBy(() -> sale.confirmReceipt(SELLER, NOW)).isInstanceOf(UnauthorizedOperationException.class);
            assertThatThrownBy(() -> sale.confirmReceipt(STRANGER, NOW)).isInstanceOf(UnauthorizedOperationException.class);
        }

        @Test
        @DisplayName("Nothing to confirm before a purchase or after the end")
        void onlyWhileReserved() {
            assertThatThrownBy(() -> active().confirmDelivery(SELLER, NOW))
                    .satisfies(ex -> assertThat(code(ex)).isEqualTo("SALE_NOT_RESERVED"));
            Sale done = reserved();
            done.confirmDelivery(SELLER, NOW);
            done.confirmReceipt(BUYER, NOW);
            assertThatThrownBy(() -> done.confirmReceipt(BUYER, NOW))
                    .satisfies(ex -> assertThat(code(ex)).isEqualTo("SALE_NOT_RESERVED"));
        }
    }

    @Nested
    @DisplayName("Cancelling")
    class Cancelling {
        @Test
        void sellerWithdrawsActive() {
            Sale sale = active();
            sale.cancel(SELLER, NOW);
            assertThat(sale.getStatus()).isEqualTo(SaleStatus.CANCELLED);
            assertThat(sale.getCancelledBy()).isEqualTo(SELLER);
        }

        @Test
        void othersCannotWithdrawActive() {
            assertThatThrownBy(() -> active().cancel(BUYER, NOW)).isInstanceOf(UnauthorizedOperationException.class);
        }

        @Test
        void eitherSideCallsOffReservationBeforeConfirming() {
            Sale byBuyer = reserved();
            byBuyer.cancel(BUYER, NOW);
            assertThat(byBuyer.getStatus()).isEqualTo(SaleStatus.CANCELLED);

            Sale bySeller = reserved();
            bySeller.cancel(SELLER, NOW);
            assertThat(bySeller.getStatus()).isEqualTo(SaleStatus.CANCELLED);

            assertThatThrownBy(() -> reserved().cancel(STRANGER, NOW)).isInstanceOf(UnauthorizedOperationException.class);
        }

        @Test
        void noCancellingOnceAConfirmationExists() {
            Sale sale = reserved();
            sale.confirmDelivery(SELLER, NOW);
            assertThatThrownBy(() -> sale.cancel(BUYER, NOW))
                    .satisfies(ex -> assertThat(code(ex)).isEqualTo("SALE_CONFIRMATION_STARTED"));
        }

        @Test
        void finishedSalesStayFinished() {
            Sale sale = active();
            sale.cancel(SELLER, NOW);
            assertThatThrownBy(() -> sale.cancel(SELLER, NOW))
                    .satisfies(ex -> assertThat(code(ex)).isEqualTo("SALE_NOT_CANCELLABLE"));
        }
    }
}
