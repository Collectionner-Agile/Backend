package pe.collectioneer.notification.application.usecase;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.notification.domain.model.Notification;
import pe.collectioneer.notification.domain.repository.NotificationRepositoryPort;
import pe.collectioneer.shared.domain.AuctionClosed;
import pe.collectioneer.shared.domain.BidPlaced;
import pe.collectioneer.shared.domain.ExchangeChanged;
import pe.collectioneer.shared.domain.RatingReceived;
import pe.collectioneer.shared.domain.SaleChanged;
import pe.collectioneer.social.domain.repository.UserListRepositoryPort;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * Writes in-app notifications where things happen: bids (outbid, new bid on my auction, new bid
 * on an auction I watch) and auction results (won, lost, sold, unsold, ended). Queued after the
 * triggering transaction commits; the writes get their own transaction (the repository's), and a
 * failure is logged and never undoes the bid or the settlement.
 *
 * <p>Written by a single background thread, never in the after-commit callback itself: there the
 * committed transaction still holds its pooled connection, so writing would need a second one, and
 * a few simultaneous bids could exhaust a small pool waiting for each other. One thread also keeps
 * the notifications in the order of their events and uses at most one connection at a time.
 */
@Service
public class NotificationProducer {

    private static final Logger log = LoggerFactory.getLogger(NotificationProducer.class);
    private static final String AUCTION = "auction";
    private static final String SALE = "sale";
    private static final String EXCHANGE = "exchange";
    private static final String PROFILE = "profile";
    /** Batches waiting to be written; beyond this (database unreachable) they are dropped and logged. */
    private static final int QUEUE_CAPACITY = 1_000;
    private static final Duration SHUTDOWN_WAIT = Duration.ofSeconds(10);

    private final ThreadPoolExecutor writer = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(QUEUE_CAPACITY), Thread.ofPlatform().name("notification-writer").factory());

    private final NotificationRepositoryPort notifications;
    private final CollectibleRepositoryPort collectibles;
    private final UserRepositoryPort users;
    private final UserListRepositoryPort watchlist;

    public NotificationProducer(
            NotificationRepositoryPort notifications,
            CollectibleRepositoryPort collectibles,
            UserRepositoryPort users,
            @Qualifier("watchlistRepository") UserListRepositoryPort watchlist) {
        this.notifications = notifications;
        this.collectibles = collectibles;
        this.users = users;
        this.watchlist = watchlist;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onBidPlaced(BidPlaced event) {
        enqueue("Bid", AUCTION, event.auctionId(), () -> forBid(event));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onAuctionClosed(AuctionClosed event) {
        enqueue("Result", AUCTION, event.auctionId(), () -> forResult(event));
    }

    /**
     * Waits until everything queued before this call has been written (or has failed and been
     * logged). False if that did not happen in time.
     */
    public boolean awaitPending(Duration timeout) throws InterruptedException {
        try {
            // One thread, first in first out: this empty task runs after all earlier ones.
            writer.submit(() -> { }).get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            return true;
        } catch (ExecutionException | TimeoutException | RejectedExecutionException ex) {
            return false;
        }
    }

    @PreDestroy
    void shutdown() {
        writer.shutdown();
        try {
            if (!writer.awaitTermination(SHUTDOWN_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
                log.warn("Shutting down with {} notification batches not written", writer.shutdownNow().size());
            }
        } catch (InterruptedException ex) {
            writer.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private void enqueue(String kind, String target, Long targetId, Supplier<List<Notification>> batch) {
        try {
            writer.execute(() -> {
                try {
                    notifications.saveAll(batch.get());
                } catch (RuntimeException ex) {
                    log.warn("{} notifications for {} {} not written: {}", kind, target, targetId, ex.getClass().getSimpleName());
                }
            });
        } catch (RejectedExecutionException ex) {
            log.warn("{} notifications for {} {} not written: queue full or shutting down", kind, target, targetId);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onSaleChanged(SaleChanged event) {
        enqueue("Sale", SALE, event.saleId(), () -> forSale(event));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onExchangeChanged(ExchangeChanged event) {
        enqueue("Exchange", EXCHANGE, event.exchangeId(), () -> forExchange(event));
    }

    /** Tells the side of the exchange that did not cause the change. */
    List<Notification> forExchange(ExchangeChanged event) {
        String offered = event.offeredName();
        String requested = event.requestedName();
        return List.of(switch (event.kind()) {
            case PROPOSED -> exchangeNotice(event, event.recipientId(), "EXCHANGE_PROPOSED",
                    "Te proponen un intercambio por «" + requested + "»",
                    handle(event.proposerId()) + " ofrece «" + offered + "». Acepta o rechaza la propuesta.");
            case ACCEPTED -> exchangeNotice(event, event.proposerId(), "EXCHANGE_ACCEPTED",
                    "Aceptaron tu intercambio: «" + requested + "»",
                    handle(event.recipientId()) + " aceptó. «" + requested + "» pasó a tu colección y «"
                            + offered + "» a la suya. Coordinen la entrega.");
            case REJECTED -> exchangeNotice(event, event.proposerId(), "EXCHANGE_REJECTED",
                    "Rechazaron tu intercambio por «" + requested + "»",
                    handle(event.recipientId()) + " rechazó la propuesta. «" + offered + "» vuelve a estar disponible.");
            case WITHDRAWN -> exchangeNotice(event, event.recipientId(), "EXCHANGE_CANCELLED",
                    "Se canceló un intercambio por «" + requested + "»",
                    handle(event.proposerId()) + " retiró su propuesta.");
            case PIECE_UNAVAILABLE -> exchangeNotice(event, event.proposerId(), "EXCHANGE_CANCELLED",
                    "Se canceló tu intercambio por «" + requested + "»",
                    "Esa pieza ya no está disponible. «" + offered + "» vuelve a estar disponible.");
            case PROPOSER_LEFT -> exchangeNotice(event, event.recipientId(), "EXCHANGE_CANCELLED",
                    "Se canceló un intercambio por «" + requested + "»",
                    "Quien lo propuso eliminó su cuenta.");
            case RECIPIENT_LEFT -> exchangeNotice(event, event.proposerId(), "EXCHANGE_CANCELLED",
                    "Se canceló tu intercambio por «" + requested + "»",
                    "La otra persona eliminó su cuenta. «" + offered + "» vuelve a estar disponible.");
        });
    }

    private static Notification exchangeNotice(ExchangeChanged event, Long userId, String type, String title, String body) {
        return Notification.about(userId, type, title, body, EXCHANGE, event.exchangeId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onRatingReceived(RatingReceived event) {
        enqueue("Rating", PROFILE, event.ratedId(), () -> List.of(Notification.about(event.ratedId(), "RATING_RECEIVED",
                "Recibiste una calificación",
                handle(event.raterId()) + " te calificó con " + event.score() + " de 5.", PROFILE, event.ratedId())));
    }

    private String handle(Long userId) {
        return users.findById(userId).map(u -> "@" + u.getUsername()).orElse("Un coleccionista");
    }

    /** Tells the other side of the sale what just happened and what is left for them to do. */
    List<Notification> forSale(SaleChanged event) {
        String piece = piece(event.collectibleId());
        String amount = TransactionalEmails.soles(event.price());
        String buyer = event.buyerId() == null ? "Un coleccionista"
                : users.findById(event.buyerId()).map(u -> "@" + u.getUsername()).orElse("Un coleccionista");
        List<Notification> out = new ArrayList<>();
        switch (event.kind()) {
            case PURCHASED -> addIfPresent(out, event.sellerId(), "SALE_PURCHASED", "Compraron «" + piece + "»",
                    buyer + " la reservó por " + amount + ". Coordina la entrega y confírmala en la app.", event.saleId());
            case DELIVERY_CONFIRMED -> addIfPresent(out, event.buyerId(), "SALE_DELIVERED", "«" + piece + "» va en camino",
                    "Quien vende confirmó la entrega. Cuando la recibas, confirma la recepción.", event.saleId());
            case RECEIPT_CONFIRMED -> addIfPresent(out, event.sellerId(), "SALE_RECEIVED", "Recibieron «" + piece + "»",
                    buyer + " confirmó la recepción. Falta que confirmes la entrega.", event.saleId());
            case COMPLETED -> {
                addIfPresent(out, event.sellerId(), "SALE_COMPLETED", "Venta completada: «" + piece + "»",
                        "Ambas partes confirmaron. La operación quedó cerrada por " + amount + ".", event.saleId());
                addIfPresent(out, event.buyerId(), "SALE_COMPLETED", "«" + piece + "» ya es tuya",
                        "Ambas partes confirmaron. La pieza pasó a tu colección.", event.saleId());
            }
            case CANCELLED -> {
                Long other = event.actorId() != null && event.actorId().equals(event.sellerId()) ? event.buyerId() : event.sellerId();
                addIfPresent(out, other, "SALE_CANCELLED", "Se anuló la compra de «" + piece + "»",
                        "La otra parte anuló la operación antes de confirmar la entrega.", event.saleId());
            }
            case ACCOUNT_CLOSED -> {
                boolean sellerLeft = event.actorId().equals(event.sellerId());
                addIfPresent(out, sellerLeft ? event.buyerId() : event.sellerId(), "SALE_CANCELLED",
                        "Se anuló la compra de «" + piece + "»",
                        sellerLeft
                                ? "Quien vende eliminó su cuenta, así que la operación se anuló."
                                : "Quien la reservó eliminó su cuenta. La pieza vuelve a estar disponible.",
                        event.saleId());
            }
        }
        return out;
    }

    private static void addIfPresent(List<Notification> out, Long userId, String type, String title, String body, Long saleId) {
        if (userId != null) out.add(Notification.about(userId, type, title, body, SALE, saleId));
    }

    List<Notification> forBid(BidPlaced event) {
        String piece = piece(event.collectibleId());
        String amount = TransactionalEmails.soles(event.amount());
        String bidder = users.findById(event.bidderId()).map(u -> "@" + u.getUsername()).orElse("Un coleccionista");
        List<Notification> out = new ArrayList<>();
        Set<Long> told = new LinkedHashSet<>(List.of(event.bidderId()));
        Long leader = event.previousLeaderId();
        if (leader != null && told.add(leader)) {
            out.add(Notification.about(leader, "OUTBID", "Te superaron en «" + piece + "»",
                    "La oferta más alta ahora es " + amount + ". Puja de nuevo antes de que cierre.", AUCTION, event.auctionId()));
        }
        if (told.add(event.auctioneerId())) {
            out.add(Notification.about(event.auctioneerId(), "NEW_BID", "Nueva oferta en «" + piece + "»",
                    bidder + " ofreció " + amount + ".", AUCTION, event.auctionId()));
        }
        for (Long watcher : watchlist.usersWith(event.auctionId())) {
            if (told.add(watcher)) {
                out.add(Notification.about(watcher, "WATCHED_BID", "Nueva oferta en «" + piece + "»",
                        "La oferta más alta ahora es " + amount + ".", AUCTION, event.auctionId()));
            }
        }
        return out;
    }

    List<Notification> forResult(AuctionClosed event) {
        String piece = piece(event.collectibleId());
        String amount = TransactionalEmails.soles(event.winningBid());
        List<Notification> out = new ArrayList<>();
        Set<Long> told = new LinkedHashSet<>();
        if (event.sold()) {
            told.add(event.winnerId());
            out.add(Notification.about(event.winnerId(), "AUCTION_WON", "¡Ganaste «" + piece + "»!",
                    "Tu oferta de " + amount + " fue la más alta. La pieza quedó reservada para ti: "
                            + "coordina la entrega y confirma la recepción en tus compras.", AUCTION, event.auctionId()));
            String winner = users.findById(event.winnerId()).map(u -> "@" + u.getUsername()).orElse("otro coleccionista");
            if (told.add(event.auctioneerId())) {
                out.add(Notification.about(event.auctioneerId(), "AUCTION_SOLD", "Vendiste «" + piece + "»",
                        "Ganó " + winner + " con " + amount + ". Coordina la entrega y confírmala en tus ventas.", AUCTION, event.auctionId()));
            }
            for (Long bidder : event.bidderIds()) {
                if (told.add(bidder)) {
                    out.add(Notification.about(bidder, "AUCTION_LOST", "Terminó la subasta de «" + piece + "»",
                            "Ganó otra oferta (" + amount + ").", AUCTION, event.auctionId()));
                }
            }
        } else if (told.add(event.auctioneerId())) {
            out.add(Notification.about(event.auctioneerId(), "AUCTION_UNSOLD", "Tu subasta de «" + piece + "» terminó sin ofertas",
                    "La pieza vuelve a estar disponible para publicarla otra vez.", AUCTION, event.auctionId()));
        }
        for (Long watcher : watchlist.usersWith(event.auctionId())) {
            if (told.add(watcher)) {
                out.add(Notification.about(watcher, "AUCTION_ENDED", "Terminó la subasta de «" + piece + "»",
                        event.sold() ? "Se vendió por " + amount + "." : "Terminó sin ofertas.", AUCTION, event.auctionId()));
            }
        }
        return out;
    }

    private String piece(Long collectibleId) {
        return collectibles.findById(collectibleId).map(c -> c.getName()).orElse("una pieza");
    }
}
