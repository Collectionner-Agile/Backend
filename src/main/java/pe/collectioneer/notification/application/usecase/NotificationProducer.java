package pe.collectioneer.notification.application.usecase;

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
import pe.collectioneer.shared.domain.SaleChanged;
import pe.collectioneer.social.domain.repository.UserListRepositoryPort;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Writes in-app notifications where things happen: bids (outbid, new bid on my auction, new bid
 * on an auction I watch) and auction results (won, lost, sold, unsold, ended). Runs after the
 * triggering transaction commits; the writes get their own transaction (the repository's), and a
 * failure is logged and never undoes the bid or the settlement.
 */
@Service
public class NotificationProducer {

    private static final Logger log = LoggerFactory.getLogger(NotificationProducer.class);
    private static final String AUCTION = "auction";
    private static final String SALE = "sale";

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
        try {
            notifications.saveAll(forBid(event));
        } catch (RuntimeException ex) {
            log.warn("Bid notifications for auction {} not written: {}", event.auctionId(), ex.getClass().getSimpleName());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onAuctionClosed(AuctionClosed event) {
        try {
            notifications.saveAll(forResult(event));
        } catch (RuntimeException ex) {
            log.warn("Result notifications for auction {} not written: {}", event.auctionId(), ex.getClass().getSimpleName());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onSaleChanged(SaleChanged event) {
        try {
            notifications.saveAll(forSale(event));
        } catch (RuntimeException ex) {
            log.warn("Sale notifications for sale {} not written: {}", event.saleId(), ex.getClass().getSimpleName());
        }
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
                    "Tu oferta de " + amount + " fue la más alta.", AUCTION, event.auctionId()));
            String winner = users.findById(event.winnerId()).map(u -> "@" + u.getUsername()).orElse("otro coleccionista");
            if (told.add(event.auctioneerId())) {
                out.add(Notification.about(event.auctioneerId(), "AUCTION_SOLD", "Vendiste «" + piece + "»",
                        "Ganó " + winner + " con " + amount + ".", AUCTION, event.auctionId()));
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
