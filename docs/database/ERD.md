# Relational Database Design & ERD — Collectioneer PostgreSQL

**Arquitecto / Rol:** Agent 04 — Database Architect  
**Motor:** PostgreSQL 16+  
**Herramienta de Migración:** Flyway (`V1__initial_schema.sql`, `V2__seed_dev_data.sql`)  
**Estrategia DDL:** `spring.jpa.hibernate.ddl-auto=validate` (Migraciones estrictas sin DDL automático en runtime).

---

## 1. Diagrama Entidad-Relación (Mermaid ERD)

```mermaid
erDiagram
    USERS ||--o{ PASSWORD_RESET_TOKENS : "solicita"
    USERS ||--o{ COLLECTIBLES : "posee en custodia"
    USERS ||--o{ AUCTIONS : "subasta"
    USERS ||--o{ BIDS : "oferta"
    USERS ||--o{ POSTS : "publica"
    USERS ||--o{ COMMENTS : "escribe"
    USERS ||--o{ REVIEWS : "valora"
    USERS ||--o{ COMMUNITY_MEMBERS : "pertenece a"
    COMMUNITIES ||--o{ COMMUNITY_MEMBERS : "agrupa"
    COMMUNITIES ||--o{ POSTS : "alberga debates"
    COMMUNITIES ||--o{ COLLECTIBLES : "categoriza"
    COMMUNITIES ||--o{ AUCTIONS : "organiza"
    COLLECTIBLES ||--o{ MEDIA_ASSETS : "contiene fotos"
    COLLECTIBLES ||--o| AUCTIONS : "se convierte en"
    COLLECTIBLES ||--o{ REVIEWS : "recibe calificaciones"
    AUCTIONS ||--o{ BIDS : "registra ofertas"

    USERS {
        bigserial id PK
        varchar username UK "3-50 chars"
        varchar email UK "RFC 5322"
        varchar password_hash "Argon2id / BCrypt"
        varchar name "Nombre completo"
        text avatar_url
        text bio
        varchar location
        varchar role "ROLE_USER, ROLE_ADMIN"
        timestamptz member_since
        timestamptz created_at
        timestamptz updated_at
    }

    PASSWORD_RESET_TOKENS {
        bigserial id PK
        bigint user_id FK
        varchar token_hash UK "SHA-256 de 64 chars"
        timestamptz expires_at
        boolean used "One-time flag"
        timestamptz created_at
    }

    COMMUNITIES {
        bigserial id PK
        varchar name UK
        text description
        text image_url
        bigint founder_id FK
        int member_count
        int post_count
        timestamptz created_at
    }

    COMMUNITY_MEMBERS {
        bigint community_id PK,FK
        bigint user_id PK,FK
        timestamptz joined_at
    }

    COLLECTIBLES {
        bigserial id PK
        bigint owner_id FK
        bigint community_id FK
        varchar name
        text description
        numeric value "CHECK value >= 0"
        varchar category
        int era_year
        numeric condition_estimated "1.0 - 10.0"
        text primary_image_url
        boolean is_linked_to_process "Subasta/Venta en curso"
        bigint active_auction_id
        numeric rating "1.00 - 5.00"
        int review_count
        text[] completeness
        timestamptz created_at
        timestamptz updated_at
    }

    MEDIA_ASSETS {
        bigserial id PK
        bigint collectible_id FK
        bigint uploader_id FK
        varchar media_name
        text media_url
        varchar content_type
        timestamptz created_at
    }

    AUCTIONS {
        bigserial id PK
        bigint collectible_id FK
        bigint community_id FK
        bigint auctioneer_id FK
        numeric starting_price "CHECK starting_price > 0"
        numeric current_highest_bid
        int bid_count
        timestamptz deadline
        boolean is_open
        bigint version "Optimistic Locking"
        timestamptz created_at
        timestamptz updated_at
    }

    BIDS {
        bigserial id PK
        bigint auction_id FK
        bigint bidder_id FK
        numeric amount "CHECK amount > 0"
        timestamptz created_at
    }

    POSTS {
        bigserial id PK
        bigint community_id FK
        bigint author_id FK
        varchar title
        text content
        int likes_count
        int comments_count
        timestamptz created_at
        timestamptz updated_at
    }

    COMMENTS {
        bigserial id PK
        bigint author_id FK
        varchar target_type "POST | COLLECTIBLE"
        bigint target_id "ID del Post o Collectible"
        text body
        timestamptz created_at
    }

    REVIEWS {
        bigserial id PK
        bigint collectible_id FK
        bigint reviewer_id FK
        int rating "CHECK 1 <= rating <= 5"
        text content
        timestamptz created_at
        timestamptz updated_at
    }
```

---

## 2. Decisiones de Integridad Referencial y Concurrencia

1. **Prevención de Carreras en Subastas Concurrente:**
   - La tabla `auctions` cuenta con la columna `version BIGINT NOT NULL DEFAULT 0` para bloqueo optimista (`@Version` en JPA) combinado con una transacción serializable o bloqueo pesimista en caso de contienda severa (`PESSIMISTIC_WRITE`).
   - El constraint `CHECK (current_highest_bid >= starting_price)` asegura a nivel de base de datos que ninguna oferta caiga por debajo del valor base.
2. **Unicidad de Reseña por Usuario y Coleccionable:**
   - `CONSTRAINT uk_reviews_collectible_reviewer UNIQUE (collectible_id, reviewer_id)` impide que un mismo usuario emita múltiples valoraciones duplicadas sobre una misma pieza.
3. **Array Nativo de PostgreSQL para Completitud:**
   - La columna `completeness TEXT[]` almacena eficientemente la lista de accesorios y componentes ("Caja original", "Manual", etc.) sin requerir una tabla intermedia innecesaria para un atributo de solo lectura descriptivo.
4. **Índices de Alto Rendimiento:**
   - `idx_auctions_is_open_deadline` en `(is_open, deadline)` para consultas rápidas del Hub de subastas activas.
   - `idx_bids_auction` en `(auction_id, created_at DESC)` para consultar el historial de pujas ordenado sin escanear la tabla completa.
   - `idx_comments_target` en `(target_type, target_id, created_at ASC)` para listar los hilos de comentarios con latencia mínima.
