# Deploy

One Docker Compose stack that serves plain HTTP on one port (`LISTEN`, default `127.0.0.1:20080`). Put your own
reverse proxy (nginx or similar) in front for TLS. It includes a self-hosted [Supabase](#supabase) (Postgres and
Auth), so all app data lives on this host.

| Service | What | Reachable at |
|---|---|---|
| `caddy` | Web app, routes `/v1`, `/feed` and `/health` to the server | `LISTEN` |
| `server` | Ktor API and connectors | through `caddy` only |
| `auth` | Supabase Auth (sign-in, tokens) | through `caddy` at `/auth/v1` |
| `db` | Supabase Postgres, for the server and Auth | inside the stack only |

CI builds both images on every push to `main` and pushes them to GHCR:
`ghcr.io/frinshy/tumplanner-server` and `ghcr.io/frinshy/tumplanner-web`, tagged `latest` and `dev-<build number>`,
for amd64 and arm64. The server runs with a read-only root file system.

## Set up a server

1. Install Docker with the compose plugin.
2. Copy `deploy/docker-compose.yml` and `deploy/.env.example` to a folder on the server. Rename `.env.example` to `.env`.
   No other files and no checkout are needed.
3. Fill in `.env`:
   - `SECRETS_ENCRYPTION_KEY`: a new one (`openssl rand -base64 32`), or the old one if you move a server along
     with its database. Keep a copy elsewhere. Without it, stored connector links cannot be decrypted.
   - `SUPABASE_URL`: the public address the reverse proxy serves, for example `https://uni.example.com`.
   - `POSTGRES_PASSWORD`, `AUTH_JWT_SECRET`, `AUTH_JWT_KEYS`: run `sh deploy/supabase-keys.sh` (from a checkout,
     anywhere with node or Docker) and paste what it prints. Keep a copy elsewhere with `SECRETS_ENCRYPTION_KEY`.
   - `ALLOWED_EMAILS`: your address, so no other account can use the server.
   - `LISTEN`: keep `127.0.0.1:20080` if the proxy runs on the same machine.
4. The repository is private, so its images are too. Log in once with a GitHub token that has `read:packages`:
   `echo <token> | docker login ghcr.io -u <github user> --password-stdin`
5. Start it and check it:

```sh
docker compose up -d
curl http://127.0.0.1:20080/health                      # prints ok
curl http://127.0.0.1:20080/auth/v1/health              # Auth's version
curl http://127.0.0.1:20080/auth/v1/.well-known/jwks.json  # the public signing key
```

6. Point the reverse proxy at it (below).
7. Create your account in the app (Sign up). Then set `AUTH_DISABLE_SIGNUP=true` in `.env` and run
   `docker compose up -d` again, so nobody else can create one. `ALLOWED_EMAILS` guards the API either way.

## Reverse proxy (nginx)

```nginx
server {
    listen 443 ssl;
    server_name uni.example.com;
    # ssl_certificate ...;

    client_max_body_size 10m;
    location / {
        proxy_pass http://127.0.0.1:20080;
        proxy_http_version 1.1;
        proxy_set_header Host $host;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_buffering off;
    }
}
```

Without TLS (LAN testing only), browser notifications do not work in the web app (they need a secure context), and
the Supabase access token sent to the API is unencrypted.

## Supabase

The stack runs Supabase itself, nothing outside the host: its Postgres image (`db`) and its Auth service (`auth`,
GoTrue). Nothing else from Supabase runs (no Studio, REST API, Realtime or Storage), because the apps only use
email and password sign-in and the server's own API. Neither service publishes a port. `caddy` serves Auth at
`/auth/v1`, so `SUPABASE_URL` is the stack's own public address, and the server checks tokens against Auth's keys
inside the stack. All data is in the `db-data` folder next to `docker-compose.yml`, Postgres's config in `db-config` (both
created on the first start; owned by the container's postgres user, so delete them with `sudo`). Put your own Postgres
settings in `db-config/conf.d/zz-local.conf`: the image's own files there are refreshed on every start.

- Sign-ups: without SMTP settings, new accounts are confirmed at once (`AUTH_AUTOCONFIRM=true`). Set the `SMTP_*`
  values and `AUTH_AUTOCONFIRM=false` to require email confirmation. Password reset mails also need SMTP.
- `POSTGRES_PASSWORD` is applied when the database is first created. To change it later, change it in Postgres too:
  `docker compose exec db psql -U supabase_admin -d postgres`, then `ALTER USER postgres WITH PASSWORD '...';` and
  the same for `supabase_auth_admin`.
- `AUTH_JWT_KEYS` holds the signing key. Replacing it signs everyone out.
- No Studio, so manage accounts with SQL: `docker compose exec db psql -U postgres`, then for example
  `select id, email, created_at from auth.users;`.
- Moving from Supabase's cloud: nothing is copied over. New accounts get new user IDs, so old app data (schema
  `app`) does not match them. Start fresh, or dump and restore both the `auth` and `app` schemas.

## Update

```sh
docker compose pull && docker compose up -d
```

Set `TUMPLANNER_VERSION=dev-<n>` in `.env` to pin a build instead of `latest`.

Coming from a stack that was still called UniPlaner: the data in `db-data` carries over, but the containers were
created under the old project name. Stop them once before the first `up`: `docker compose -p uniplaner-prod down`.
Rename `UNIPLANER_VERSION` in `.env` to `TUMPLANNER_VERSION` if you pinned a build. The images are now
`ghcr.io/frinshy/tumplanner-*`.

## Apps

- Web: served by this stack. It reads `SUPABASE_URL` and `APP_API_URL` from `.env` at runtime (`/config.js`).
  Leave `APP_API_URL` empty: the web app then talks to the address it was opened at.
- Android and desktop: enter the server on the sign-in screen, for example `https://uni.example.com` with an empty
  port. The default built into CI releases is the repository variable `APP_API_URL`. Their sign-in address is
  built in: set the repository variable `SUPABASE_URL` to the same value as in `.env` (the publishable key can be
  any non-empty value, nothing checks it).

## Build the images yourself

`deploy/build.sh` builds the server and web app from a checkout into local images and starts the stack with them
(`docker-compose.build.yml`). It needs a JDK and the Android SDK as well as Docker.

## Logs and backups

- Logs: `docker compose logs -f server`.
- Back up the database yourself, for example nightly:
  `docker compose exec -T db pg_dump -U postgres -Fc postgres > tumplanner-$(date +%F).dump`.
  Without the `db-data` folder or a dump, all accounts and app data are gone.
- Keep `SECRETS_ENCRYPTION_KEY` somewhere other than this machine.
