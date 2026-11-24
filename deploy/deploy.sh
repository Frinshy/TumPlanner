#!/usr/bin/env bash
# Builds the server and web app into deploy/ and (re)starts the stack on this machine.
# Usage: deploy/deploy.sh [host]     default host: 192.168.151.200
# Needs Docker with the compose plugin, and deploy/.env (see deploy/README.md).
set -euo pipefail

host=${1:-192.168.151.200}
root=$(cd "$(dirname "$0")/.." && pwd)
deploy="$root/deploy"

test -f "$deploy/.env" || { echo "deploy/.env missing (copy deploy/.env.example, see deploy/README.md)" >&2; exit 1; }

cd "$root"
# The web app talks to the API on its own origin.
APP_API_URL="http://$host" ./gradlew :server:installDist :composeApp:wasmJsBrowserDistribution --console=plain

# Build output, gitignored: deploy/server/dist and deploy/web.
rm -rf "$deploy/server/dist" "$deploy/web"
cp -r server/build/install/server "$deploy/server/dist"
cp -r composeApp/build/dist/wasmJs/productionExecutable "$deploy/web"
# Some jars come out of the Gradle cache as 0600; the containers run as non-root users and must read them.
chmod -R a+rX "$deploy/server/dist" "$deploy/web"

cd "$deploy"
docker compose up -d --build --remove-orphans
docker image prune -f >/dev/null
echo "Deployed. Check: curl http://$host/health"
