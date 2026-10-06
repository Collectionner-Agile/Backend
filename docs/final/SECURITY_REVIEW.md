# Security review — 2026-09-25

Scope: code review of backend API and configuration. No claim of penetration test or production deployment validation.

## Fixed in this pass

- **P1 review impersonation.** `CreateReviewRequest.reviewerId` previously reached `AddReviewUseCase` as effective author. Any authenticated caller could name another user. Current principal now supplies author; conflicting legacy field receives 403. `POST /api/v1/collectibles/{id}/reviews` rejects mismatched body `collectibleId` with 400.
- **P1 unsafe media data URI.** Upload previously accepted arbitrary MIME and trusted `data:` content, allowing active content to enter `mediaURL`; oversized content silently became a placeholder. Now only JPEG, PNG and WebP Base64 with matching file signature and maximum 3 MB are accepted. Existing data URIs already stored need migration/audit before public production.
- **P1 error detail defaults.** Spring Boot fallback error response no longer includes exception message or binding details. Domain `ProblemDetail` responses remain explicit and controlled.
- **Concurrency response.** Optimistic lock failures now map to HTTP 409 `CONCURRENT_MODIFICATION` with retry guidance; actual simultaneous PostgreSQL bid behavior still needs an integration test.

## Controls observed

- Spring Security requires authentication for writes except register/login/reset and legacy equivalents. Browser cookies terminate at same-origin Astro BFF; backend consumes bearer JWT. CORS allows fixed origins and `allowCredentials(false)`.
- Per-resource owner/founder/author checks exist for collectible, auction, community, post, comment and review updates/deletions.
- Auction uses `@Version` optimistic locking, but no concurrent bid integration evidence yet. Run simultaneous bid test against PostgreSQL and map optimistic conflict to a useful 409 response.
- Actuator exposes `health`, `info`, `metrics`, `prometheus` in configuration; security allows health/info publicly and requires auth for other actuator routes. Documentation paths are public.
- Global exception handler gives generic 500 to clients; logs stack trace server-side. No evidence of password/token logging in handler.

## Remaining risks and release gates

| Priority | Finding | Required action |
|---|---|---|
| P1 | Media stored as Base64 data URI in DB; image structure not fully decoded and older active content may remain. | Audit existing records, move to object storage with content scanning and response headers for production. |
| P1 | Bid concurrency not proven against PostgreSQL. Optimistic lock exists and its conflict maps to 409, but no simultaneous PostgreSQL bid test has run. | Add concurrent PostgreSQL test; verify one accepted bid and one 409. |
| P1 | Password reset mail provider and deployment configuration absent. | Wire provider; verify actual delivery and expiry. |
| P2 | Comment creation permits nonexistent post/collectible targets; parent ID in nested delete URLs is ignored. | Validate target existence and parent match. |
| P2 | Legacy API paths enlarge surface; public Swagger/OpenAPI in production. | Inventory consumers, deprecate aliases, restrict docs if deployment requires. |
| P2 | No rate limits visible on login/register/reset or write endpoints. | Add gateway/application throttling before internet exposure. |
| P2 | Local/dev H2 uses known test JWT secret. | Keep dev unreachable externally and inject distinct secrets in deployed environments. |

OAuth and account linking are under separate identity workstream; provider login cannot be claimed verified without provider credentials and browser E2E. CSRF protection for browser cookie auth resides in Astro BFF and needs end-to-end verification after OAuth changes.
