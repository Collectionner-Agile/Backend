# API audit — 2026-09-25

Scope: source inspection of REST controllers, use cases, security rules, persistence. Runtime results are separate from source findings. `KEEP` means endpoint has a clear product purpose; it does not mean production validation is complete.

| Family | Canonical routes | Purpose / requirement | Auth and authorization | Validation / evidence | Decision |
|---|---|---|---|---|---|
| Identity | `POST /api/v1/auth/login`, `/register`, `/forgot-password`, `/reset-password` | Local account lifecycle | Public; use cases own credential validation | DTO bean validation; reset flow depends on mail delivery not configured | KEEP; mail integration pending |
| Session | `POST /api/v1/auth/logout`, `/change-password`, `/delete-account`; `GET /api/v1/auth/me` | Revoke, update and inspect account | Bearer required; principal derives account ID | JWT filter and use cases; revoke current token | KEEP |
| Users | `GET /api/v1/users/{id}`; `PUT /api/v1/users/{id}`, `/me`; `DELETE /api/v1/users/{id}`, `/me` | Public profile and owner updates/deletion | GET public, writes principal checked in use cases | Public response omits email | KEEP; duplicate `me`/ID writes can be consolidated later |
| Catalog | `GET /api/v1/collectibles`, `/{id}`; `POST`, `PUT /{id}`, `DELETE /{id}` | Browse and manage owned objects | GET public, writes authenticated; owner checked | DTO validation; owner check in write use cases | KEEP |
| Media | `GET /api/v1/media`; `POST /api/v1/media/upload` | Attach images to owned objects | GET public, POST owner checked | P1 fixed: whitelist JPEG/PNG/WebP, Base64 decode, magic signature, 3 MB cap | FIX; data URI in database remains MVP limit |
| Communities | `GET /api/v1/communities`, `/{id}`, `/user/{userId}`, `/search`, `/{id}/feed`; `POST`, `PUT /{id}`, `DELETE /{id}`, `POST /{id}/join`, `DELETE /{id}/join`, `DELETE /{id}/leave` | Browse, join and manage communities | GET public, writes authenticated; founder checked for edit/delete | Membership operations in use cases | KEEP; duplicate leave aliases DEPRECATE one after client audit |
| Social | `POST /api/v1/posts`; `GET`, `PUT`, `DELETE /posts/{id}`; comments and reviews under posts/collectibles | Publish and moderate own content | GET public, writes authenticated; owner checks for edit/delete | P1 fixed: review author comes from JWT principal; path/body collectible IDs must match | FIX; comment target existence and path/body consistency merit follow-up |
| Auctions | `GET /api/v1/auctions`, `/{id}`; `POST`, `POST /bids`, `DELETE /{id}` | List, create, bid, cancel | GET public, writes authenticated; object owner and auctioneer checked | Bid invariant in domain, JPA `@Version` on auction | FIX; concurrency integration test and conflict mapping needed before release |

Legacy adapters: `/login`, `/register-user`, `/forgot-password`, `/change-password`, `/collectibles`, `/upload-media`, `/communities`, `/new-community`, `/join-community`, `/auctions`, `/new-post`, `/collectible/new-review`, related comments/reviews paths. They call the same use cases as canonical endpoints. Mark `LEGACY`; retain until consumer inventory proves safe removal. Canonical `/api/v1` should be used by new clients.

Important route behavior: the two delete-comment and delete-review forms accept both parent ID and resource ID, but current use case checks author and uses only resource ID; parent ID is not verified. Classify `FIX` for consistency and to prevent misleading URLs. `DELETE /api/v1/auctions/{id}` closes via use case; controller naming reads as delete but domain preserves row. A separate cancel action would convey intent better.

Tests: backend final `./mvnw clean verify` must be rerun after all concurrent edits. PostgreSQL/Flyway clean database test remains separate; H2 tests do not prove it.
