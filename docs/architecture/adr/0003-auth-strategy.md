# ADR 0003: Stateless Authentication & Security Strategy

## Context
The Collectioneer frontend (`Web migracion`) operates as a decoupled Next.js application that communicates with the backend via REST API calls sending an `Authorization: Bearer <token>` header, storing credentials locally in client memory and `localStorage`. In addition, users need to register, log in, request password recovery tokens, and reset forgotten passwords securely.

## Decision
1. **Stateless JWT Tokens (RFC 7519):** Issue cryptographically signed HMAC-SHA256 JWT tokens upon successful login or registration using `io.jsonwebtoken` (JJWT 0.12.6).
2. **Password Storage:** Hash passwords using `BCryptPasswordEncoder` with a cost factor of 12, providing high resistance to brute-force attacks while maintaining acceptable server authentication latency.
3. **One-Time Password Recovery:** Password reset tokens are generated using `SecureRandom` (32 bytes entropy), stored as SHA-256 hashes in the database with an expiration time of 15 minutes, and invalidated immediately upon first use.
4. **Anti-Account Enumeration:** Respond with generic HTTP 200 on password reset requests and generic HTTP 401 on login failures to prevent user existence enumeration.
5. **Boundary IDOR Protection:** The user identity for write operations (`createCollectible`, `postBid`, `createPost`, etc.) is always verified against the authenticated security context token, preventing IDOR even if a client attempts to pass a fabricated `userId` in the request body.

## Alternatives Considered
- **Stateful Server-Side Sessions (JSESSIONID):** Rejected because mobile clients and decoupled cross-origin frontend architectures require additional cookie/CORS domain alignment that complicates scaling.
- **Plain / Custom Token Generation:** Rejected due to non-standard format and lack of cryptographic verification standards.

## Consequences
- **Positive:** Standardized REST authentication, fully compatible with existing frontend `client.ts`, tamper-proof claims, zero server-side token session storage required for basic requests.
- **Negative:** Revocation before expiration requires token blacklisting if immediate access cut-off is needed before the token lifetime elapses.
