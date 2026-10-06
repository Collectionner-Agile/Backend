# OAuth authentication contract

Status: IMPLEMENTED, INTEGRATION TESTED. Browser sign-in with real Google/GitHub accounts is BLOCKED BY CREDENTIALS.

## Flow

1. Browser navigates to backend `GET /oauth2/authorization/google` or `/oauth2/authorization/github`. Spring Security creates a short lived server session for the OAuth authorization request and verifies `state` on callback.
2. Provider redirects to backend `GET /login/oauth2/code/{registrationId}`. Spring Security exchanges the authorization code and validates Google's OIDC ID token when Google is used.
3. Backend resolves identity by `(provider, provider_subject)`. For a new identity, it requires a verified email, refuses any existing email collision, creates one `users` row with `password_hash = NULL`, and records `external_identities` row. It does not silently attach provider identities to local accounts by email.
4. Backend issues 32 random bytes as an opaque ticket, stores only SHA-256 hash in `oauth_login_tickets`, and redirects with HTTP 303 to `${FRONTEND_URL}/api/auth/oauth/callback?ticket=...`.
5. Astro BFF sends `POST /api/v1/auth/oauth/exchange` with JSON `{ "ticket": "..." }`. Backend row lock makes exchange single use and rejects expired tickets after 60 seconds. Response has existing `LoginResponse` fields `token`, `userId`, `username`, `email`, `name`; response uses `Cache-Control: no-store`. BFF sets its existing HttpOnly auth cookie and redirects to localized profile. Frontend start creates a random flow UUID in short-lived HttpOnly cookie and sends it to backend `/api/v1/auth/oauth/start/{provider}`. Backend keeps it in the OAuth session, requires it before account creation, then returns it alongside ticket. BFF compares returned flow with its cookie before ticket exchange. Spring Security's OAuth2 state check remains active.

Provider denial and provisioning failures redirect to `${FRONTEND_URL}/api/auth/oauth/callback?error=oauth_failed`. Backend never places JWT, provider access token, or provider error details in redirect URL. Frontend must set `Cache-Control: no-store` and `Referrer-Policy: no-referrer` on callback responses.

## Configuration

`OAUTH_ENABLED=false` by default. Set `OAUTH_ENABLED=true` only after all four secrets exist: `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET`. Startup fails if enabled with missing credentials. Set `FRONTEND_URL` to exact trusted HTTPS origin (local HTTP localhost accepted). Set `SESSION_COOKIE_SECURE=true` behind HTTPS. Configure reverse proxy to forward scheme/host correctly so Spring's `{baseUrl}` uses public HTTPS URL.

Provider redirect URIs to register:

- Google: `https://<backend-host>/login/oauth2/code/google`
- GitHub: `https://<backend-host>/login/oauth2/code/github`
- Local Google: `http://localhost:8080/login/oauth2/code/google`
- Local GitHub: `http://localhost:8080/login/oauth2/code/github`

Google scopes: `openid profile email`. GitHub scopes: `read:user user:email`; backend retrieves primary verified email through GitHub `/user/emails` API. No repository scope requested. Google email must carry `email_verified=true`. Provider subject is immutable account key; later email changes do not silently move identity. Avatars are provider URLs and may change or become unavailable.

## Account linking and current limits

Email collision is denied even for verified provider email. Explicit linking would require authenticated local session plus recent credential reauthentication and a separate OAuth state; this endpoint is not yet present. OAuth-only accounts cannot use current password-confirmed delete-account endpoint. Provider reauthentication deletion is required before that settings action can be offered to OAuth-only users.

The initial OAuth state uses a server session (`JSESSIONID`, HttpOnly, SameSite=Lax); ordinary API calls continue using JWT bearer auth. CSRF is disabled for existing bearer-only API. OAuth login relies on Spring Security's `state` validation. PKCE is not mandated for confidential server clients here; Spring handles authorization code exchange. Deploy same backend instance or shared session persistence during a single OAuth flow; stateless horizontal scaling needs a shared session store.

Private `GET /api/v1/auth/me` includes `hasLocalPassword` (boolean). Local accounts return `true`; OAuth-only accounts return `false`. Public `GET /api/v1/users/{id}` does not include this field. Settings can use it to hide password change and password-confirmed deletion until a provider reauthentication deletion flow exists.

No production OAuth claim is made until real credentials, provider configuration, HTTPS, clean PostgreSQL Flyway V4 run, and browser E2E for both providers are verified.
