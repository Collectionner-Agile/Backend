package pe.collectioneer.social.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.social.domain.repository.UserListRepositoryPort;

import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

/** JPA storage of favorites and watched auctions; both tables have the same shape (V16). */
public final class UserListAdapters {

    private UserListAdapters() {
    }

    abstract static class Base<E> implements UserListRepositoryPort {

        @PersistenceContext
        protected EntityManager entityManager;

        abstract Class<E> type();

        abstract E row(Long userId, Long itemId, Instant at);

        /** JPQL entity name (set in @Entity: nested classes would otherwise be "Outer$Inner"). */
        abstract String entity();

        @Override
        @Transactional(readOnly = true)
        public List<Long> idsOf(Long userId) {
            return entityManager.createQuery("SELECT e.itemId FROM " + entity() + " e WHERE e.userId = :user "
                    + "ORDER BY e.createdAt DESC, e.itemId DESC", Long.class).setParameter("user", userId).getResultList();
        }

        @Override
        @Transactional
        public void add(Long userId, Long itemId) {
            if (entityManager.find(type(), new UserListEntities.Key(userId, itemId)) == null) {
                entityManager.persist(row(userId, itemId, Instant.now()));
            }
        }

        @Override
        @Transactional
        public void addAll(Long userId, Collection<Long> itemIds) {
            Instant now = Instant.now();
            for (Long itemId : new LinkedHashSet<>(itemIds)) {
                if (entityManager.find(type(), new UserListEntities.Key(userId, itemId)) == null) {
                    entityManager.persist(row(userId, itemId, now));
                }
            }
        }

        @Override
        @Transactional
        public void remove(Long userId, Long itemId) {
            entityManager.createQuery("DELETE FROM " + entity() + " e WHERE e.userId = :user AND e.itemId = :item")
                    .setParameter("user", userId).setParameter("item", itemId).executeUpdate();
        }

        @Override
        @Transactional(readOnly = true)
        public List<Long> usersWith(Long itemId) {
            return entityManager.createQuery("SELECT e.userId FROM " + entity() + " e WHERE e.itemId = :item", Long.class)
                    .setParameter("item", itemId).getResultList();
        }
    }

    @Component("favoritesRepository")
    public static class Favorites extends Base<UserListEntities.Favorite> {
        @Override Class<UserListEntities.Favorite> type() { return UserListEntities.Favorite.class; }
        @Override String entity() { return "Favorite"; }
        @Override UserListEntities.Favorite row(Long userId, Long itemId, Instant at) {
            return new UserListEntities.Favorite(userId, itemId, at);
        }
    }

    @Component("watchlistRepository")
    public static class Watchlist extends Base<UserListEntities.Watch> {
        @Override Class<UserListEntities.Watch> type() { return UserListEntities.Watch.class; }
        @Override String entity() { return "AuctionWatch"; }
        @Override UserListEntities.Watch row(Long userId, Long itemId, Instant at) {
            return new UserListEntities.Watch(userId, itemId, at);
        }
    }
}
