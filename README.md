# TumPlanner

A personal study app for the TUM Informatik B.Sc. See [PLAN.md](PLAN.md) for features, integrations and the order of work.

## Modules

| Module | What |
|---|---|
| `shared` | Models, sync engine (CRDT records, HLC, outbox), REST DTOs. Android, JVM and wasmJs |
| `composeApp` | Compose Multiplatform UI for Android, desktop and web |
| `androidApp` | Thin Android application module |
| `server` | Ktor backend: Supabase JWT auth, sync API, connectors |

## Develop

Requirements: JDK 25+, Android SDK with platform `android-37.1`, Docker (for Postgres and the Testcontainers tests).

```sh
cp .env.example .env               # fill in DATABASE_PASSWORD, SECRETS_ENCRYPTION_KEY, SUPABASE_URL
git config core.hooksPath .githooks # gitleaks pre-commit hook
docker compose up -d postgres
./gradlew build                     # lint, detekt, all tests, Android debug build
set -a; . ./.env; set +a; ./gradlew :server:run
```

- Desktop: `./gradlew :composeApp:run`
- Web: `./gradlew :composeApp:wasmJsBrowserDevelopmentRun` (serves on http://localhost:8081, the origin in `ALLOWED_ORIGINS`)
- Desktop install on Arch/CachyOS: `packaging/arch/install.sh` builds the app and installs it as the pacman package `tumplanner`
  (`--ci` takes the `.deb` of the newest dev build from GitHub instead). Run again to update; `sudo pacman -R tumplanner` removes it.
- Android: `./gradlew :androidApp:installDebug` (or `installRelease` to judge performance: debug builds of Compose stutter), then `adb reverse tcp:8080 tcp:8080` so the device reaches the local server

The apps read `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEY` and `APP_API_URL` from the environment or `.env` at build time
(`composeApp/build/generated/appConfig`). Sign-in is Supabase email and password; Google sign-in follows once the OAuth client IDs exist.

Local data: one JSON snapshot plus the session in `~/.local/share/tumplanner` (Linux), `%APPDATA%\TumPlanner` (Windows),
`~/Library/Application Support/TumPlanner` (macOS), app-private storage on Android, `localStorage` on the web.

The app was called UniPlaner before. Desktop moves an old `uniplaner` / `UniPlaner` folder over on first start, and the
web app moves its `uniplaner.*` localStorage keys. On Android the application id changed (`app.uniplaner` →
`app.tumplanner`), so it installs as a new app: sign in again and sync, then uninstall the old one.

## Deploy

See [deploy/README.md](deploy/README.md): one Docker Compose stack (web app, server and self-hosted Supabase) on any host with Docker, behind your own TLS reverse proxy.

## API

All `/v1` routes need `Authorization: Bearer <Supabase access token>`; on a 401 the apps refresh once, then sign out. Errors are `application/problem+json`.

| Route | |
|---|---|
| `GET /health` | Liveness |
| `GET /version` | Server build (no token) |
| `GET /auth-config` | `{ "supabaseUrl" }`: where the apps sign in for this server (no token) |
| `GET /v1/me` | Signed-in user |
| `POST /v1/sync/push` | Push outbox mutations (idempotent by mutation id) |
| `GET /v1/sync/changes?since=&limit=` | Pull records changed after a cursor |
| `GET /v1/connectors` | Connector states |
| `PUT /v1/connectors/{source}` | Connect with `{ "secret": "<export URL or token>" }` |
| `DELETE /v1/connectors/{source}` | Disconnect |
| `POST /v1/connectors/{source}/sync` | Sync now |
| `GET`, `POST`, `DELETE /v1/calendar-feed` | The calendar subscription link: show, make a new one (the old one stops working), turn off |
| `GET /feed/{token}.ics` | The subscription itself, iCalendar (no token header; the secret is the path) |
