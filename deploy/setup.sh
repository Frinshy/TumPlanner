#!/bin/sh
# Sets up a TumPlanner server in the current folder: fetches docker-compose.yml and .env.example if they are not
# here yet, asks three questions and writes .env with fresh secrets. Then `docker compose up -d` starts it.
# Needs Docker; node >= 16 is used for the secrets when installed, otherwise node:alpine runs once in Docker.
#
#   mkdir tumplanner && cd tumplanner
#   curl -fsSLO https://raw.githubusercontent.com/Frinshy/TumPlanner/main/deploy/setup.sh && sh setup.sh
#
# Without a terminal, or to skip the questions, set PUBLIC_URL, HTTPS (auto or proxy) and ALLOWED_EMAILS.
# sh setup.sh --secrets only prints new secrets as .env lines and writes nothing.
set -eu

base=${TUMPLANNER_RAW:-https://raw.githubusercontent.com/Frinshy/TumPlanner/main/deploy}

secrets() {
  script='
const c = require("crypto");
const { privateKey } = c.generateKeyPairSync("ec", { namedCurve: "P-256" });
const jwk = privateKey.export({ format: "jwk" });
const key = { kty: "EC", kid: c.randomUUID(), use: "sig", key_ops: ["sign", "verify"], alg: "ES256",
  crv: jwk.crv, x: jwk.x, y: jwk.y, d: jwk.d };
console.log("SECRETS_ENCRYPTION_KEY=" + c.randomBytes(32).toString("base64"));
console.log("POSTGRES_PASSWORD=" + c.randomBytes(24).toString("hex"));
const secret = c.randomBytes(32).toString("hex");
// Like Supabase'"'"'s docker/utils/add-new-auth-keys.sh: the ES256 key signs, the legacy HS256 secret stays listed.
const legacy = { kty: "oct", k: Buffer.from(secret).toString("base64url"), alg: "HS256" };
console.log("AUTH_JWT_SECRET=" + secret);
console.log("AUTH_JWT_KEYS=\x27" + JSON.stringify([key, legacy]) + "\x27");
'
  if command -v node >/dev/null 2>&1 && node -e 'process.exit(parseInt(process.versions.node) < 16 ? 1 : 0)'; then
    node -e "$script"
  else
    docker run --rm node:22-alpine node -e "$script"
  fi
}

if [ "${1:-}" = "--secrets" ]; then
  secrets
  exit 0
fi

die() { echo "setup: $*" >&2; exit 1; }

[ -e .env ] && die ".env already exists here. It holds the secrets of this server; move it away first if you really want new ones."

fetch() {
  [ -f "$1" ] && return
  echo "Downloading $1"
  if command -v curl >/dev/null 2>&1; then curl -fsSL -o "$1" "$base/$1"
  elif command -v wget >/dev/null 2>&1; then wget -qO "$1" "$base/$1"
  else die "needs curl or wget to download $1"
  fi
}
fetch docker-compose.yml
fetch .env.example

ask() { # ask VAR "question" default
  eval "current=\${$1:-}"
  if [ -z "$current" ] && [ -t 0 ]; then
    printf '%s ' "$2" >&2
    [ -n "$3" ] && printf '[%s] ' "$3" >&2
    read -r current || true
  fi
  [ -z "$current" ] && current=$3
  eval "$1=\$current"
}

echo >&2
ask PUBLIC_URL "Public address of the server, for example https://uni.example.com:" ""
PUBLIC_URL=${PUBLIC_URL%/}
case $PUBLIC_URL in
  https://*|http://*) ;;
  *) die "the public address must start with https:// (or http:// for testing on a LAN)" ;;
esac
case $PUBLIC_URL in
  http://localhost*|http://127.*) ;;
  http://*)
    cat >&2 <<'EOF'

Warning: with an http:// address, passwords, sign-in tokens and your data travel unencrypted, and the apps show
a "Connection not encrypted" warning. Fine for trying it out on your own network; for anything else use https://
(answer "auto" below, or put a proxy or tunnel with HTTPS in front, README.md).
EOF
    ;;
esac

cat >&2 <<'EOF'

How is the server reached?
  auto   This stack gets a certificate itself (Let's Encrypt). Ports 80 and 443 of this machine must be
         reachable from the internet and the domain must point here.
  proxy  Something else in front does HTTPS: nginx, Caddy, Traefik, Cloudflare Tunnel or Tailscale.
         The stack serves plain HTTP on 127.0.0.1:20080 for it. See README.md.
EOF
ask HTTPS "auto or proxy?" "proxy"
case $HTTPS in
  auto)
    case $PUBLIC_URL in https://*) ;; *) die "auto needs an https:// address" ;; esac
    host=${PUBLIC_URL#https://}
    case $host in */*|*:*) die "auto needs a plain domain without port or path, like https://uni.example.com" ;; esac
    site="SITE_ADDRESS=$host
LISTEN=80
LISTEN_HTTPS=443" ;;
  proxy) site="" ;;
  *) die "answer auto or proxy" ;;
esac

echo >&2
ask ALLOWED_EMAILS "Email addresses that may use the server, comma separated (at least your own):" ""
ALLOWED_EMAILS=$(printf '%s' "$ALLOWED_EMAILS" | tr -d ' ')
if [ -z "$ALLOWED_EMAILS" ]; then
  if [ -t 0 ]; then
    printf '%s ' "No addresses: anyone who finds the server can create an account and use it. Really leave it open? [y/N]" >&2
    read -r open || true
    case $open in
      y|Y|yes) ;;
      *) die "run setup.sh again and enter your email address (more can be added to ALLOWED_EMAILS in .env later)" ;;
    esac
  else
    echo "Warning: ALLOWED_EMAILS is empty, so anyone who can create an account may use this server." >&2
  fi
fi

echo "Generating secrets" >&2
values=$(mktemp)
trap 'rm -f "$values"' EXIT
{
  secrets
  echo "PUBLIC_URL=$PUBLIC_URL"
  echo "ALLOWED_EMAILS=$ALLOWED_EMAILS"
  if [ -n "$site" ]; then echo "$site"; fi
} > "$values"

# .env.example with the generated and given values filled in; anything it lacks is appended.
umask 077
awk 'NR == FNR { i = index($0, "="); v[substr($0, 1, i - 1)] = substr($0, i + 1); next }
     { i = index($0, "="); k = substr($0, 1, i - 1) }
     i > 1 && (k in v) { print k "=" v[k]; delete v[k]; next }
     { print }
     END { for (k in v) print k "=" v[k] }' "$values" .env.example > .env

cat >&2 <<EOF

Wrote .env. It holds the secrets of this server: keep a copy somewhere other than this machine.
Without SECRETS_ENCRYPTION_KEY stored connector links cannot be decrypted.

Next:
  docker compose up -d
  docker compose ps          # all services healthy after a minute
EOF
if [ "$HTTPS" = auto ]; then
  echo "  curl $PUBLIC_URL/health   # prints ok once the certificate is there" >&2
else
  echo "  curl http://127.0.0.1:20080/health   # prints ok; then point your proxy at it (README.md)" >&2
fi
cat >&2 <<EOF

Then open $PUBLIC_URL, create your account (Sign up) and set AUTH_DISABLE_SIGNUP=true in .env,
followed by docker compose up -d, so nobody else can create one. Until then anyone can sign up, and whoever
signs up first with an address in ALLOWED_EMAILS gets it, so do this right away (README.md, Security).
EOF
