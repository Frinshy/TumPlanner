# Open decisions

Defaults are used unless changed here. Change a line, then update `ROADMAP.md` accordingly.

| # | Decision | Default | Status |
|---|---|---|---|
| 1 | Hosting | Small EU VPS (Docker Compose: Ktor + Caddy + Syncthing). Alternative: home server + Tailscale/Cloudflare Tunnel | ⬜ confirm |
| 2 | Offline-first on Android + desktop (web online-only at first) | Yes | ⬜ confirm |
| 3 | MVP v0 scope | Google login, courses + manual tasks, Today view + task list, Artemis sync, deadline reminders, Android (offline-first) + web, deployed | ⬜ confirm |
| 4 | Storage of other people's content (Zulip/Moodle forum) | Metadata + snippet + permalink; expire cached bodies after 90 days | ⬜ confirm |
| 5 | Vault sync path | Syncthing to the server (read-only on the server side) | ⬜ decide (Syncthing vs. git) |
| 6 | Custom sync engine vs. PowerSync/ElectricSQL | Custom (log + outbox); decided after the sync spike | ⬜ after spike |
| 7 | Web session storage | Server-set httpOnly cookie via `/auth/session` | ⬜ confirm |
| 8 | Navigation library | Compose Navigation (type-safe) | ⬜ decide in Phase 0 |
| 9 | Zulip instance URL(s) | unknown | ⬜ need from user |
| 10 | Error tracking | Sentry or self-hosted GlitchTip | ⬜ decide |
