#!/usr/bin/env bash
# Builds the server and web app locally, copies the stack to the VPS and restarts it.
# Usage: deploy/deploy.sh <ssh-host> <app-domain>     e.g. deploy/deploy.sh vps uniplaner.example.com
# The VPS needs Docker with the compose plugin, and ~/uniplaner/.env plus ~/uniplaner/webdav.htpasswd (see deploy/README.md).
set -euo pipefail

host=${1:?usage: deploy.sh <ssh-host> <app-domain>}
domain=${2:?usage: deploy.sh <ssh-host> <app-domain>}
root=$(cd "$(dirname "$0")/.." && pwd)
stage="$root/build/deploy"

cd "$root"
# The web app talks to the API on its own origin.
APP_API_URL="https://$domain" ./gradlew :server:installDist :composeApp:wasmJsBrowserDistribution --console=plain -q

rm -rf "$stage"
mkdir -p "$stage/server"
cp deploy/docker-compose.yml deploy/Caddyfile "$stage/"
cp deploy/server/Dockerfile "$stage/server/"
cp -r server/build/install/server "$stage/server/dist"
cp -r composeApp/build/dist/wasmJs/productionExecutable "$stage/web"
# Some jars come out of the Gradle cache as 0600; the containers run as non-root users and must read them.
chmod -R a+rX "$stage"

ssh "$host" 'mkdir -p ~/uniplaner && test -f ~/uniplaner/.env && test -f ~/uniplaner/webdav.htpasswd' ||
  { echo "~/uniplaner/.env or webdav.htpasswd missing on $host (see deploy/README.md)" >&2; exit 1; }
rsync -a --delete --exclude .env --exclude webdav.htpasswd "$stage/" "$host:uniplaner/"
ssh "$host" 'cd ~/uniplaner && docker compose up -d --build --remove-orphans && docker image prune -f >/dev/null'
echo "Deployed. Check: curl https://$domain/health"
