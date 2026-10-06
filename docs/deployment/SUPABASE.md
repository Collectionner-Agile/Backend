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

The `supabase` Spring profile requires database and JWT secrets. It uses a five-connection Hikari pool and Flyway baseline version 6 because schema versions `V1`–`V6` were provisioned in Supabase before the API service starts. Empty databases still run the full Flyway migration chain.

## API documentation

The backend container is not deployed yet. Once deployed at `<backend-origin>`, publish and verify:

- Swagger UI: `https://<backend-origin>/swagger-ui.html`
- OpenAPI JSON: `https://<backend-origin>/v3/api-docs`
- Health: `https://<backend-origin>/actuator/health`

Supabase itself hosts PostgreSQL and its generated Data API; it does not run this Java/Spring application. The Data API roles are intentionally denied access to Collectioneer tables.
