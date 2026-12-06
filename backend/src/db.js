import fs from 'node:fs';
import path from 'node:path';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);

// Use Node's built-in SQLite (node:sqlite, Node >= 22.5) when available —
// it deploys anywhere without native compilation. Fall back to better-sqlite3
// (identical API for what we use) on older Node.
const hasNodeSqlite = (() => {
  try { return !!process.getBuiltinModule?.('node:sqlite'); } catch { return false; }
})();

function betterSqlite3() {
  return require('better-sqlite3');
}

const SCHEMA = `
CREATE TABLE IF NOT EXISTS users (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  phone TEXT UNIQUE NOT NULL,
  name TEXT NOT NULL,
  rating REAL NOT NULL DEFAULT 5.0,
  trips INTEGER NOT NULL DEFAULT 0,
  language TEXT NOT NULL DEFAULT 'English',
  is_driver INTEGER NOT NULL DEFAULT 0,
  wallet_points INTEGER NOT NULL DEFAULT 0,
  wallet_pin TEXT NOT NULL DEFAULT '4821',
  created_at INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS otp_codes (
  phone TEXT PRIMARY KEY,
  code TEXT NOT NULL,
  expires_at INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS drivers (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  user_id INTEGER UNIQUE NOT NULL REFERENCES users(id),
  name TEXT NOT NULL,
  car_model TEXT NOT NULL,
  car_color TEXT NOT NULL,
  plate TEXT NOT NULL,
  vehicle_class TEXT NOT NULL DEFAULT 'economy',
  rating REAL NOT NULL DEFAULT 4.9,
  trips INTEGER NOT NULL DEFAULT 0,
  languages TEXT NOT NULL DEFAULT 'Arabic, French',
  online INTEGER NOT NULL DEFAULT 0,
  suspended INTEGER NOT NULL DEFAULT 0,
  is_bot INTEGER NOT NULL DEFAULT 0,
  lat REAL NOT NULL,
  lng REAL NOT NULL,
  home_lat REAL NOT NULL,
  home_lng REAL NOT NULL,
  earnings_today REAL NOT NULL DEFAULT 0,
  earnings_total REAL NOT NULL DEFAULT 0,
  updated_at INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS places (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  user_id INTEGER REFERENCES users(id),
  label TEXT NOT NULL,
  address TEXT NOT NULL,
  lat REAL NOT NULL,
  lng REAL NOT NULL,
  kind TEXT NOT NULL DEFAULT 'poi',
  visits INTEGER NOT NULL DEFAULT 0,
  minutes INTEGER,
  created_at INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS rides (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  rider_id INTEGER NOT NULL REFERENCES users(id),
  driver_id INTEGER REFERENCES drivers(id),
  vehicle_class TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'requested',
  bot_managed INTEGER NOT NULL DEFAULT 1,
  pickup_label TEXT NOT NULL,
  pickup_lat REAL NOT NULL,
  pickup_lng REAL NOT NULL,
  dropoff_label TEXT NOT NULL,
  dropoff_lat REAL NOT NULL,
  dropoff_lng REAL NOT NULL,
  distance_km REAL NOT NULL,
  duration_min REAL NOT NULL,
  price_min REAL NOT NULL,
  price_max REAL NOT NULL,
  final_price REAL,
  payment_method TEXT NOT NULL DEFAULT 'cash',
  eta_min INTEGER NOT NULL DEFAULT 3,
  pickup_pin TEXT NOT NULL,
  scheduled_at INTEGER,
  requested_at INTEGER NOT NULL,
  accepted_at INTEGER,
  arrive_deadline INTEGER,
  arrived_at INTEGER,
  started_at INTEGER,
  completed_at INTEGER,
  cancelled_at INTEGER,
  driver_start_lat REAL,
  driver_start_lng REAL,
  cancel_reason TEXT
);
CREATE TABLE IF NOT EXISTS messages (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  ride_id INTEGER NOT NULL REFERENCES rides(id),
  sender TEXT NOT NULL,
  text TEXT NOT NULL,
  created_at INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS wallet_tx (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  user_id INTEGER NOT NULL REFERENCES users(id),
  type TEXT NOT NULL,
  points INTEGER NOT NULL,
  note TEXT NOT NULL,
  created_at INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS vouchers (
  code TEXT PRIMARY KEY,
  points INTEGER NOT NULL,
  used_by INTEGER REFERENCES users(id)
);
CREATE INDEX IF NOT EXISTS idx_rides_rider ON rides(rider_id, status);
CREATE INDEX IF NOT EXISTS idx_rides_driver ON rides(driver_id, status);
CREATE INDEX IF NOT EXISTS idx_places_user ON places(user_id);
CREATE INDEX IF NOT EXISTS idx_tx_user ON wallet_tx(user_id);
`;

export function openDb(dbPath) {
  if (dbPath !== ':memory:') fs.mkdirSync(path.dirname(dbPath), { recursive: true });
  let db;
  if (hasNodeSqlite) {
    const { DatabaseSync } = process.getBuiltinModule('node:sqlite');
    db = new DatabaseSync(dbPath);
    db.exec('PRAGMA journal_mode = WAL');
    db.exec('PRAGMA foreign_keys = ON');
  } else {
    // Dynamic import keeps better-sqlite3 out of the deploy stage entirely.
    const Database = betterSqlite3();
    db = new Database(dbPath);
    db.pragma('journal_mode = WAL');
    db.pragma('foreign_keys = ON');
  }
  db.exec(SCHEMA);
  return db;
}
