#!/usr/bin/env bash
# Starts the OpenRide backend inside the codespace and exposes it via a public
# Cloudflare quick-tunnel (https://<random>.trycloudflare.com). The public URL is
# committed to the PUBLIC-URL file in the repo so clients can discover it.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT/backend"
export PORT=3000
export DB_PATH="$PWD/db/openride.db"

[ -d node_modules ] || npm install --no-audit --no-fund
node seed.js
pkill -f "node src/server.js" 2>/dev/null || true
sleep 1
nohup node src/server.js > /tmp/openride-server.log 2>&1 &

# ---- public tunnel (cloudflared quick tunnel, no account needed) ----
mkdir -p /tmp/cloudflared
if [ ! -x /tmp/cloudflared/cloudflared ]; then
  curl -fsSL -o /tmp/cloudflared/cloudflared.tgz \
    "https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-amd64.tgz"
  tar -xzf /tmp/cloudflared/cloudflared.tgz -C /tmp/cloudflared
  chmod +x /tmp/cloudflared/cloudflared
fi
pkill -f "cloudflared.*trycloudflare" 2>/dev/null || true
sleep 1
nohup /tmp/cloudflared/cloudflared tunnel --url http://localhost:3000 \
  --no-autoupdate > /tmp/cloudflared.log 2>&1 &

# wait for the tunnel URL to appear in the log, then record it
for i in $(seq 1 60); do
  URL=$(grep -oE "https://[a-z0-9-]+\.trycloudflare\.com" /tmp/cloudflared.log | head -1 || true)
  [ -n "$URL" ] && break
  sleep 2
done
if [ -n "${URL:-}" ]; then
  echo "$URL" > "$ROOT/PUBLIC-URL"
  echo "OpenRide public URL: $URL"
  # publish it on the repo's main branch using the codespace's GITHUB_TOKEN
  if [ -n "${GITHUB_TOKEN:-}" ]; then
    cd "$ROOT"
    git config user.email "codespace@openride" || true
    git config user.name "OpenRide Codespace" || true
    git remote set-url origin "$(git config --get remote.origin.url | sed 's#https://#https://x-access-token:${GITHUB_TOKEN}@#')" || true
    git add PUBLIC-URL || true
    git commit -m "chore: update public tunnel URL [codespace]" || true
    git pull --rebase origin main || true
    git push origin HEAD:main || true
  fi
else
  echo "WARN: no tunnel URL found" >&2
fi
