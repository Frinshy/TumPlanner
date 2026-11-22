# Deploy to the VPS

One Docker Compose stack. The database is Supabase, so the VPS keeps no app data except the note copies.

| Service | What | Reachable at |
|---|---|---|
| `caddy` | TLS (Let's Encrypt), web app, reverse proxy | `https://APP_DOMAIN`, `https://DAV_DOMAIN` |
| `server` | Ktor API and connectors | `https://APP_DOMAIN/v1/*` and `/health` through Caddy only |
| `webdav` | GoodNotes Auto Backup target (rclone, basic auth) | `https://DAV_DOMAIN` |
| `syncthing` | Copy of the Obsidian vault | port 22000 for sync; GUI only via SSH tunnel |

The server mounts the vault and the GoodNotes folder read-only and runs with a read-only root file system.

## One-time setup on the VPS

1. Install Docker with the compose plugin.
2. Open ports 80/tcp, 443/tcp, 443/udp and 22000/tcp+udp. Keep everything else closed.
3. Point DNS records for `APP_DOMAIN` and `DAV_DOMAIN` at the VPS.
4. Create `~/uniplaner/.env` from `deploy/.env.example`.
   - Use a new `SECRETS_ENCRYPTION_KEY` (`openssl rand -base64 32`) and keep a copy outside the VPS. Without it, stored connector links cannot be decrypted.
   - Set `ALLOWED_EMAILS` to your address so no other Supabase account can use the server.
5. Create the WebDAV login (pick your own password):

   ```sh
   docker run --rm httpd:2-alpine htpasswd -nbB goodnotes 'a-long-password' > ~/uniplaner/webdav.htpasswd
   ```

## Deploy (from the dev machine)

```sh
deploy/deploy.sh <ssh-host> <APP_DOMAIN>
```

The script builds the server and the web app with `APP_API_URL=https://<APP_DOMAIN>`, copies them to `~/uniplaner`, and runs
`docker compose up -d --build`. The `.env` and `webdav.htpasswd` files on the VPS are never overwritten.

Then check `curl https://<APP_DOMAIN>/health` (it prints `ok`). Build the Android and desktop apps with the same `APP_API_URL`.

## After the first deploy

- **Syncthing:** `ssh -L 8384:127.0.0.1:8384 <ssh-host>`, then open http://localhost:8384.
  Set a GUI password, add your desktop as a device, and share the vault into the folder `/var/syncthing/vault`
  as **Receive Only**. The server never writes to the vault.
- **GoodNotes:** Settings, Backup, Auto Backup to WebDAV at `https://<DAV_DOMAIN>` with the login above, format PDF.
- **Logs:** `docker compose logs -f server` in `~/uniplaner`.

## Backups

- The database is Supabase. Check what your plan includes, or schedule `pg_dump` yourself.
- The Caddy certificates and the Syncthing config live in Docker volumes. Both can be recreated.
- The `goodnotes` volume holds the PDF backups. GoodNotes keeps its own copies, and the vault lives on your devices.
- Keep `SECRETS_ENCRYPTION_KEY` outside the VPS.
