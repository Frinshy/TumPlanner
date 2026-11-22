# UniPlaner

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
- Web: `./gradlew :composeApp:wasmJsBrowserDevelopmentRun`
- Android: `./gradlew :androidApp:installDebug`

## API

All `/v1` routes need `Authorization: Bearer <Supabase access token>`. Errors are `application/problem+json`.

| Route | |
|---|---|
| `GET /health` | Liveness |
| `GET /v1/me` | Signed-in user |
| `POST /v1/sync/push` | Push outbox mutations (idempotent by mutation id) |
| `GET /v1/sync/changes?since=&limit=` | Pull records changed after a cursor |
| `GET /v1/connectors` | Connector states |
| `PUT /v1/connectors/{source}` | Connect with `{ "secret": "<export URL or token>" }` |
| `DELETE /v1/connectors/{source}` | Disconnect |
| `POST /v1/connectors/{source}/sync` | Sync now |
