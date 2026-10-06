-- ============================================================================
-- Collectioneer PostgreSQL Database Migration
-- V1__initial_schema.sql: Initial Schema Definition
-- ============================================================================

-- 1. Users Table
CREATE TABLE users (
    id BIGSERIAL PRIMARY KEY,
    username VARCHAR(50) NOT NULL UNIQUE,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    name VARCHAR(150) NOT NULL,
    avatar_url TEXT,
    bio TEXT,
    location VARCHAR(100),
    role VARCHAR(20) NOT NULL DEFAULT 'ROLE_USER',
    member_since TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_users_username ON users(username);
CREATE INDEX idx_users_email ON users(email);

-- 2. Password Reset Tokens
CREATE TABLE password_reset_tokens (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    used BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_password_reset_token_hash ON password_reset_tokens(token_hash);

-- 3. Communities Table
CREATE TABLE communities (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(150) NOT NULL UNIQUE,
    description TEXT NOT NULL,
    image_url TEXT,
    founder_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    member_count INT NOT NULL DEFAULT 1,
    post_count INT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_communities_name ON communities(name);

-- 4. Community Members (Many-to-Many join table)
CREATE TABLE community_members (
    community_id BIGINT NOT NULL REFERENCES communities(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    joined_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (community_id, user_id)
);

-- 5. Collectibles Table
CREATE TABLE collectibles (
    id BIGSERIAL PRIMARY KEY,
    owner_id BIGINT NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    community_id BIGINT REFERENCES communities(id) ON DELETE SET NULL,
    name VARCHAR(255) NOT NULL,
    description TEXT NOT NULL,
    estimated_value NUMERIC(12, 2) NOT NULL CHECK (estimated_value >= 0),
    category VARCHAR(100),
    era_year INT,
    condition_estimated NUMERIC(3, 1) CHECK (condition_estimated >= 1.0 AND condition_estimated <= 10.0),
    primary_image_url TEXT,
    is_linked_to_process BOOLEAN NOT NULL DEFAULT FALSE,
    active_auction_id BIGINT,
    rating NUMERIC(3, 2) NOT NULL DEFAULT 5.00,
    review_count INT NOT NULL DEFAULT 0,
    completeness TEXT[],
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_collectibles_owner ON collectibles(owner_id);
CREATE INDEX idx_collectibles_community ON collectibles(community_id);
CREATE INDEX idx_collectibles_category ON collectibles(category);

-- 6. Media Assets Table
CREATE TABLE media_assets (
    id BIGSERIAL PRIMARY KEY,
    collectible_id BIGINT REFERENCES collectibles(id) ON DELETE CASCADE,
    uploader_id BIGINT NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    media_name VARCHAR(255) NOT NULL,
    media_url TEXT NOT NULL,
    content_type VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_media_assets_collectible ON media_assets(collectible_id);

-- 7. Auctions Table
CREATE TABLE auctions (
    id BIGSERIAL PRIMARY KEY,
    collectible_id BIGINT NOT NULL REFERENCES collectibles(id) ON DELETE RESTRICT,
    community_id BIGINT NOT NULL REFERENCES communities(id) ON DELETE RESTRICT,
    auctioneer_id BIGINT NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    starting_price NUMERIC(12, 2) NOT NULL CHECK (starting_price > 0),
    current_highest_bid NUMERIC(12, 2) NOT NULL CHECK (current_highest_bid >= starting_price),
    bid_count INT NOT NULL DEFAULT 0,
    deadline TIMESTAMPTZ NOT NULL,
    is_open BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_auctions_is_open_deadline ON auctions(is_open, deadline);
CREATE INDEX idx_auctions_collectible ON auctions(collectible_id);

-- 8. Bids Table
CREATE TABLE bids (
    id BIGSERIAL PRIMARY KEY,
    auction_id BIGINT NOT NULL REFERENCES auctions(id) ON DELETE CASCADE,
    bidder_id BIGINT NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    amount NUMERIC(12, 2) NOT NULL CHECK (amount > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_bids_auction ON bids(auction_id, created_at DESC);
CREATE INDEX idx_bids_bidder ON bids(bidder_id);

-- 9. Posts Table
CREATE TABLE posts (
    id BIGSERIAL PRIMARY KEY,
    community_id BIGINT NOT NULL REFERENCES communities(id) ON DELETE CASCADE,
    author_id BIGINT NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    title VARCHAR(255) NOT NULL,
    content TEXT NOT NULL,
    likes_count INT NOT NULL DEFAULT 0,
    comments_count INT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_posts_community ON posts(community_id, created_at DESC);
CREATE INDEX idx_posts_author ON posts(author_id);

-- 10. Comments Table (Polymorphic: POST or COLLECTIBLE)
CREATE TABLE comments (
    id BIGSERIAL PRIMARY KEY,
    author_id BIGINT NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    target_type VARCHAR(20) NOT NULL CHECK (target_type IN ('POST', 'COLLECTIBLE')),
    target_id BIGINT NOT NULL,
    body TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_comments_target ON comments(target_type, target_id, created_at ASC);

-- 11. Reviews Table (for Collectibles)
CREATE TABLE reviews (
    id BIGSERIAL PRIMARY KEY,
    collectible_id BIGINT NOT NULL REFERENCES collectibles(id) ON DELETE CASCADE,
    reviewer_id BIGINT NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    rating INT NOT NULL CHECK (rating >= 1 AND rating <= 5),
    content TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_reviews_collectible_reviewer UNIQUE (collectible_id, reviewer_id)
);

CREATE INDEX idx_reviews_collectible ON reviews(collectible_id);
