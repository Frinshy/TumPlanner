# M0: Foundations & spikes

Goal: answer the big unknowns and have a green, empty skeleton. **No product features.**
Order matters: do tasks in the numbered order unless marked parallel. Spikes write `docs/spikes/<name>.md` from the template. After M0 the human reviews all spike results before Phase 1 starts.

Legend: 🧑 = needs the human (stop and ask, don't fake) · ⚡ = can run in parallel with others

---

## T0.1 Repo hygiene
- `git init` (done by setup), private remote (🧑 create), `.gitignore`, `.env.example`, branch + commit conventions, `docs/adr/` with ADR template.
- Add gitleaks (CI + pre-commit) and Dependabot/Renovate config.
- **Accept:** repo builds nothing yet but CI runs lint + secret scan green; committing a fake secret is blocked locally.

## T0.2 Gradle skeleton
- Modules `shared`, `composeApp` (targets android, wasmJs, desktop), `server`; version catalog; ktlint + detekt; warnings as errors.
- "Hello" screen in `commonMain` shown on all three client targets; `server` exposes `GET /health` and `GET /v1/ping`.
- **Accept:** `./gradlew build` green; Android debug build runs; `wasmJsBrowserDevelopmentRun` shows the screen in Chrome and Firefox; desktop runs on Linux; server test via Ktor `testApplication` passes.

## T0.3 CI
- GitHub Actions: build + test + lint on Linux; desktop installer build matrix (Linux locally, Windows + macOS runners, unsigned); artifact upload.
- **Accept:** green pipeline on a PR; installers produced as artifacts for all three OSes.

## T0.4 Local dev environment
- `docker-compose.yml`: Postgres (+ server later); Flyway wired into the server, first migration creates `users_meta` stub table with `user_id`.
- Testcontainers Postgres test passes in CI.
- **Accept:** `docker compose up` + `./gradlew :server:run` works from a fresh clone following the README.

## T0.5 Spike: sync prototype ⚡ (highest value)
- Pure Kotlin test harness (no UI): server-side log + client outbox as in ROADMAP "Sync strategy", simulate N clients with partitions, clock skew, duplicate/reordered/dropped requests, kill mid-sync.
- Compare briefly with PowerSync / ElectricSQL (can it run on Android, desktop JVM and wasmJs with Ktor as the API?).
- **Accept:** property-based test shows all clients + server converge and no acknowledged edit is lost over ≥ 10,000 random runs; written recommendation custom-vs-engine.

## T0.6 Spike: Material 3 Expressive in CMP ⚡
- Inventory which components/APIs exist and work on Android and wasmJs: `MaterialExpressiveTheme`, `MotionScheme.expressive`, `ButtonGroup`, `FloatingToolbar`, `LoadingIndicator`, wavy progress, adaptive scaffolds.
- **Accept:** table in the spike doc (component × Android/web/desktop: official / missing → custom fallback), a debug gallery screen with what works.

## T0.7 Spike: Supabase auth end to end 🧑
- 🧑 needs: Supabase project (Frankfurt), Google Cloud OAuth client IDs (Android, Web, Desktop), allowed redirect URLs. List exactly what's needed in `.env.example`.
- Android (Credential Manager), web (OAuth/PKCE) and desktop (system browser + loopback) sign-in; Ktor verifies the Supabase JWT via JWKS (check key type: asymmetric vs. HS256) and returns the `user_id`; Exposed writes/reads a `user_id`-scoped row.
- Check `supabase-kt` on wasmJs; if it doesn't run, implement the fallback via `/auth/v1` with the Ktor client.
- Decide web session storage (httpOnly cookie via `/auth/session` vs. localStorage).
- **Accept:** all three clients obtain a session and call a protected `/v1/me`; an invalid/expired token gets 401; a non-allow-listed account gets 403; second user cannot read the first user's row.

## T0.8 Spike: Artemis 🧑 ⚡ (biggest unknown)
- 🧑 needs: permission/token method for your TUM Artemis account (don't ask for the password; see which token flow exists), Artemis base URL.
- Investigate: is server-side auth possible (JWT login, personal access token, SSO only)? Which endpoints give courses, exercises + due dates, participation/scores, exams? Respect rate limits; read-only.
- Implement a minimal `ArtemisClient` that lists courses and exercises; record **anonymised** responses as fixtures.
- **Accept:** documented auth method that works from a server (or the best fallback: manual token paste / browser-extension forwarder) and a client test against fixtures; ToS/IT-rules note.

## T0.9 Spike: Moodle ⚡ 🧑
- 🧑 needs: how you log in to TUM Moodle; try the mobile-app token flow.
- Check which web-service functions are enabled (`core_enrol_get_users_courses`, `mod_assign_get_assignments`, `mod_forum_get_forum_discussions`, `core_calendar_get_calendar_events`, `core_course_get_contents`). Minimal client + anonymised fixtures.
- **Accept:** documented token method + list of working functions, or fallback (iCal + manual token) with rationale.

## T0.10 Spike: Zulip ⚡ 🧑
- 🧑 needs: Zulip realm URL(s) (decision #9), API key for your account.
- Minimal client: subscribed streams, unread/mentions, event queue (long-poll). Anonymised fixtures. Check realm rules.
- **Accept:** documented working calls + fixtures; polling interval recommendation.

## T0.11 Spike: TUMonline iCal ⚡ 🧑
- 🧑 needs: your personal TUMonline calendar feed URL (secret, goes in `.env` only).
- Parse with `TZID`, `RRULE`/`EXDATE`, cancelled/moved events; anonymised sample file as fixture.
- **Accept:** parser tests incl. a DST-crossing recurring event and a cancelled instance.

## T0.12 Spike: Obsidian vault indexer ⚡ 🧑
- 🧑 needs: a small **sample** vault (not the real one) or permission to read a copy.
- Parse markdown, frontmatter, tags, headings, `[[wikilinks]]`, Obsidian Tasks syntax; Postgres `tsvector` search (German + English); honour `.plannerignore`.
- **Accept:** indexer tests on the sample vault; search returns expected notes; vault is never written.

## T0.13 Spike: wasmJs ↔ Ktor ⚡
- CORS with strict allow-list, kotlinx.serialization, Ktor client on wasm, bundle size + cold start measurements, input/IME check in Chrome/Firefox/Safari.
- **Accept:** numbers recorded in the spike doc; budget proposed.

## T0.14 Hosting & deploy 🧑
- 🧑 decision #1 + a server. Docker Compose for Ktor + Caddy (TLS) on the box, domain, hardening checklist from ROADMAP, nightly encrypted `pg_dump` + one restore test.
- **Accept:** `https://<your-domain>/health` returns ok from the internet; restore of a dump into a fresh DB verified.

## T0.15 Engineering basics
- Structured JSON logging with request ids, error tracking (decision #10), `/v1` + OpenAPI generation + minimum-client-version check, RFC 9457 error format.
- **Accept:** a failing request shows a request id in logs and in the error tracker; OpenAPI file generated in CI.

---

## M0 exit review (human)
- [ ] All spike docs written; roadmap updated for every ❌/⚠️ result.
- [ ] Decisions #1-#10 settled in `docs/DECISIONS.md`.
- [ ] Skeleton green on CI; server reachable over HTTPS; backups restore.
- [ ] Go / no-go for Phase 1 (walking skeleton: login → create task on Android → see it on web).
