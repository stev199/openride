#!/usr/bin/env bash
# Starts the OpenRide backend inside the codespace so the public port-forward
# URL (https://<codespace>-3000.app.github.dev) serves the API + admin dashboard.
set -euo pipefail
cd "$(dirname "$0")/../backend"
export PORT=3000
export DB_PATH="$PWD/db/openride.db"
if [ ! -d node_modules ]; then
  npm install --no-audit --no-fund
fi
node seed.js
# restart cleanly if already running
pkill -f "node src/server.js" 2>/dev/null || true
sleep 1
nohup node src/server.js > /tmp/openride-server.log 2>&1 &
echo "OpenRide backend started on :3000 (log: /tmp/openride-server.log)"
