# ADR 0004: Persistence Strategy, Flyway Migrations & Concurrency

## Context
Relational database management requires strict predictability, reproducibility across staging and production environments, transactional integrity, and protection against race conditions in real-time auction bidding.

## Decision
1. **Schema Management via Flyway Migrations:** All database tables, indexes, constraints, and initial schema changes are managed exclusively through versioned SQL scripts (`V1__initial_schema.sql`, `V2__seed_dev_data.sql`). `hibernate.ddl-auto` is set to `validate` in production/staging to ensure no unreviewed DDL changes occur at runtime.
2. **Domain Model & Persistence Separation:** Domain aggregates encapsulate business rules and invariants without Hibernate proxy/eager/lazy annotation leakage. Dedicated JPA entities (`UserJpaEntity`, `CollectibleJpaEntity`, `AuctionJpaEntity`, etc.) handle relational mapping, and Repository Adapters translate between Domain models and JPA entities.
3. **Concurrency Control in Auctions:** The `auctions` table incorporates an optimistic locking column (`version BIGINT NOT NULL DEFAULT 0`, mapped via `@Version`) to safeguard against concurrent bids overwriting each other, combined with database `CHECK (current_highest_bid >= starting_price)` constraints.
4. **Idempotent Unique Constraints:** Unique constraints at the database level enforce core invariants:
   - `users(username)` and `users(email)`
   - `communities(name)`
   - `reviews(collectible_id, reviewer_id)` to prevent duplicate rating reviews per user.

## Alternatives Considered
- **Direct Domain Entities with JPA Annotations:** Rejected to preserve clean DDD boundaries, avoid Hibernate session proxy pollution in domain invariants, and prevent unwanted database flush cycles during pure domain logic evaluation.
- **`ddl-auto=update` in Production:** Rejected due to lack of rollback capability, untracked schema mutations, and potential data corruption.

## Consequences
- **Positive:** Predictable migrations, clean domain layer, high auditability, robust concurrency protection against lost bid updates.
- **Negative:** Requires explicit mapping logic between domain models and JPA entities.
