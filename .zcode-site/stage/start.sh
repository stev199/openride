#!/usr/bin/env bash
# ZCode Sites start.sh for the OpenRide backend + admin dashboard.
# Runs in the foreground on 0.0.0.0:3000. Dependencies are pure JS (express,
# cors, bcryptjs) installed for linux x64 into ./node_modules; SQLite is
# Node's built-in node:sqlite, so no native binaries ship in this package.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")"

export NODE_ENV=production
export PORT="${PORT:-3000}"
export HOST=0.0.0.0 HOSTNAME=0.0.0.0
export NODE_OPTIONS="${NODE_OPTIONS:---max-old-space-size=768}"

# Writable but temporary storage (the demo db is re-seeded on every start,
# so a recycled instance comes back with a fresh demo city).
export DATA_DIR="${DATA_DIR:-$PWD/data}"
mkdir -p "$DATA_DIR"
export DB_PATH="$DATA_DIR/openride.db"

# Fresh demo data each boot (deterministic seed: demo rider, 7 bot drivers, POIs)
node seed.js

exec node src/server.js
