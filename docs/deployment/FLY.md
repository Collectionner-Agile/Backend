# Deploying on Fly.io

`fly.toml` runs the API as one always-on machine (1 GB) in `gru` (São Paulo), next to the
Supabase database described in [SUPABASE.md](SUPABASE.md). Nothing here has been deployed yet:
the image and settings were checked locally against a test PostgreSQL.

It has to stay on: expired auctions are closed by a timer inside the application, notifications
are written in the background, and live auction streams stay open.

## Before the first deploy

1. **Supabase:** make sure the `collectioneer` project is active (restore it if it is paused).
   In Project → Connect, copy the **Session pooler** host and user (port 5432, not 6543).
2. **Fly.io:** create the account and add a payment method, install
   [flyctl](https://fly.io/docs/flyctl/install/), and run `fly auth login`.
3. From the repository root, create the app. If the name is taken, pick another and put it in
   `fly.toml`:

```powershell
fly apps create collectioneer-api
```

## Secrets

Type these yourself; never commit them or paste them into chats or tickets.

| Secret | Value |
| --- | --- |
| `DATABASE_URL` | `jdbc:postgresql://<session-pooler-host>:5432/postgres?sslmode=require` |
| `DATABASE_USERNAME` | `postgres.<project-ref>`, as shown by Supabase |
| `DATABASE_PASSWORD` | the database password |
| `JWT_SECRET` | a new random value of at least 32 bytes, used only here |

`fly secrets set` leaves what you type in the shell history. `fly secrets import` reads
`NAME=value` lines from standard input instead: run it, paste the lines, then press Ctrl+Z and
Enter (Windows) or Ctrl+D (Linux, macOS).

```powershell
fly secrets import --stage
```

To create a `JWT_SECRET` in PowerShell 7:

```powershell
[Convert]::ToBase64String([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(48))
```

Each feature below stays off until its settings exist (details in SUPABASE.md):

| Feature | Settings |
| --- | --- |
| Photo recognition | `GEMINI_API_KEY` |
| Password reset and auction e-mails | `MAIL_PROVIDER=smtp`, `MAIL_FROM`, `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD` |
| Images in Storage instead of the database | `MEDIA_STORAGE_PROVIDER=supabase`, `RECOGNITION_TRAINING_STORAGE=supabase`, `SUPABASE_URL`, `SUPABASE_SERVICE_ROLE_KEY` (create the buckets first) |
| A web front end | `FRONTEND_URL`, `CORS_ALLOWED_ORIGINS` |

## Deploy

Keep `--ha=false`: without it, the first deploy creates two machines, which would need
`REALTIME_BROKER=postgres` and costs twice as much.

```powershell
fly deploy --ha=false
```

## Check it

1. **Start-up:** in `fly logs`, Flyway reports the schema version and the application reports
   `Started`. The database must end at the newest migration in `src/main/resources/db/migration`.
2. **Health:** `https://<app>.fly.dev/actuator/health` answers `{"status":"UP"}`.
3. **Auctions close on time:** leave a short auction to end with no traffic, then check that it
   closed and that the notifications arrived.
4. **Live limit per client** (not verified against Fly's real proxy): open more than 20 live
   streams from one network, then one from another. If the second gets 429, the application is
   not reading each client's address; set `REALTIME_MAX_CONNECTIONS_PER_CLIENT=0` while you find
   out why.
5. **App:** build it against the new address and try it on a phone:

```powershell
flutter build apk --release --dart-define=API_BASE_URL=https://<app>.fly.dev
```

## Later

- **More than one machine:** set `REALTIME_BROKER=postgres` first.
- **Putting another proxy or CDN in front of Fly:** `Fly-Client-IP` would then hold that proxy's
  address; change `SERVER_TOMCAT_REMOTEIP_REMOTEIPHEADER`.
