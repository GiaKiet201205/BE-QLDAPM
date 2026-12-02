# IIG - Supabase PostgreSQL deployment

This mode **only changes PostgreSQL hosting**. React, Spring Boot APIs, Spring Security/JWT,
JPA and Prisma stay in place. The existing `docker-compose.yml` and `qlapm_pgdata`
volume remain available for offline/local demonstrations.

## Connection configuration

Supabase project is in Singapore using the **session pooler**:

- Host: `aws-0-ap-southeast-1.pooler.supabase.com`
- Port: `5432`
- Database: `postgres`
- User: `postgres.hbdhmfaypjbyrlstvgqm`

These are non-secret connection parameters. **Never commit or share the DB password.**

1. Make a private local file: `cp .env.supabase.example .env.supabase` (or copy in Explorer).
2. Replace `DB_PASSWORD` with the actual **raw** Supabase database password.
3. Replace `REPLACE_WITH_URL_ENCODED_PASSWORD` in `DATABASE_URL` and `DIRECT_URL`
   with the **percent-encoded** password. E.g. `@` becomes `%40`; `#` becomes `%23`.
   For a literal `$` in a URL, Docker Compose requires `$$`.
4. Replace the `JWT_SECRET` placeholder with a strong secret. Keep your existing JWT secret
   if you need existing JWT sessions to remain valid.
5. If you use OAuth/payment integrations, set their existing environment variables
   here as well (see `.env.example`). Do not commit the filled env file.

## Start with Supabase (internet required)

First ensure the old `backend` service is not using port 8080:

```bash
docker compose stop backend
docker compose --env-file .env.supabase -f docker-compose.supabase.yml config
docker compose --env-file .env.supabase -f docker-compose.supabase.yml up -d --build
docker compose --env-file .env.supabase -f docker-compose.supabase.yml logs -f db-init backend
```

The separate Supabase Compose stack contains only `db-init` and `backend`:
- `db-init` applies committed Prisma migrations via `prisma migrate deploy`.
- On an initially empty database, `seed-if-empty.js` loads demo data. On a populated database,
  it **skips seed** to preserve existing records.
- Spring Boot starts after `db-init` succeeds and validates schema with Hibernate.

The first run **creates a fresh Supabase database populated with demo seed**, not a copy
of your existing Docker database. To preserve real existing local data, first back up
the local DB and plan a separate PostgreSQL export/import. Do not run destructive reset
or re-seed on a database with valuable records.

## Switch back to local/offline Docker PostgreSQL

```bash
docker compose --env-file .env.supabase -f docker-compose.supabase.yml stop backend
docker compose up -d --build
```

Local mode remains in `docker-compose.yml` and uses `qlapm_pgdata`. Do **not**
run `docker compose down -v` unless you explicitly intend to delete local DB volumes.

## Troubleshooting

- `password authentication failed`: verify Supabase DB password and URL-encoding.
- `connection refused` / timeout: check Internet, project status, session-pooler
  host and port 5432.
- `Hibernate validate` fails: inspect migration logs first; do not use `ddl-auto:update`
  as a shortcut.
- `seed` fails: inspect `db-init` logs, avoid manually re-seeding populated data.
- For a controlled PostgreSQL cut-over, migrate a verified backup and test critical
  login, class, student and store flows before relying on Supabase for a presentation.
