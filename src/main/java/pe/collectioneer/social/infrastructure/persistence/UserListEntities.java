package pe.collectioneer.social.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

/** Rows of the favorites and auction_watches tables (V16): user + item, when added. */
public final class UserListEntities {

    private UserListEntities() {
    }

    public static class Key implements Serializable {
        private Long userId;
        private Long itemId;

        public Key() {
        }

        public Key(Long userId, Long itemId) {
            this.userId = userId;
            this.itemId = itemId;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Key key && Objects.equals(userId, key.userId) && Objects.equals(itemId, key.itemId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, itemId);
        }
    }

    @Entity(name = "Favorite")
    @Table(name = "favorites")
    @IdClass(Key.class)
    public static class Favorite {
        @Id
        @Column(name = "user_id")
        private Long userId;

        @Id
        @Column(name = "collectible_id")
        private Long itemId;

        @Column(name = "created_at", nullable = false)
        private Instant createdAt;

        protected Favorite() {
        }

        public Favorite(Long userId, Long itemId, Instant createdAt) {
            this.userId = userId;
            this.itemId = itemId;
            this.createdAt = createdAt;
        }

        public Long getItemId() { return itemId; }
        public Long getUserId() { return userId; }
    }

    @Entity(name = "AuctionWatch")
    @Table(name = "auction_watches")
    @IdClass(Key.class)
    public static class Watch {
        @Id
        @Column(name = "user_id")
        private Long userId;

        @Id
        @Column(name = "auction_id")
        private Long itemId;

        @Column(name = "created_at", nullable = false)
        private Instant createdAt;

        protected Watch() {
        }

        public Watch(Long userId, Long itemId, Instant createdAt) {
            this.userId = userId;
            this.itemId = itemId;
            this.createdAt = createdAt;
        }

        public Long getItemId() { return itemId; }
        public Long getUserId() { return userId; }
    }
}
