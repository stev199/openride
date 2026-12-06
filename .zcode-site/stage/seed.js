// Seeds a demo city (Algiers) with POIs, users, bot drivers, vouchers and history.
import path from 'node:path';
import fs from 'node:fs';
import { fileURLToPath } from 'node:url';
import { openDb } from './src/db.js';
import { roadKm, durationMin, priceRange } from './src/geo.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const dbPath = process.env.DB_PATH || path.resolve(__dirname, 'db/openride.db');
const dataDir = path.dirname(dbPath);
fs.rmSync(path.join(dataDir, 'openride.db'), { force: true });
fs.rmSync(path.join(dataDir, 'openride.db-shm'), { force: true });
fs.rmSync(path.join(dataDir, 'openride.db-wal'), { force: true });
const db = openDb(dbPath);

const now = Date.now();
const D = 24 * 3600 * 1000;

// POI index (Algiers)
const pois = [
  ['Grande Poste', 'Algiers Centre', 36.7719, 3.0589, 'poi'],
  ['Grand Hôtel', 'Rue Larbi Ben Mhidi', 36.7744, 3.0611, 'poi'],
  ['Café Tantonville', 'Hydra', 36.7469, 3.0350, 'poi'],
  ['Airport Houari Boumediene', 'Dar El Beida', 36.6979, 3.2154, 'poi'],
  ['Bab Ezzouar Business District', 'Bab Ezzouar', 36.7218, 3.1848, 'poi'],
  ['Jardin d\'Essai', 'Hamma', 36.7608, 3.0377, 'poi'],
  ['Notre Dame d\'Afrique', 'Bologhine', 36.8033, 3.0344, 'poi'],
  ['Kasbah of Algiers', 'Casbah', 36.7799, 3.0610, 'poi'],
  ['Port Said Square', 'Didouche Mourad', 36.7659, 3.0555, 'poi'],
  ['Bardo Museum', 'Rue Didouche Mourad', 36.7625, 3.0460, 'poi'],
];
const poiStmt = db.prepare('INSERT INTO places (user_id, label, address, lat, lng, kind, visits, minutes, created_at) VALUES (NULL,?,?,?,?,?,?,?,?)');
for (const [label, address, lat, lng, kind] of pois) poiStmt.run(label, address, lat, lng, kind, Math.floor(Math.random() * 5), Math.floor(5 + Math.random() * 20), now);

// Demo rider: Amira Benali
db.prepare('INSERT INTO users (phone, name, rating, trips, language, is_driver, wallet_points, wallet_pin, created_at) VALUES (?,?,?,?,?,0,?,?,?)')
  .run('+213555010101', 'Amira Benali', 4.9, 128, 'English', 1240, '4821', now - 90 * D);
const amira = db.prepare('SELECT * FROM users WHERE phone = ?').get('+213555010101');

// Demo friend
db.prepare('INSERT INTO users (phone, name, rating, trips, created_at) VALUES (?,?,5.0,40,?)').run('+213555020202', 'Sara Haddad', now - 60 * D);
const sara = db.prepare('SELECT * FROM users WHERE phone = ?').get('+213555020202');

// Amira's saved places
const saved = [
  ['Home', 'Rue Didouche Mourad', 36.7621, 3.0493, 'saved', 6],
  ['Work', 'Bab Ezzouar', 36.7218, 3.1848, 'saved', 22],
  ['Airport', 'Airport Houari Boumediene', 36.6979, 3.2154, 'saved', 4],
];
for (const [label, address, lat, lng, kind, minutes] of saved) {
  db.prepare('INSERT INTO places (user_id, label, address, lat, lng, kind, visits, minutes, created_at) VALUES (?,?,?,?,?,?,?,?,?)')
    .run(amira.id, label, address, lat, lng, kind, minutes ? 5 : 3, minutes, now);
}

// Bot drivers around Algiers centre
const drivers = [
  ['+213661020202', 'Karim B.', 'Toyota Corolla', 'White', '123 456 16', 'economy', 4.9, 1204, 36.7640, 3.0520],
  ['+213661030303', 'Yacine M.', 'Hyundai Accent', 'Silver', '234 567 16', 'economy', 4.8, 876, 36.7570, 3.0610],
  ['+213661040404', 'Lila T.', 'Peugeot 301', 'Blue', '345 678 16', 'comfort', 4.9, 2101, 36.7700, 3.0480],
  ['+213661050505', 'Omar D.', 'Dacia Dokker', 'Grey', '456 789 16', 'economy', 4.7, 654, 36.7510, 3.0430],
  ['+213661060606', 'Nabil R.', 'Renault Symbol', 'White', '567 890 16', 'economy', 4.8, 945, 36.7740, 3.0650],
  ['+213661070707', 'Sofiane K.', 'Mercedes Vito', 'Black', '678 901 16', 'xl', 4.9, 1580, 36.7460, 3.0700],
  ['+213661080808', 'Riad H.', 'Honda PCX', 'Red', '789 012 16', 'bike', 4.9, 533, 36.7600, 3.0560],
];
for (const [phone, name, model, color, plate, cls, rating, trips, lat, lng] of drivers) {
  db.prepare('INSERT INTO users (phone, name, rating, trips, is_driver, created_at) VALUES (?,?,?,?,1,?)').run(phone, name, rating, trips, now - 120 * D);
  const uid = db.prepare('SELECT id FROM users WHERE phone = ?').get(phone).id;
  db.prepare('INSERT INTO drivers (user_id, name, car_model, car_color, plate, vehicle_class, rating, trips, languages, online, is_bot, lat, lng, home_lat, home_lng, updated_at) VALUES (?,?,?,?,?,?,?,?,?,1,1,?,?,?,?,?)')
    .run(uid, name, model, color, plate, cls, rating, trips, 'Arabic, French', lat, lng, lat, lng, now);
}

// Karim is also demoable as human driver (bot_managed off when rider requests him specifically)
const karimDriver = db.prepare("SELECT * FROM drivers WHERE name = 'Karim B.'").get();

// Ride history for Amira
const history = [
  ['Home', 36.7621, 3.0493, 'Airport', 36.6979, 3.2154, 'economy', 'completed', 1, 20.40, now - 0.2 * D],
  ['Work', 36.7218, 3.1848, 'Home', 36.7621, 3.0493, 'comfort', 'completed', 1, 11.80, now - 1.2 * D],
  ['Home', 36.7621, 3.0493, 'Grande Poste', 36.7719, 3.0589, 'economy', 'completed', 1, 4.60, now - 3.2 * D],
  ['Home', 36.7621, 3.0493, 'Work', 36.7218, 3.1848, 'economy', 'cancelled', 0, null, now - 4.5 * D],
];
for (const [pl, plat, plng, dl, dlat, dlng, cls, status, done, price, ts] of history) {
  const km = roadKm(plat, plng, dlat, dlng);
  const min = Math.round(durationMin(km));
  const p = priceRange(cls, km, min);
  db.prepare(`INSERT INTO rides (rider_id, driver_id, vehicle_class, status, bot_managed, pickup_label, pickup_lat, pickup_lng, dropoff_label, dropoff_lat, dropoff_lng,
    distance_km, duration_min, price_min, price_max, final_price, payment_method, eta_min, pickup_pin, requested_at, accepted_at, completed_at, cancelled_at)
    VALUES (?,?,?,?,0,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)`)
    .run(amira.id, karimDriver.id, cls, status, pl, plat, plng, dl, dlat, dlng,
      Math.round(km * 10) / 10, min, p.min, p.max, price, 'wallet', 3, '4821',
      ts, ts + 30_000, done ? ts + (min + 6) * 60_000 : ts + 120_000, done ? null : ts + 120_000);
}

// Wallet transactions
const txs = [
  ['send', -150, 'Sent to Sara', now - 0.3 * D],
  ['topup', 500, 'Top up voucher DEMO1234', now - 1.5 * D],
  ['ride', -20.40, 'Trip to Airport', now - 0.25 * D],
  ['referral', 100, 'Referral reward', now - 8 * D],
];
for (const [type, points, note, ts] of txs) {
  db.prepare('INSERT INTO wallet_tx (user_id, type, points, note, created_at) VALUES (?,?,?,?,?)').run(amira.id, type, points, note, ts);
}

// Vouchers
db.prepare('INSERT INTO vouchers (code, points) VALUES (?,?)').run('DEMO1234', 500);
db.prepare('INSERT INTO vouchers (code, points) VALUES (?,?)').run('WELCOME', 100);

console.log('Seed complete:', dbPath);
console.log('Rider: +213555010101 (Amira Benali) | Driver bots online:', db.prepare('SELECT COUNT(*) c FROM drivers WHERE online=1').get().c);
