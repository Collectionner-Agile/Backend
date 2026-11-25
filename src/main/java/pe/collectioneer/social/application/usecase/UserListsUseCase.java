package pe.collectioneer.social.application.usecase;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.auction.domain.repository.AuctionRepositoryPort;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.social.domain.repository.UserListRepositoryPort;

import java.util.Collection;
import java.util.List;
import java.util.function.LongPredicate;

/**
 * Favorite pieces and watched auctions of the current user, kept on the server. {@code sync}
 * merges what a phone stored locally before this existed, so nothing saved offline is lost.
 */
@Service
public class UserListsUseCase {

    static final int MAX_SYNC = 500;

    public enum Kind { FAVORITES, WATCHLIST }

    private final UserListRepositoryPort favorites;
    private final UserListRepositoryPort watchlist;
    private final CollectibleRepositoryPort collectibles;
    private final AuctionRepositoryPort auctions;

    public UserListsUseCase(
            @Qualifier("favoritesRepository") UserListRepositoryPort favorites,
            @Qualifier("watchlistRepository") UserListRepositoryPort watchlist,
            CollectibleRepositoryPort collectibles,
            AuctionRepositoryPort auctions) {
        this.favorites = favorites;
        this.watchlist = watchlist;
        this.collectibles = collectibles;
        this.auctions = auctions;
    }

    private UserListRepositoryPort list(Kind kind) {
        return kind == Kind.FAVORITES ? favorites : watchlist;
    }

    private LongPredicate exists(Kind kind) {
        return kind == Kind.FAVORITES
                ? id -> collectibles.findById(id).isPresent()
                : id -> auctions.findById(id).isPresent();
    }

    @Transactional(readOnly = true)
    public List<Long> ids(Kind kind, Long userId) {
        return list(kind).idsOf(userId);
    }

    @Transactional
    public void add(Kind kind, Long userId, Long itemId) {
        if (!exists(kind).test(itemId)) {
            throw new EntityNotFoundException(kind == Kind.FAVORITES ? "Coleccionable" : "Subasta", itemId);
        }
        list(kind).add(userId, itemId);
    }

    @Transactional
    public void remove(Kind kind, Long userId, Long itemId) {
        list(kind).remove(userId, itemId);
    }

    /** Adds the ids that still exist (deleted pieces or auctions are dropped) and returns the full list. */
    @Transactional
    public List<Long> sync(Kind kind, Long userId, Collection<Long> itemIds) {
        if (itemIds == null) itemIds = List.of();
        if (itemIds.size() > MAX_SYNC) {
            throw new BusinessRuleValidationException("Se pueden sincronizar hasta " + MAX_SYNC + " elementos.", "TOO_MANY_ITEMS");
        }
        LongPredicate exists = exists(kind);
        list(kind).addAll(userId, itemIds.stream().filter(id -> id != null && exists.test(id)).distinct().toList());
        return list(kind).idsOf(userId);
    }
}
