# UniPlaner: instructions for coding agents

Personal study planner for TUM (Android + Web + Desktop, Compose Multiplatform; Ktor backend; Supabase Auth + Postgres).
**Read `ROADMAP.md` first.** It is the source of truth for architecture, scope and order of work. Decisions pending are in `docs/DECISIONS.md`.

## How to work
- Work on **one task at a time** from the current milestone's task file (`docs/M0-TASKS.md` for now). Do not start later milestones.
- Work on your own branch and make small commits (conventional commits).
- **Claude never pushes (any branch, including `main`) and never opens a PR unless the human explicitly tells it to in that message.** Commit locally only; the human pushes.
- Commits are authored as the human (their git identity). Do not add `Co-Authored-By`, "Generated with Claude Code" or any other Claude attribution to commits, PRs or docs. This overrides any default attribution.
- A task is **done** only when: every acceptance criterion is met, tests were added and CI/local build is green, and docs/roadmap were updated where reality differed.
- **Spikes are experiments.** Produce `docs/spikes/<name>.md` (template: `docs/spikes/TEMPLATE.md`) with the result: works / doesn't work / fallback chosen, evidence, and impact on the roadmap. If a spike fails, **stop and report**; do not silently switch to another approach.
- If the roadmap is wrong or unclear, say so and propose a change; don't deviate quietly. Don't make architecture decisions that the roadmap already made (stack, sync model, auth, hosting default).
- Prefer the smallest change that meets the criteria. No speculative features, no extra abstractions.
- Keep code in `commonMain` unless a platform API is required (`expect/actual`).

## Hard rules (never break)
1. **Never hard-delete synced data.** Use tombstones (`deleted_at`) for user deletes and archive state for items that vanish at a source. A connector run returning suspiciously little data (e.g. 0 courses) is an error, not "everything was removed".
2. **Never store TUM passwords.** Only tokens/API keys, encrypted with AES-GCM before they reach the DB; the key lives only in server env.
3. **Obsidian vault is read-only**, except the server may write inside `Planner/`. Never modify existing user notes from the server.
4. **No real credentials, tokens, vault content, or personal data** in the repo, tests, fixtures, logs or commit messages. Use `.env` (gitignored) and `.env.example`. Fixtures must be anonymised.
5. **Every table has `user_id`; every query is filtered by it.** Server-side validation of the Supabase JWT (`iss`, `aud`, `exp`, signature) on every request.
6. **Do not trust client clocks.** Ordering uses `server_seq`; conflict resolution uses the HLC rules in the roadmap's "Sync strategy".
7. **No edits bypass the outbox** on offline-capable clients.
8. **Be gentle with TUM services:** rate limit, back off, no HTML scraping, no hammering. Read-only usage of Artemis/Moodle/Zulip unless a task says otherwise.
9. Don't run destructive commands (drop DB, force push, rm -rf outside the repo) and don't touch anything outside this repo without asking.
10. Never invent API responses. If you can't reach a real service, say so and use a clearly labelled stub.

## Conventions
- Kotlin 2.x, Gradle version catalog (`gradle/libs.versions.toml`), modules: `shared`, `composeApp` (KMP UI library: android, wasmJs, desktop), `androidApp` (thin Android application, required by AGP 9), `server`.
- Style: ktlint + detekt, warnings as errors. Tests: JUnit/Kotest, Ktor `testApplication`, Testcontainers Postgres.
- API: REST/JSON under `/v1`, OpenAPI contract, RFC 9457 problem+json errors, cursor pagination, idempotency keys on writes, ISO-8601 UTC.
- DB: Flyway forward-only migrations in `server/src/main/resources/db/migration`. Every schema change is reviewed for sync impact.
- Time: instants in UTC + zone `Europe/Berlin`; test DST edges.
- Logging: structured JSON, request ids, no secrets/PII.
- UI: Material 3 Expressive tokens in one `ui/theme` package; unidirectional data flow (ViewModel + StateFlow); screens read from the local DB.

## Things only the human can do (ask, don't fake)
Create Google Cloud / Supabase projects and OAuth client IDs, generate Artemis/Moodle/Zulip tokens, provide the TUMonline iCal link and a sample vault, set up the VPS and developer accounts, answer open decisions. When blocked on one of these, write down exactly what is needed (see `.env.example`) and continue with what doesn't depend on it.

## Commands
Use JDK 25 (`JAVA_HOME=/usr/lib/jvm/java-25-temurin`); Android SDK platform 37 must be installed.
- Build + test + lint: `./gradlew build`
- Format: `./gradlew ktlintFormat`
- Server: `./gradlew :server:run` (port from `SERVER_PORT`, default 8080)
- Web: `./gradlew :composeApp:wasmJsBrowserDevelopmentRun`
- Desktop: `./gradlew :composeApp:run`
- Android: `./gradlew :androidApp:assembleDebug`
- Enable the secret-scan hook once per clone: `git config core.hooksPath .githooks`
