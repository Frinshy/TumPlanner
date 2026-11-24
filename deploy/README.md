# Deploy on the LAN (192.168.151.200, testing)

One Docker Compose stack on this machine, served over plain HTTP at `http://192.168.151.200`.
The database is Supabase, so the host keeps no app data.

| Service | What | Reachable at |
|---|---|---|
| `caddy` | Web app, reverse proxy (HTTP only) | `http://192.168.151.200` |
| `server` | Ktor API and connectors | `http://192.168.151.200/v1/*` and `/health` through Caddy only |

The server runs with a read-only root file system.

Caddy answers on port 80 for any host name or IP. Consequences of plain HTTP:

- Browser notifications do not work in the web app (they need a secure context). Android and desktop notifications work.
- Traffic, including the Supabase access token sent to the API, is unencrypted on the LAN.

## One-time setup

1. Install Docker with the compose plugin.
2. Open port 80/tcp in the host firewall for the LAN.
3. Create `deploy/.env` from `deploy/.env.example` (gitignored).
   - Use a new `SECRETS_ENCRYPTION_KEY` (`openssl rand -base64 32`) and keep a copy elsewhere. Without it, stored connector links cannot be decrypted.
   - Set `ALLOWED_EMAILS` to your address so no other Supabase account can use the server.

## Deploy

```sh
deploy/deploy.sh                # host defaults to 192.168.151.200
```

The script builds the server and the web app with `APP_API_URL=http://192.168.151.200`, puts them in
`deploy/server/dist` and `deploy/web` (gitignored), and runs `docker compose up -d --build` in `deploy/`.

Then check `curl http://192.168.151.200/health` (it prints `ok`).

Build the Android and desktop apps with `APP_API_URL=http://192.168.151.200` (in the root `.env` or the environment).
Android release builds allow cleartext HTTP only to `192.168.151.200` (`androidApp/src/main/res/xml/network_security_config.xml`).

## After the first deploy

- **Logs:** `docker compose logs -f server` in `deploy/`.

## Backups

- The database is Supabase. Check what your plan includes, or schedule `pg_dump` yourself.
- The Caddy config lives in Docker volumes. It can be recreated.
- Keep `SECRETS_ENCRYPTION_KEY` somewhere other than this machine.
