#!/bin/sh
# Prints fresh secrets for the self-hosted Supabase in the stack (deploy/README.md), as .env lines to paste.
# Needs node >= 16, or Docker (then it runs node:alpine once). Nothing is written anywhere.
# Usage: sh deploy/supabase-keys.sh
set -eu

script='
const c = require("crypto");
const { privateKey } = c.generateKeyPairSync("ec", { namedCurve: "P-256" });
const jwk = privateKey.export({ format: "jwk" });
const key = { kty: "EC", kid: c.randomUUID(), use: "sig", key_ops: ["sign", "verify"], alg: "ES256",
  crv: jwk.crv, x: jwk.x, y: jwk.y, d: jwk.d };
const pg = c.randomBytes(24).toString("hex");
console.log("POSTGRES_PASSWORD=" + pg);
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
