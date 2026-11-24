# Caddy with the web app. site/ is the wasm build (./gradlew :composeApp:wasmJsBrowserDistribution), copied in by CI
# or deploy/build.sh. All settings come from the environment at runtime (Caddyfile, config.js).
FROM caddy:2-alpine
COPY Caddyfile /etc/caddy/Caddyfile
COPY config.js /srv/runtime/config.js
COPY site/ /srv/web/
