# Deploying on Railway

One Railway project holds two services: this API, built from the `Dockerfile`, and a PostgreSQL
with `pgvector`. The application has not been deployed there yet: the image and settings were checked
locally. The facts about Railway come from its documentation, read on 2026-11-27, and, where this
guide says so, from the dashboard of a trial account on 2026-11-28; screens and names can change.

Settings live in the dashboard, not in a file: `railway.json` is
[deprecated](https://docs.railway.com/config-as-code) and new services cannot use it.

## 1. Database

1. Create the project, then add the **pgvector** template (https://railway.com/deploy/3jJFCA). It
   runs PostgreSQL 18. The plain PostgreSQL template does
   [not include pgvector](https://docs.railway.com/databases/postgresql), and migration V13 needs it.
2. Region: **US East (Virginia)** for the database and, later, the API. Railway lists
   [no South American region](https://docs.railway.com/deployments/regions); what matters most is
   that both are in the same one.
3. [Backups](https://docs.railway.com/volumes/backups) of its volume are off until you turn them
   on, and the dashboard asked for the **Pro** plan to create or schedule one. With Pro,
   schedule one daily. Without it, the data has no automatic copy: fine for trying the app, but
   arrange a copy that you have restored once before there is data you care about.
4. The template also gave the database a **public address** (a TCP proxy under Networking). The
   API does not use it. Unless you need to reach the database from your own computer, remove it
   (not tried yet: check afterwards that the database is still online).

There is no SQL to run by hand. On its first start the application creates the tables, and the
three roles that migration V5 expects (`db/migration/beforeMigrate.sql`).

## 2. API service

Add a service from the GitHub repository, branch `main`. Railway finds the `Dockerfile`. Do not
deploy it before its variables exist.

### Variables

Replace `pgvector` below with the name of your database service, and check the `PG...` names in
that service's Variables tab. They are references: Railway fills them in, and you copy no password.

**Use `PGHOST_PRIVATE` and `PGPORT_PRIVATE`.** In the pgvector template `PGHOST` is the database's
**public** address: the dashboard marks it with a warning, and traffic through it is billed.

| Variable | Value |
| --- | --- |
| `SPRING_PROFILES_ACTIVE` | `railway` (the image's default is `supabase`) |
| `DATABASE_URL` | `jdbc:postgresql://${{pgvector.PGHOST_PRIVATE}}:${{pgvector.PGPORT_PRIVATE}}/${{pgvector.PGDATABASE}}` |
| `DATABASE_USERNAME` | `${{pgvector.PGUSER}}` |
| `DATABASE_PASSWORD` | `${{pgvector.PGPASSWORD}}` |
| `JWT_SECRET` | a new random value of at least 32 bytes, used only here |
| `RAILWAY_DEPLOYMENT_DRAINING_SECONDS` | `45` |

Do not use a `DATABASE_URL` that starts with `postgresql://`: the application needs the `jdbc:`
form above.

**Do not skip the draining seconds.** By default Railway
[stops the old deployment at once](https://docs.railway.com/deployments/deployment-teardown): on
every deploy, notifications waiting to be written would be lost.

Type `JWT_SECRET` into the dashboard yourself, and never commit it or paste it into a chat. To
create one in PowerShell 7:

```powershell
[Convert]::ToBase64String([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(48))
```

Each feature below stays off until its variables exist (details in [SUPABASE.md](SUPABASE.md)):

| Feature | Variables |
| --- | --- |
| Photo recognition | `GEMINI_API_KEY` |
| Password reset and auction e-mails | `MAIL_PROVIDER=smtp`, `MAIL_FROM`, `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD` |
| A web front end | `FRONTEND_URL`, `CORS_ALLOWED_ORIGINS` |

**Images** are kept in the database. That is enough to start, but it grows the database and its
backups. The other option the code has is Supabase Storage (SUPABASE.md).

### Settings

| Setting | Value |
| --- | --- |
| Region | the same as the database |
| Healthcheck path | `/actuator/health` |
| Replicas | 1 (before adding more, set `REALTIME_BROKER=postgres`) |
| Serverless (app sleeping) | **off**: auctions close on a timer inside the application |
| Networking → Generate domain | gives the public `https://....up.railway.app` address |

Railway checks the health path only [while deploying](https://docs.railway.com/deployments/healthchecks);
it does not watch the service afterwards.

## 3. Check it

A new database has **no communities**, and the app asks for one to publish a piece: create the
first ones in the app before trying anything else.

1. **Start-up:** in the deploy logs the profile is `railway`, Flyway ends at the newest version in
   `src/main/resources/db/migration`, and the application reports `Started`.
2. **Health:** `https://<domain>/actuator/health` answers `{"status":"UP"}`.
3. **Auctions close on time:** let a short auction end with no traffic; check that it closed and
   that the notifications arrived.
4. **Live limit per client** (not verified against Railway's real proxy): open more than 20 live
   streams from one network, then one from another. If the second gets 429, the application is
   not reading each client's address; set `REALTIME_MAX_CONNECTIONS_PER_CLIENT=0` while you find
   out why.
5. **Sign-in limit per client** (not verified against Railway's real proxy either): from one
   network, fail to sign in to one account 10 times; the next try from there gets 429. From another
   network, the right password must still sign in. If that one gets 429 too, all clients share one
   address: while you find out why, set `AUTH_LIMIT_LOGIN_PER_CLIENT`,
   `AUTH_LIMIT_LOGIN_PER_CLIENT_ACCOUNT`, `AUTH_LIMIT_REGISTER_PER_CLIENT`,
   `AUTH_LIMIT_FORGOT_PER_CLIENT` and `AUTH_LIMIT_RESET_PER_CLIENT` to `0`. The limits per account
   and per e-mail address stay on.
6. **Redeploy** with the app open on a phone: live updates come back by themselves, and the logs
   do not show queued notifications being dropped.
7. **Restore a backup** (or your own copy) once, before there is data you care about.
8. **App:** build it against the new address and try it on a phone:

```powershell
flutter build apk --release --dart-define=API_BASE_URL=https://<domain>
```

## Later

- Live streams end after 14 minutes, because Railway
  [closes any request at 15](https://docs.railway.com/networking/public-networking/specs-and-limits).
  The app reconnects by itself.
- **A CDN or another proxy in front of Railway:** check what `X-Real-IP` then holds.
