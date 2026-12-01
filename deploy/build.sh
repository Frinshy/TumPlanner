#!/usr/bin/env bash
# Builds the server and web app from this checkout into local images and (re)starts the stack on this machine.
# Not needed for a normal deploy: `docker compose up -d` in deploy/ pulls the images CI builds.
# Usage: deploy/build.sh
# Needs a JDK, the Android SDK (the Gradle build configures the Android modules), Docker with the compose plugin,
# and deploy/.env (see deploy/README.md).
set -euo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
deploy="$root/deploy"

test -f "$deploy/.env" || { echo "deploy/.env missing (run sh deploy/setup.sh in deploy/, see deploy/README.md)" >&2; exit 1; }

cd "$root"
./gradlew :server:installDist :composeApp:wasmJsBrowserDistribution --console=plain

# Build output, gitignored: deploy/server/dist and deploy/web/site.
rm -rf "$deploy/server/dist" "$deploy/web/site"
cp -r server/build/install/server "$deploy/server/dist"
cp -r composeApp/build/dist/wasmJs/productionExecutable "$deploy/web/site"
# Some jars come out of the Gradle cache as 0600; the containers run as non-root users and must read them.
chmod -R a+rX "$deploy/server/dist" "$deploy/web/site"

cd "$deploy"
docker compose -f docker-compose.yml -f docker-compose.build.yml up -d --build --remove-orphans
docker image prune -f >/dev/null
url=$(grep -E '^(PUBLIC_URL|SUPABASE_URL)=' .env | head -1 | cut -d= -f2- || true)
echo "Deployed. Check: curl ${url:-<PUBLIC_URL>}/health"
