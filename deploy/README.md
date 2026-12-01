# Deploy

One Docker Compose stack with the server, the web app and a self-hosted [Supabase](#supabase) (Postgres and Auth),
so all app data lives on this host. It either gets a TLS certificate itself or serves plain HTTP on one port for
whatever you already use in front: nginx, Caddy, Traefik, a Cloudflare Tunnel or Tailscale.

| Service | What | Reachable at |
|---|---|---|
| `caddy` | Serves the web app, passes API requests (`/v1`, `/feed`, `/health`, …) to the server, optionally does HTTPS | `LISTEN` (and `LISTEN_HTTPS`) |
| `server` | Ktor API and connectors | through `caddy` only |
| `auth` | Supabase Auth (sign-in, tokens) | through `caddy` at `/auth/v1` |
| `db` | Supabase Postgres, for the server and Auth | inside the stack only |
| `backup` | Optional daily `pg_dump` ([backups](#logs-and-backups)) | nothing |

CI builds the images and pushes them to GHCR as `ghcr.io/frinshy/tumplanner-server` and
`ghcr.io/frinshy/tumplanner-web`, for amd64 and arm64 (so a Raspberry Pi 4 or 5 works too): every push to `main` as
`latest` and `dev-<build number>`, every release as `<version>` (for example `0.2.0`) and `stable`. The server runs
with a read-only root file system.

**Requirements:** Linux, macOS or Windows with Docker and Docker Compose 2.23.1 or newer (`docker compose version`).
Docker Desktop is fine. No checkout of this repository is needed.

## Set up a server

In an empty folder on the server:

```sh
curl -fsSLO https://raw.githubusercontent.com/Frinshy/TumPlanner/main/deploy/setup.sh && sh setup.sh
docker compose up -d
```

`setup.sh` downloads `docker-compose.yml` and `.env.example`, asks for the public address, [how the server is
reached](#reaching-the-server) and which email addresses may use it, and writes `.env` with fresh secrets. It never
overwrites an existing `.env`. Without a terminal, give the answers as `PUBLIC_URL`, `HTTPS` (`auto` or `proxy`) and
`ALLOWED_EMAILS` in the environment.

Keep a copy of `.env` somewhere other than this machine. `SECRETS_ENCRYPTION_KEY` in it decrypts the stored
connector links, and the Supabase keys sign everyone in; without them a restored database is of little use.

Then:

1. Check it: `docker compose ps` shows every service healthy after a minute or so, and `curl <PUBLIC_URL>/health`
   prints `ok` (or `curl http://127.0.0.1:20080/health` before your proxy is set up).
2. With `proxy`, set up the proxy or tunnel ([below](#reaching-the-server)).
3. Open the address, create your account (Sign up). Then set `AUTH_DISABLE_SIGNUP=true` in `.env` and run
   `docker compose up -d` again, so nobody else can create one. Do it right away: until then anyone who finds the
   address can sign up, and the first to sign up with an address in `ALLOWED_EMAILS` gets it ([Security](#security)).

### By hand

Download [`docker-compose.yml`](docker-compose.yml) and [`.env.example`](.env.example) into a folder and rename the
latter to `.env`:

```sh
curl -fsSL -O https://raw.githubusercontent.com/Frinshy/TumPlanner/main/deploy/docker-compose.yml \
           -o .env https://raw.githubusercontent.com/Frinshy/TumPlanner/main/deploy/.env.example
```

Fill in `PUBLIC_URL` and `ALLOWED_EMAILS`, and paste the output of `sh setup.sh --secrets` (on any machine with node
or Docker; it only prints) over the empty secret lines. Every setting is explained in `.env.example`.

## Reaching the server

Use HTTPS for anything but a quick test on your LAN: installing the web app (PWA), offline use and browser
notifications need it, and without it passwords, sign-in tokens and your data travel unencrypted. Anyone on the same
network (a shared or public Wi-Fi, for example) could read them, or answer in the server's place and send the
sign-in to a page of their own. That is why the apps show **Connection not encrypted** on the sign-in screen and in
Settings whenever the server or its sign-in is a plain `http://` address (`localhost` excepted), and the server logs
a warning on every start. The warning goes away once `PUBLIC_URL` and the address in the apps start with `https://`.

### HTTPS by the stack itself

For a server with a public IP and a domain pointing at it, and nothing else on ports 80 and 443. Answer `auto` in
`setup.sh`, or set in `.env`:

```sh
PUBLIC_URL=https://uni.example.com
SITE_ADDRESS=uni.example.com
LISTEN=80
LISTEN_HTTPS=443
```

Caddy in the stack gets a Let's Encrypt certificate and renews it; HTTP redirects to HTTPS.

### Your own reverse proxy

The default (`proxy`): the stack serves plain HTTP on `LISTEN` (`127.0.0.1:20080`) and the proxy does TLS. Use
`0.0.0.0:20080` if the proxy runs on another machine.

nginx:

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

Caddy (on the host):

```caddy
uni.example.com {
    reverse_proxy 127.0.0.1:20080
}
```

Traefik (running in Docker, with an external network `traefik`, an entry point `websecure` and a certificate resolver
`letsencrypt`; adjust the names to yours). Put this in `docker-compose.override.yml` next to `docker-compose.yml`,
which Compose reads automatically:

```yaml
services:
  caddy:
    networks: [default, traefik]
    labels:
      traefik.enable: "true"
      traefik.docker.network: traefik
      traefik.http.routers.tumplanner.rule: Host(`uni.example.com`)
      traefik.http.routers.tumplanner.entrypoints: websecure
      traefik.http.routers.tumplanner.tls.certresolver: letsencrypt
      traefik.http.services.tumplanner.loadbalancer.server.port: "80"
networks:
  traefik:
    external: true
```

### Cloudflare Tunnel

For a machine at home without a public IP or port forwarding, with a domain on Cloudflare. In the Cloudflare
dashboard (Zero Trust, Networks, Tunnels) create a tunnel, add a public hostname such as `uni.example.com` with the
service `http://caddy:80`, and copy the tunnel token. Add it to `.env` as `CLOUDFLARE_TUNNEL_TOKEN=...` and put this in
`docker-compose.override.yml`:

```yaml
services:
  cloudflared:
    image: cloudflare/cloudflared:latest
    restart: unless-stopped
    command: tunnel --no-autoupdate run
    environment:
      TUNNEL_TOKEN: ${CLOUDFLARE_TUNNEL_TOKEN}
```

`PUBLIC_URL` is `https://uni.example.com`; `LISTEN` can stay on `127.0.0.1`.

### Tailscale

For a private server only you (and your devices) reach, with no port open to the internet. Enable MagicDNS and
HTTPS certificates for your tailnet in the Tailscale admin console, then on the server:

```sh
sudo tailscale serve --bg 20080
```

`PUBLIC_URL` is the address it prints, for example `https://pi.tail1234.ts.net`. Your phone and laptop need
Tailscale running to reach it.

## Supabase

The stack runs Supabase itself, nothing outside the host: its Postgres image (`db`) and its Auth service (`auth`,
GoTrue). Nothing else from Supabase runs (no Studio, REST API, Realtime or Storage), because the apps only use
email and password sign-in and the server's own API. Neither service publishes a port. `caddy` serves Auth at
`/auth/v1`, so `PUBLIC_URL` is also the Supabase address, and the server checks tokens against Auth's keys inside the
stack.

All data is in the Docker volume `db-data`, Postgres's config in `db-config` (`DB_DATA` and `DB_CONFIG` in `.env`;
Compose prefixes the volume names with `tumplanner-prod_`). Set them to paths such as `./db-data` to keep them in
folders next to `docker-compose.yml` instead; those are owned by the container's postgres user, so delete them with
`sudo`. An `.env` from before these settings existed has neither line and keeps using the `./db-data` and
`./db-config` folders, so updating does not move anything.

Put your own Postgres settings in `conf.d/zz-local.conf` in the config volume, for example
`docker compose exec db sh -c 'cat > /etc/postgresql-custom/conf.d/zz-local.conf' < zz-local.conf`. The image's own
files there are refreshed on every start.

- Sign-ups: without SMTP settings, new accounts are confirmed at once (`AUTH_AUTOCONFIRM=true`). Set the `SMTP_*`
  values and `AUTH_AUTOCONFIRM=false` to require email confirmation. Password reset mails also need SMTP.
- `POSTGRES_PASSWORD` is applied when the database is first created. To change it later, change it in Postgres too:
  `docker compose exec db psql -U supabase_admin -d postgres`, then `ALTER USER postgres WITH PASSWORD '...';` and
  the same for `supabase_auth_admin`.
- `AUTH_JWT_KEYS` holds the signing key. Replacing it signs everyone out.
- No Studio, so manage accounts with SQL: `docker compose exec db psql -U postgres`, then for example
  `select id, email, created_at from auth.users;`.

## Update

```sh
docker compose pull && docker compose up -d
```

`TUMPLANNER_VERSION` in `.env` picks the images: `stable` (newest release, the default), `latest` (newest build of
`main`), a release such as `0.2.0`, or a dev build such as `dev-57`.

`.env` files from older versions keep working: `SUPABASE_URL` is read when `PUBLIC_URL` is missing, and the database
stays in the `./db-data` folder.

## Apps

- Web: served by this stack, and installable as an app from the browser. It reads `PUBLIC_URL` and `APP_API_URL`
  from `.env` at runtime (`/config.js`). Leave `APP_API_URL` empty: the web app then talks to the address it was
  opened at.
- Android and desktop: enter your server on the sign-in screen, for example `https://uni.example.com` with an empty
  port. Type the `https://`: an address without one means `http://`, and the app then warns that the connection is
  not encrypted. The app asks the server where to sign in (`/auth-config`), so nothing else needs configuring. The released
  apps have the placeholder `https://tumplanner.example.com` as their default. To build apps that point at your
  server by default, set `APP_API_URL` and `SUPABASE_URL` when building, or as repository variables for CI.

## Security

What the stack does on its own, and what is up to you.

**Who can use the server.** Two settings in `.env`, both worth setting:

- `ALLOWED_EMAILS`: the accounts the server accepts, comma separated, case does not matter. Any other account can
  sign in to Auth but gets a `401` from the server, so it cannot store or read anything, and the apps sign it out again. Empty
  lets every account in, and the server logs a warning about it on every start.
- `AUTH_DISABLE_SIGNUP=true`: no new accounts at all. Set it once your own account (and those of anyone you share
  the server with) exists. To add someone later, set it to `false`, let them sign up, and set it back.

With `AUTH_AUTOCONFIRM=true` (the default, no SMTP) Auth does not check that an address belongs to whoever signs up
with it. So an address in `ALLOWED_EMAILS` whose owner has not signed up yet can be taken by anyone who knows it. Sign
up right after adding an address, and keep sign-ups off otherwise; or set up SMTP and `AUTH_AUTOCONFIRM=false`, so
every new account has to confirm its address by mail ([Supabase](#supabase)).

**Encryption in transit.** Use HTTPS ([Reaching the server](#reaching-the-server)). The stack itself never sends
anything unencrypted beyond your machine: Postgres, Auth and the server only talk inside Docker's network.

**Stored secrets.** Connector links, tokens and session cookies are encrypted in the database with
`SECRETS_ENCRYPTION_KEY` (AES-256-GCM, each bound to its account). They are never sent back to the apps and are cut
out of error messages and logs. TumPlanner never asks for or stores a TUM password.

**Limits per account.** So that one account (or a leaked token) cannot flood the server or, through it, TUM's
services. Above a limit the server answers `429` and the apps show "too many requests from this account; wait a
few minutes and try again". Normal use never gets near them.

| What | Limit |
|---|---|
| All API requests | 600 per minute |
| Connecting, disconnecting and "Sync now" of a source, Artemis course links | 30 per 10 minutes |
| TUMonline token requests (each one makes TUMonline mail the TUM ID's owner) | 5 per hour |

Request bodies are limited to 10 MB by `caddy`.

**The web app.** `caddy` sends a Content-Security-Policy: only the app's own scripts run, nothing inline, and the page
cannot be shown inside another site's frame. So embedding the web app in an `<iframe>` (a dashboard, for example) does
not work, on purpose. The API and sign-in addresses the page may call are `PUBLIC_URL`, `APP_API_URL`, the address it
was opened at, and any `https://` address.

## Troubleshooting

| What you see | Why, and what to do |
|---|---|
| **Connection not encrypted** in the apps | The server address or `PUBLIC_URL` starts with `http://`. Put HTTPS in front ([Reaching the server](#reaching-the-server)), set `PUBLIC_URL` to the `https://` address, `docker compose up -d`, and enter the `https://` address in the apps. Harmless on a home network you trust. |
| Sign-in works, then "missing, invalid or expired token, or account not allowed" and you are signed out again | The account's email is not in `ALLOWED_EMAILS`. Add it to `.env` and run `docker compose up -d` (a restart alone does not reread `.env`). |
| Sign-in keeps failing on a fresh stack, "Signups not allowed for this instance" | `AUTH_DISABLE_SIGNUP=true` was set before the account existed. Set it to `false`, `docker compose up -d`, sign up, then set it back. |
| "too many requests from this account; wait a few minutes and try again" | A per-account limit ([Security](#security)). Wait; the budget refills by itself. |
| The web app stays blank, and the browser console (F12) shows "Content-Security-Policy" errors | The page calls an address the policy does not list: usually `APP_API_URL` or `PUBLIC_URL` on another `http://` address. Use `https://`, or leave `APP_API_URL` empty so the web app uses the address it was opened at. |
| The web app does not show inside an `<iframe>` | Blocked on purpose (clickjacking). Open it directly. |
| `docker compose logs server` shows `ALLOWED_EMAILS is empty` or `Sign-in (...) is plain http` at start | The two settings above: set `ALLOWED_EMAILS`, and use an `https://` `PUBLIC_URL`. Both are warnings; the server runs anyway. |

## Build the images yourself

`deploy/build.sh` builds the server and web app from a checkout into local images and starts the stack with them
(`docker-compose.build.yml`). It needs a JDK and the Android SDK as well as Docker.

## Logs and backups

- Logs: `docker compose logs -f server`.
- Backups: add `COMPOSE_PROFILES=backup` to `.env` and run `docker compose up -d`. The `backup` service then writes
  `tumplanner-<date>.dump` into `BACKUP_DIR` (`./backups`) once a day and deletes dumps older than
  `BACKUP_KEEP_DAYS` (14). `docker compose logs backup` shows each run. Copy the folder off the machine, for example
  with your usual backup tool.
- A dump by hand: `docker compose exec -T db pg_dump -U postgres -Fc postgres > tumplanner-$(date +%F).dump`.
- Without the `db-data` volume or a dump, all accounts and app data are gone. Keep `.env` (with
  `SECRETS_ENCRYPTION_KEY`) somewhere other than this machine.
