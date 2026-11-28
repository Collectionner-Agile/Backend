# Collectioneer API on Supabase Postgres

## Provisioned database

- Supabase project: `collectioneer`
- Project ref: `ighxupbdxzrvhwnfhwvw`
- Region: `sa-east-1` (São Paulo)
- Plan estimate at creation: US$0/month (Free; subject to plan limits and inactivity pause)
- Schema migrations applied: `V1`, `V3`, `V4`, `V5`, `V6`
- Application tables: 14; initially empty. Development seed `V2` was not applied.

`V5__secure_supabase_public_api.sql` enables RLS and removes table/sequence privileges from Supabase `anon` and `authenticated` roles. Collectioneer reads and writes go through the Spring API; do not expose Supabase service credentials to the browser. `V6__index_foreign_keys.sql` adds covering indexes for foreign keys reported by Supabase Performance Advisors.

## Spring runtime configuration

Run the container with these environment variables in the backend host's encrypted environment settings:

```dotenv
SPRING_PROFILES_ACTIVE=supabase
DATABASE_URL=jdbc:postgresql://<session-pooler-host>:5432/postgres?sslmode=require
DATABASE_USERNAME=postgres.ighxupbdxzrvhwnfhwvw
DATABASE_PASSWORD=<set privately in Supabase and the backend host>
JWT_SECRET=<unique random secret with at least 32 bytes>
DB_POOL_SIZE=5
SESSION_COOKIE_SECURE=true
CORS_ALLOWED_ORIGINS=<public frontend origin>
FRONTEND_URL=<public frontend origin>
PORT=8080
```

Use the Supabase **Session pooler** connection shown in Project → Connect when the application host is IPv4-only. Direct database connections require IPv6 unless the project has IPv4 connectivity enabled. The Session pooler is compatible with this long-running Spring/HikariCP service and Flyway; do not use transaction mode for this app.

The `supabase` Spring profile requires database and JWT secrets. It uses a five-connection Hikari pool and Flyway baseline version 6 because schema versions `V1`–`V6` were provisioned in Supabase before the API service starts. Empty databases still run the full Flyway migration chain. That needs
`spring.flyway.postgresql.transactional-lock=false` (set in `application.yml`): without it, V5 waits
for ever on an empty database.

To deploy on Railway, with its own PostgreSQL, see [RAILWAY.md](RAILWAY.md); Fly.io, with this
database, is described in [FLY.md](FLY.md).

## Recognition training photos (Storage)

Consented scan photos go to a **private** Storage bucket instead of the database once
`RECOGNITION_TRAINING_STORAGE=supabase` is set:

| Variable | Value |
| --- | --- |
| `RECOGNITION_TRAINING_STORAGE` | `supabase` (default `database` keeps them in `recognition_training_images.content`) |
| `SUPABASE_URL` | `https://<project-ref>.supabase.co` |
| `SUPABASE_SERVICE_ROLE_KEY` | service-role secret, server only, never in the app |
| `RECOGNITION_TRAINING_BUCKET` | `recognition-training` (create it first, **private**, no public URL) |
| `RECOGNITION_TRAINING_RETENTION_DAYS` | `730` |

Objects are named `<analysis_id>.jpg|png|webp`; the row keeps the key (V10). A daily job
deletes photos past retention and moves rows that still hold bytes to the bucket. Withdrawing
consent (`DELETE /api/v1/recognition/training-data`) and deleting the account delete the
objects before the rows, so a Storage outage makes those requests fail and retry instead of
leaving orphaned photos.

## Catalogue photos and avatars (Storage)

With `MEDIA_STORAGE_PROVIDER=supabase` new catalogue photos and avatars go to a **public**
bucket (they are shown to everyone) instead of being stored inline as base64 in the database.
Create the bucket first (Dashboard → Storage → New bucket, name `catalog-media`, public on). The
service uses `SUPABASE_URL` and `SUPABASE_SERVICE_ROLE_KEY` to write; clients only read public
URLs. A background job moves existing inline images to the bucket in batches. Deleting a piece
deletes its photos; deleting an account deletes its avatar.

| Variable | Value |
| --- | --- |
| `MEDIA_STORAGE_PROVIDER` | `database` (default, inline) or `supabase` |
| `MEDIA_STORAGE_BUCKET` | `catalog-media` |

## E-mail

Password reset codes and auction results are e-mailed with `MAIL_PROVIDER=smtp` and any SMTP
service (Resend, SendGrid, Amazon SES, Brevo...). STARTTLS is required. Without it
(`none`, the default) nothing is sent and "forgot password" says so. `log` prints e-mails to the
log and only starts with the local/dev/test profiles.

| Variable | Value |
| --- | --- |
| `MAIL_PROVIDER` | `none`, `log` (local only) or `smtp` |
| `MAIL_FROM` | `Collectioneer <no-reply@your-domain>` (a sender the SMTP service has verified) |
| `SMTP_HOST` / `SMTP_PORT` | e.g. `smtp.resend.com` / `587` |
| `SMTP_USERNAME` / `SMTP_PASSWORD` | the service's SMTP credentials (server-side secrets) |
| `MAIL_RESET_URL` | web page that accepts `?token=` (default `$FRONTEND_URL/reset-password`) |

## Auctions

Expired auctions are closed every minute (`AUCTIONS_SETTLEMENT_ENABLED`, on by default): the
highest bid wins, the seller and bidders are notified in the app and by e-mail. Safe with several
instances (optimistic locking).

## Live auctions (Server-Sent Events)

Clients follow auctions at `GET /api/v1/auctions/{id}/events` (or `/api/v1/auctions/events?ids=1,2`,
up to 50): `ready`, then `bid`, `closed` and `cancelled` as they happen, and a comment every 25 s.
Streams last 30 minutes; clients reconnect.

| Variable | Value |
| --- | --- |
| `REALTIME_BROKER` | `local` (default): one instance. `postgres`: several instances, via LISTEN/NOTIFY |
| `REALTIME_DATABASE_URL` / `_USERNAME` / `_PASSWORD` | only for `postgres`; default to the datasource. LISTEN needs a connection that keeps its session: the **direct** connection or the pooler in **session** mode (port 5432), not transaction mode (6543) |
| `REALTIME_MAX_CONNECTIONS` | open streams per instance, default 1000 (then 503 `REALTIME_BUSY`) |
| `REALTIME_MAX_CONNECTIONS_PER_CLIENT` | open streams per client address and instance, default 20 (then 429); IPv6 counts per /64; `0` disables |
| `REALTIME_TIMEOUT_MS` | how long a stream lasts, default 1800000 (30 min); keep it under the host's request limit |

**Client addresses behind a proxy.** `server.forward-headers-strategy=native` (default) takes the
client address from `X-Forwarded-For` only when the proxy connects from a private network address.
If the host's proxy connects from a public address, every user looks like the same client and the
per-client limit applies to all of them together. After deploying, check it: open more than 20
streams from one network, then open one from a different network. If the second gets 429, set
`REALTIME_MAX_CONNECTIONS_PER_CLIENT=0` or configure `server.tomcat.remoteip.internal-proxies`.
Mobile carriers put many users behind one address, so watch for 429s in production.

A client that falls 64 events behind is disconnected; it reconnects and reloads the auction.

With `postgres`, the listening connection is checked every 15 s. If it is lost, the instance ends
its streams once it is listening again, so clients reconnect and reload. When the application
stops, it ends its streams first, so they do not delay the shutdown.

Behind a proxy, do not buffer or compress `text/event-stream` (the response sends
`X-Accel-Buffering: no` for nginx) and keep idle timeouts above 30 s.

## Hosting on Vercel (`Dockerfile.vercel`)

From Vercel's documentation (read 2026-11-27); not tested with a deployment:

- A request, streamed responses included, lasts at most 300 s on Hobby and 800 s on Pro and
  Enterprise by default
  ([duration](https://vercel.com/docs/functions/configuring-functions/duration)). Set
  `REALTIME_TIMEOUT_MS` below your plan's limit (for example `290000` on Hobby) so streams end
  cleanly and clients reconnect.
- A container with no traffic scales down: after 5 minutes in production, 30 seconds in previews
  ([container images](https://vercel.com/docs/functions/runtimes/container)). The pages read do not
  say whether in-process timers run between requests. Assume the `@Scheduled` jobs (auction
  settlement every minute, media indexing, housekeeping) **do not run while it is scaled down**:
  auctions would then close late. Use an always-running host, or move these jobs to an external
  scheduler before relying on them.
- With more than one instance, set `REALTIME_BROKER=postgres`. Both stream limits count per
  instance.

## Visual retrieval (pgvector)

Migration V13 enables the `vector` extension in the `extensions` schema and creates
`media_embeddings` (RLS on, no grants to `anon`/`authenticated`). The application qualifies the
type and the distance operator with that schema, so the search path does not need it. If the
migration fails with "extension vector is not available", enable it in Dashboard → Database →
Extensions and restart the service.

Visual search stays off until `RECOGNITION_EMBEDDINGS_PROVIDER` is set (ADR 0005):

| Variable | Value |
| --- | --- |
| `RECOGNITION_EMBEDDINGS_PROVIDER` | `none` (default), `gemini` (uses `GEMINI_API_KEY`) or `http` |
| `RECOGNITION_EMBEDDINGS_MODEL` | `gemini-embedding-2`, or the name the self-hosted service reports |
| `RECOGNITION_EMBEDDINGS_URL` / `RECOGNITION_EMBEDDINGS_TOKEN` | only for `http`; the token is a server-side secret |
| `RECOGNITION_HYBRID_VISUAL` / `_LEXICAL` / `_CATEGORY` | blend from `ml/tune_hybrid.py`, adding up to 1 |

After enabling it, a background job indexes the existing catalogue photos (20 every 30 s by
default) and every new upload. Progress and errors: `GET /api/v1/admin/recognition/embeddings`;
`POST /api/v1/admin/recognition/embeddings/retry-failed` re-queues failures. Recalibrate the
`RECOGNITION_*` thresholds whenever the blend changes.

## Curators (recognition review queue)

The curation endpoints (`/api/v1/admin/recognition/**`) require `ROLE_ADMIN`. There is no
endpoint to grant it; a project owner runs, in the SQL editor:

```sql
UPDATE users SET role = 'ROLE_ADMIN' WHERE email = '<curator email>';
```

The role is read from the database on every request, so it takes effect immediately and is
revoked the same way (`ROLE_USER`). Every photo a curator opens is logged with their user id.

## API documentation

The backend container is not deployed yet. Once deployed at `<backend-origin>`, publish and verify:

- Swagger UI: `https://<backend-origin>/swagger-ui.html`
- OpenAPI JSON: `https://<backend-origin>/v3/api-docs`
- Health: `https://<backend-origin>/actuator/health`

Supabase itself hosts PostgreSQL and its generated Data API; it does not run this Java/Spring application. The Data API roles are intentionally denied access to Collectioneer tables.
