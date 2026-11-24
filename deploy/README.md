# Deploy

One Docker Compose stack that serves plain HTTP on one port (`LISTEN`, default `127.0.0.1:20080`). Put your own
reverse proxy (nginx or similar) in front for TLS. The database is Supabase, so the host keeps no app data.

| Service | What | Reachable at |
|---|---|---|
| `caddy` | Web app, routes `/v1` and `/health` to the server | `LISTEN` |
| `server` | Ktor API and connectors | through `caddy` only |

CI builds both images on every push to `main` and pushes them to GHCR:
`ghcr.io/frinshy/uniplanner-server` and `ghcr.io/frinshy/uniplanner-web`, tagged `latest` and `dev-<build number>`,
for amd64 and arm64. The server runs with a read-only root file system.

## Set up a server

1. Install Docker with the compose plugin.
2. Copy `deploy/docker-compose.yml` and `deploy/.env.example` to a folder on the server. Rename `.env.example` to `.env`.
   No other files and no checkout are needed.
3. Fill in `.env`:
   - `SECRETS_ENCRYPTION_KEY`: a new one (`openssl rand -base64 32`), or the old one if you move a server that uses
     the same database. Keep a copy elsewhere. Without it, stored connector links cannot be decrypted.
   - `DATABASE_*`, `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEY`.
   - `ALLOWED_EMAILS`: your address, so no other Supabase account can use the server.
   - `LISTEN`: keep `127.0.0.1:20080` if the proxy runs on the same machine.
4. The repository is private, so its images are too. Log in once with a GitHub token that has `read:packages`:
   `echo <token> | docker login ghcr.io -u <github user> --password-stdin`
5. Start it and check it:

```sh
docker compose up -d
curl http://127.0.0.1:20080/health      # prints ok
```

6. Point the reverse proxy at it (below).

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

## Update

```sh
docker compose pull && docker compose up -d
```

Set `UNIPLANER_VERSION=dev-<n>` in `.env` to pin a build instead of `latest`.

## Apps

- Web: served by this stack. It reads `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEY` and `APP_API_URL` from `.env` at
  runtime (`/config.js`). Leave `APP_API_URL` empty: the web app then talks to the address it was opened at.
- Android and desktop: enter the server on the sign-in screen, for example `https://uni.example.com` with an empty
  port. The default built into CI releases is the repository variable `APP_API_URL`.

## Build the images yourself

`deploy/build.sh` builds the server and web app from a checkout into local images and starts the stack with them
(`docker-compose.build.yml`). It needs a JDK and the Android SDK as well as Docker.

## Logs and backups

- Logs: `docker compose logs -f server`.
- The database is Supabase. Check what your plan includes, or schedule `pg_dump` yourself.
- Keep `SECRETS_ENCRYPTION_KEY` somewhere other than this machine.
