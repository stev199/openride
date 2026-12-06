import express from 'express';
import cors from 'cors';
import bcrypt from 'bcryptjs';
import path from 'node:path';
import fs from 'node:fs';
import { fileURLToPath } from 'node:url';
import { openDb } from './db.js';
import { haversineKm, roadKm, durationMin, priceRange, etaMin, VEHICLE_CLASSES } from './geo.js';
import { rateLimit, makeOtp, makePin, makeToken, signJwt, verifyJwt, nowSec } from './util.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PORT = Number(process.env.PORT || 3000);
const DEV_MODE = process.env.NODE_ENV !== 'production'; // OTP visible in responses for demo/tests

export function createApp(db) {
  const app = express();
  app.use(cors());
  app.use(express.json());
  const limiter = rateLimit({ windowMs: 60_000, max: 300 });

  // ---------- auth helpers ----------
  function auth(req, res, next) {
    const h = req.headers.authorization || '';
    const token = h.startsWith('Bearer ') ? h.slice(7) : null;
    const payload = token && verifyJwt(token);
    if (!payload) return res.status(401).json({ error: 'Not authenticated' });
    const user = db.prepare('SELECT * FROM users WHERE id = ?').get(payload.uid);
    if (!user) return res.status(401).json({ error: 'User not found' });
    req.user = user;
    next();
  }

  function adminAuth(req, res, next) {
    const h = req.headers.authorization || '';
    const token = h.startsWith('Bearer ') ? h.slice(7) : null;
    const payload = token && verifyJwt(token);
    if (!payload || payload.role !== 'admin') return res.status(401).json({ error: 'Admin only' });
    next();
  }

  const otpStore = new Map(); // phone -> {code, expires}
  function publicUser(u) {
    return {
      id: u.id, phone: u.phone, name: u.name, rating: u.rating, trips: u.trips,
      language: u.language, is_driver: !!u.is_driver, wallet_points: u.wallet_points,
    };
  }

  function rideView(r) {
    if (!r) return null;
    const driver = r.driver_id
      ? db.prepare('SELECT id, name, car_model, car_color, plate, vehicle_class, rating, trips, languages, lat, lng, online FROM drivers WHERE id = ?').get(r.driver_id)
      : null;
    return { ...r, driver };
  }

  // ---------- auth ----------
  app.post('/api/auth/request-otp', limiter, (req, res) => {
    const { phone } = req.body || {};
    if (!phone || !/^\+\d{6,15}$/.test(phone)) return res.status(400).json({ error: 'Invalid phone. Use E.164 like +213555010101' });
    const { code } = makeOtp(DEV_MODE);
    otpStore.set(phone, { code, expires: Date.now() + 5 * 60_000 });
    console.log(`[otp] ${phone} -> ${code}`);
    const out = { sent: true };
    if (DEV_MODE) out.otp = code; // demo/tests only
    res.json(out);
  });

  app.post('/api/auth/verify-otp', limiter, (req, res) => {
    const { phone, code, name } = req.body || {};
    const rec = otpStore.get(phone);
    if (!rec || rec.code !== String(code)) return res.status(401).json({ error: 'Wrong code' });
    if (Date.now() > rec.expires) return res.status(401).json({ error: 'Code expired' });
    otpStore.delete(phone);
    let user = db.prepare('SELECT * FROM users WHERE phone = ?').get(phone);
    if (!user) {
      db.prepare('INSERT INTO users (phone, name, rating, trips, language, is_driver, wallet_points, wallet_pin, created_at) VALUES (?,?,?,?,?,?,?,?,?)')
        .run(phone, name || 'New rider', 5.0, 0, 'English', 0, 0, '4821', Date.now());
      user = db.prepare('SELECT * FROM users WHERE phone = ?').get(phone);
      db.prepare('INSERT INTO wallet_tx (user_id, type, points, note, created_at) VALUES (?,?,?,?,?)')
        .run(user.id, 'referral', 100, 'Referral reward', Date.now());
      db.prepare('UPDATE users SET wallet_points = wallet_points + 100 WHERE id = ?').run(user.id);
      user.wallet_points += 100;
    }
    const token = signJwt({ uid: user.id, exp: Math.floor(Date.now() / 1000) + 90 * 24 * 3600 });
    res.json({ token, user: publicUser(user) });
  });

  app.get('/api/me', auth, (req, res) => res.json({ user: publicUser(req.user) }));
  app.post('/api/me', auth, (req, res) => {
    const { name, language } = req.body || {};
    if (name) db.prepare('UPDATE users SET name = ? WHERE id = ?').run(String(name).slice(0, 60), req.user.id);
    if (language) db.prepare('UPDATE users SET language = ? WHERE id = ?').run(String(language).slice(0, 30), req.user.id);
    const user = db.prepare('SELECT * FROM users WHERE id = ?').get(req.user.id);
    res.json({ user: publicUser(user) });
  });

  // ---------- places / saved + recents + search ----------
  app.get('/api/places', auth, (req, res) => {
    const rows = db.prepare('SELECT * FROM places WHERE user_id = ? ORDER BY id DESC').all(req.user.id);
    res.json({ places: rows });
  });

  app.post('/api/places', auth, (req, res) => {
    const { label, address, lat, lng, kind } = req.body || {};
    if (!label || typeof lat !== 'number' || typeof lng !== 'number') return res.status(400).json({ error: 'label, lat, lng required' });
    const info = db.prepare('INSERT INTO places (user_id, label, address, lat, lng, kind, visits, minutes, created_at) VALUES (?,?,?,?,?,?,0,?,?)')
      .run(req.user.id, String(label).slice(0, 60), String(address || '').slice(0, 120), lat, lng, kind || 'poi', null, Date.now());
    res.status(201).json({ place: db.prepare('SELECT * FROM places WHERE id = ?').get(info.lastInsertRowid) });
  });

  app.delete('/api/places/:id', auth, (req, res) => {
    db.prepare('DELETE FROM places WHERE id = ? AND user_id = ?').run(req.params.id, req.user.id);
    res.json({ ok: true });
  });

  // Local POI index (seeded; free, no external geocoder). Demo search for Algiers.
  app.get('/api/search', auth, (req, res) => {
    const q = String(req.query.q || '').trim().toLowerCase();
    const lat = Number(req.query.lat || 36.7538);
    const lng = Number(req.query.lng || 3.0588);
    const pois = db.prepare("SELECT * FROM places WHERE user_id IS NULL").all();
    const saved = db.prepare("SELECT * FROM places WHERE user_id = ?").all(req.user.id);
    const pool = [...pois, ...saved];
    let results = pool;
    if (q) {
      results = pool.filter((p) => p.label.toLowerCase().includes(q) || p.address.toLowerCase().includes(q));
    }
    results = results
      .map((p) => ({ ...p, distance_km: Math.round(haversineKm(lat, lng, p.lat, p.lng) * 10) / 10 }))
      .sort((a, b) => a.distance_km - b.distance_km)
      .slice(0, 12);
    res.json({ results });
  });

  // ---------- ride pricing / estimates ----------
  app.post('/api/estimate', auth, (req, res) => {
    const { pickup_lat, pickup_lng, dropoff_lat, dropoff_lng } = req.body || {};
    if ([pickup_lat, pickup_lng, dropoff_lat, dropoff_lng].some((v) => typeof v !== 'number')) {
      return res.status(400).json({ error: 'pickup/dropoff lat+lng required' });
    }
    const km = roadKm(pickup_lat, pickup_lng, dropoff_lat, dropoff_lng);
    const min = Math.round(durationMin(km));
    const options = Object.entries(VEHICLE_CLASSES).map(([key, c]) => {
      const p = priceRange(key, km, min);
      return { vehicle_class: key, label: c.label, seats: c.seats, eta_min: 3 + Math.floor(Math.random() * 4), price_min: p.min, price_max: p.max };
    });
    res.json({ distance_km: Math.round(km * 10) / 10, duration_min: min, options });
  });

  app.get('/api/drivers/nearby', auth, (req, res) => {
    const lat = Number(req.query.lat || 36.7538);
    const lng = Number(req.query.lng || 3.0588);
    const rows = db.prepare('SELECT * FROM drivers WHERE online = 1 AND suspended = 0').all();
    const withD = rows
      .map((d) => ({ ...d, distance_km: Math.round(roadKm(d.lat, d.lng, lat, lng) * 10) / 10, eta_min: etaMin(d.lat, d.lng, lat, lng) }))
      .filter((d) => d.distance_km <= 8)
      .sort((a, b) => a.distance_km - b.distance_km);
    res.json({ count: withD.length, drivers: withD });
  });

  // ---------- rides lifecycle ----------
  app.post('/api/rides', auth, (req, res) => {
    const {
      vehicle_class = 'economy', pickup_label, pickup_lat, pickup_lng,
      dropoff_label, dropoff_lat, dropoff_lng, payment_method = 'cash', scheduled_at = null,
    } = req.body || {};
    if ([pickup_lat, pickup_lng, dropoff_lat, dropoff_lng].some((v) => typeof v !== 'number')) {
      return res.status(400).json({ error: 'pickup/dropoff coordinates required' });
    }
    if (!VEHICLE_CLASSES[vehicle_class]) return res.status(400).json({ error: 'Unknown vehicle class' });
    const active = db.prepare("SELECT id FROM rides WHERE rider_id = ? AND status IN ('requested','accepted','arriving','in_progress')").get(req.user.id);
    if (active) return res.status(409).json({ error: 'You already have an active ride', ride_id: active.id });

    const km = roadKm(pickup_lat, pickup_lng, dropoff_lat, dropoff_lng);
    const min = Math.round(durationMin(km));
    const p = priceRange(vehicle_class, km, min);

    // Find nearest available bot driver of the class (fallback: any online bot)
    let driver = db.prepare("SELECT * FROM drivers WHERE online = 1 AND suspended = 0 AND is_bot = 1 AND vehicle_class = ? ORDER BY (lat-?)*(lat-?) + (lng-?)*(lng-?) ASC LIMIT 1")
      .get(vehicle_class, pickup_lat, pickup_lat, pickup_lng, pickup_lng);
    if (!driver) driver = db.prepare('SELECT * FROM drivers WHERE online = 1 AND suspended = 0 AND is_bot = 1 ORDER BY (lat-?)*(lat-?) + (lng-?)*(lng-?) ASC LIMIT 1')
      .get(pickup_lat, pickup_lat, pickup_lng, pickup_lng);
    if (!driver) return res.status(503).json({ error: 'No drivers available right now' });

    const eta = etaMin(driver.lat, driver.lng, pickup_lat, pickup_lng);
    const now = Date.now();
    const info = db.prepare(`INSERT INTO rides
      (rider_id, driver_id, vehicle_class, status, bot_managed, pickup_label, pickup_lat, pickup_lng, dropoff_label, dropoff_lat, dropoff_lng,
       distance_km, duration_min, price_min, price_max, payment_method, eta_min, pickup_pin, scheduled_at, requested_at, accepted_at, driver_start_lat, driver_start_lng)
      VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)`)
      .run(req.user.id, driver.id, vehicle_class, 'requested', 1,
        String(pickup_label || 'Pickup').slice(0, 80), pickup_lat, pickup_lng,
        String(dropoff_label || 'Destination').slice(0, 80), dropoff_lat, dropoff_lng,
        Math.round(km * 10) / 10, min, p.min, p.max, payment_method, eta, makePin(), scheduled_at, now, now,
        driver.lat, driver.lng);

    // Simulated driver accepts near-instantly in demo/CI; app polls ride state
    db.prepare("UPDATE rides SET status = 'accepted', accepted_at = ? WHERE id = ?").run(Date.now(), info.lastInsertRowid);
    const ride = rideView(db.prepare('SELECT * FROM rides WHERE id = ?').get(info.lastInsertRowid));
    res.status(201).json({ ride });
  });

  app.get('/api/rides', auth, (req, res) => {
    const status = req.query.status;
    let rows;
    if (status === 'active') {
      rows = db.prepare("SELECT * FROM rides WHERE rider_id = ? AND status IN ('requested','accepted','arriving','in_progress') ORDER BY id DESC").all(req.user.id);
    } else {
      rows = db.prepare('SELECT * FROM rides WHERE rider_id = ? ORDER BY id DESC LIMIT 50').all(req.user.id);
    }
    res.json({ rides: rows.map(rideView) });
  });

  app.get('/api/rides/:id', auth, (req, res) => {
    const r = db.prepare('SELECT * FROM rides WHERE id = ? AND rider_id = ?').get(req.params.id, req.user.id);
    if (!r) return res.status(404).json({ error: 'Ride not found' });
    res.json({ ride: rideView(r) });
  });

  app.post('/api/rides/:id/cancel', auth, (req, res) => {
    const r = db.prepare('SELECT * FROM rides WHERE id = ? AND rider_id = ?').get(req.params.id, req.user.id);
    if (!r) return res.status(404).json({ error: 'Ride not found' });
    if (!['requested', 'accepted', 'arriving'].includes(r.status)) return res.status(409).json({ error: 'Cannot cancel at this stage' });
    db.prepare("UPDATE rides SET status = 'cancelled', cancelled_at = ?, cancel_reason = ? WHERE id = ?")
      .run(Date.now(), String((req.body || {}).reason || 'rider').slice(0, 80), r.id);
    res.json({ ride: rideView(db.prepare('SELECT * FROM rides WHERE id = ?').get(r.id)) });
  });

  // Demo/CI simulation tick: advances bot rides. Called by app polling /admin tick.
  app.post('/api/rides/:id/tick', auth, (req, res) => {
    const r = db.prepare('SELECT * FROM rides WHERE id = ? AND rider_id = ?').get(req.params.id, req.user.id);
    if (!r) return res.status(404).json({ error: 'Ride not found' });
    const next = advanceRide(r);
    res.json({ ride: rideView(next) });
  });

  function advanceRide(r) {
    const d = db.prepare('SELECT * FROM drivers WHERE id = ?').get(r.driver_id);
    const now = Date.now();
    if (r.status === 'accepted') {
      const arrived = Date.now() - r.accepted_at > (process.env.RIDE_SPEED_MS || 3000);
      if (arrived) {
        db.prepare("UPDATE rides SET status = 'arriving' WHERE id = ?").run(r.id);
        return db.prepare('SELECT * FROM rides WHERE id = ?').get(r.id);
      }
    } else if (r.status === 'arriving') {
      // driver moves toward pickup, then "arrived" after tick
      db.prepare("UPDATE rides SET status = 'arrived' WHERE id = ?").run(r.id);
      return db.prepare('SELECT * FROM rides WHERE id = ?').get(r.id);
    } else if (r.status === 'arrived') {
      db.prepare("UPDATE rides SET status = 'in_progress', started_at = ? WHERE id = ?").run(now, r.id);
      return db.prepare('SELECT * FROM rides WHERE id = ?').get(r.id);
    } else if (r.status === 'in_progress') {
      const final = Math.round((r.price_min + (r.price_max - r.price_min) * 0.4) * 100) / 100;
      db.prepare("UPDATE rides SET status = 'completed', completed_at = ?, final_price = ? WHERE id = ?").run(now, final, r.id);
      db.prepare('UPDATE users SET trips = trips + 1 WHERE id = ?').run(r.rider_id);
      db.prepare('UPDATE drivers SET earnings_today = earnings_today + ?, earnings_total = earnings_total + ?, trips = trips + 1 WHERE id = ?').run(final, final, r.driver_id);
      if (r.payment_method === 'wallet') {
        const pts = Math.round(final * 100) / 2.95;
        db.prepare('UPDATE users SET wallet_points = wallet_points - ? WHERE id = ?').run(Math.round(pts), r.rider_id);
        db.prepare('INSERT INTO wallet_tx (user_id, type, points, note, created_at) VALUES (?,?,?,?,?)').run(r.rider_id, 'ride', -Math.round(pts), `Trip to ${r.dropoff_label}`, now);
      }
      return db.prepare('SELECT * FROM rides WHERE id = ?').get(r.id);
    }
    return r;
  }

  // ---------- chat ----------
  app.get('/api/rides/:id/messages', auth, (req, res) => {
    const r = db.prepare('SELECT * FROM rides WHERE id = ? AND rider_id = ?').get(req.params.id, req.user.id);
    if (!r) return res.status(404).json({ error: 'Ride not found' });
    const msgs = db.prepare('SELECT * FROM messages WHERE ride_id = ? ORDER BY id ASC').all(r.id);
    res.json({ messages: msgs });
  });

  app.post('/api/rides/:id/messages', auth, (req, res) => {
    const r = db.prepare('SELECT * FROM rides WHERE id = ? AND rider_id = ?').get(req.params.id, req.user.id);
    if (!r) return res.status(404).json({ error: 'Ride not found' });
    const text = String((req.body || {}).text || '').slice(0, 300);
    if (!text) return res.status(400).json({ error: 'text required' });
    db.prepare('INSERT INTO messages (ride_id, sender, text, created_at) VALUES (?,?,?,?)').run(r.id, 'rider', text, Date.now());
    // Bot driver auto-reply
    const replies = ['On my way!', 'I am 2 minutes away.', 'Waiting at the corner.', 'Sure, no problem.', 'See you there.'];
    db.prepare('INSERT INTO messages (ride_id, sender, text, created_at) VALUES (?,?,?,?)').run(r.id, 'driver', replies[Math.floor(Math.random() * replies.length)], Date.now() + 1);
    const msgs = db.prepare('SELECT * FROM messages WHERE ride_id = ? ORDER BY id ASC').all(r.id);
    res.status(201).json({ messages: msgs });
  });

  // ---------- wallet ----------
  app.get('/api/wallet', auth, (req, res) => {
    const tx = db.prepare('SELECT * FROM wallet_tx WHERE user_id = ? ORDER BY id DESC LIMIT 30').all(req.user.id);
    res.json({ points: req.user.wallet_points, approx_usd: Math.round(req.user.wallet_points / 29.45 * 100) / 100, transactions: tx });
  });

  app.post('/api/wallet/topup', auth, (req, res) => {
    const { voucher } = req.body || {};
    const v = db.prepare('SELECT * FROM vouchers WHERE code = ? AND used_by IS NULL').get(String(voucher || '').trim().toUpperCase());
    if (!v) return res.status(400).json({ error: 'Invalid or used voucher' });
    db.prepare('UPDATE vouchers SET used_by = ? WHERE code = ?').run(req.user.id, v.code);
    db.prepare('INSERT INTO wallet_tx (user_id, type, points, note, created_at) VALUES (?,?,?,?,?)').run(req.user.id, 'topup', v.points, `Top up voucher ${v.code}`, Date.now());
    db.prepare('UPDATE users SET wallet_points = wallet_points + ? WHERE id = ?').run(v.points, req.user.id);
    res.json({ points: db.prepare('SELECT wallet_points FROM users WHERE id = ?').get(req.user.id).wallet_points });
  });

  app.post('/api/wallet/send', auth, (req, res) => {
    const { phone, points, pin } = req.body || {};
    const amt = Math.floor(Number(points));
    if (!amt || amt <= 0) return res.status(400).json({ error: 'points required' });
    if (String(pin) !== req.user.wallet_pin) return res.status(403).json({ error: 'Wrong PIN' });
    if (req.user.wallet_points < amt) return res.status(400).json({ error: 'Insufficient balance' });
    const target = db.prepare('SELECT * FROM users WHERE phone = ?').get(String(phone || ''));
    if (!target) return res.status(404).json({ error: 'Recipient not found' });
    db.prepare('UPDATE users SET wallet_points = wallet_points - ? WHERE id = ?').run(amt, req.user.id);
    db.prepare('UPDATE users SET wallet_points = wallet_points + ? WHERE id = ?').run(amt, target.id);
    db.prepare('INSERT INTO wallet_tx (user_id, type, points, note, created_at) VALUES (?,?,?,?,?)').run(req.user.id, 'send', -amt, `Sent to ${target.name}`, Date.now());
    db.prepare('INSERT INTO wallet_tx (user_id, type, points, note, created_at) VALUES (?,?,?,?,?)').run(target.id, 'receive', amt, `Received from ${req.user.name}`, Date.now());
    res.json({ points: db.prepare('SELECT wallet_points FROM users WHERE id = ?').get(req.user.id).wallet_points });
  });

  app.post('/api/wallet/pin', auth, (req, res) => {
    const { pin } = req.body || {};
    if (!/^\d{4}$/.test(String(pin || ''))) return res.status(400).json({ error: 'PIN must be 4 digits' });
    db.prepare('UPDATE users SET wallet_pin = ? WHERE id = ?').run(String(pin), req.user.id);
    res.json({ ok: true });
  });

  // ---------- driver endpoints (driver mode in same app) ----------
  function driverAuth(req, res, next) {
    const d = db.prepare('SELECT * FROM drivers WHERE user_id = ?').get(req.user.id);
    if (!d) return res.status(403).json({ error: 'Not a driver. Enable driver mode in Account.' });
    req.driver = d;
    next();
  }

  app.get('/api/driver/me', auth, driverAuth, (req, res) => {
    res.json({ driver: req.driver });
  });

  app.post('/api/driver/online', auth, driverAuth, (req, res) => {
    const { online, lat, lng } = req.body || {};
    db.prepare('UPDATE drivers SET online = ?, lat = COALESCE(?, lat), lng = COALESCE(?, lng), updated_at = ? WHERE id = ?')
      .run(online ? 1 : 0, lat ?? null, lng ?? null, Date.now(), req.driver.id);
    res.json({ driver: db.prepare('SELECT * FROM drivers WHERE id = ?').get(req.driver.id) });
  });

  app.get('/api/driver/requests', auth, driverAuth, (req, res) => {
    // pending requests near this driver (bot-managed rides excluded)
    const rows = db.prepare("SELECT r.*, u.name AS rider_name, u.rating AS rider_rating FROM rides r JOIN users u ON u.id = r.rider_id WHERE r.driver_id = ? AND r.status = 'requested' AND r.bot_managed = 0 ORDER BY r.id DESC").all(req.driver.id);
    res.json({ requests: rows });
  });

  app.post('/api/driver/rides/:id/accept', auth, driverAuth, (req, res) => {
    const r = db.prepare('SELECT * FROM rides WHERE id = ? AND driver_id = ?').get(req.params.id, req.driver.id);
    if (!r) return res.status(404).json({ error: 'Request not found' });
    db.prepare("UPDATE rides SET status = 'accepted', accepted_at = ?, bot_managed = 1 WHERE id = ?").run(Date.now(), r.id);
    res.json({ ride: rideView(db.prepare('SELECT * FROM rides WHERE id = ?').get(r.id)) });
  });

  app.post('/api/driver/rides/:id/decline', auth, driverAuth, (req, res) => {
    const r = db.prepare('SELECT * FROM rides WHERE id = ? AND driver_id = ?').get(req.params.id, req.driver.id);
    if (!r) return res.status(404).json({ error: 'Request not found' });
    db.prepare("UPDATE rides SET status = 'cancelled', cancelled_at = ?, cancel_reason = 'declined' WHERE id = ?").run(Date.now(), r.id);
    res.json({ ride: rideView(db.prepare('SELECT * FROM rides WHERE id = ?').get(r.id)) });
  });

  app.post('/api/driver/status', auth, driverAuth, (req, res) => {
    // driver advances their own ride: arriving -> arrived -> in_progress -> completed
    const r = db.prepare('SELECT * FROM rides WHERE id = ? AND driver_id = ?').get((req.body || {}).ride_id, req.driver.id);
    if (!r) return res.status(404).json({ error: 'Ride not found' });
    const next = advanceRide(r);
    res.json({ ride: rideView(next) });
  });

  app.get('/api/driver/earnings', auth, driverAuth, (req, res) => {
    const today = db.prepare("SELECT COUNT(*) AS trips, COALESCE(SUM(final_price), 0) AS total FROM rides WHERE driver_id = ? AND status = 'completed' AND completed_at > ?").all(req.driver.id, new Date().setHours(0, 0, 0, 0));
    const all = db.prepare("SELECT COUNT(*) AS trips, COALESCE(SUM(final_price), 0) AS total FROM rides WHERE driver_id = ? AND status = 'completed'").all(req.driver.id);
    const history = db.prepare("SELECT * FROM rides WHERE driver_id = ? ORDER BY id DESC LIMIT 20").all(req.driver.id);
    res.json({ today: today[0], total: all[0], rides: history.map(rideView) });
  });

  // become a driver
  app.post('/api/driver/signup', auth, (req, res) => {
    const { car_model, car_color, plate, vehicle_class = 'economy' } = req.body || {};
    if (!car_model || !plate) return res.status(400).json({ error: 'car_model and plate required' });
    const existing = db.prepare('SELECT id FROM drivers WHERE user_id = ?').get(req.user.id);
    if (existing) return res.status(409).json({ error: 'Already a driver' });
    const name = req.user.name;
    const info = db.prepare('INSERT INTO drivers (user_id, name, car_model, car_color, plate, vehicle_class, rating, trips, languages, online, is_bot, lat, lng, home_lat, home_lng, updated_at) VALUES (?,?,?,?,?,?,4.9,0,?,0,0,36.7538,3.0588,36.7538,3.0588,?)')
      .run(req.user.id, name, String(car_model).slice(0, 60), String(car_color || 'White').slice(0, 30), String(plate).slice(0, 20), vehicle_class, 'Arabic, French', Date.now());
    db.prepare('UPDATE users SET is_driver = 1 WHERE id = ?').run(req.user.id);
    res.status(201).json({ driver: db.prepare('SELECT * FROM drivers WHERE id = ?').get(info.lastInsertRowid) });
  });

  // ---------- admin ----------
  app.post('/api/admin/login', (req, res) => {
    const { username, password } = req.body || {};
    const envUser = process.env.ADMIN_USER || 'admin';
    const envPass = process.env.ADMIN_PASS || 'openride';
    if (username !== envUser || !bcrypt.compareSync(String(password || ''), bcrypt.hashSync(envPass, 10))) {
      return res.status(401).json({ error: 'Invalid credentials' });
    }
    const token = signJwt({ role: 'admin', exp: Math.floor(Date.now() / 1000) + 12 * 3600 });
    res.json({ token });
  });

  app.get('/api/admin/overview', adminAuth, (req, res) => {
    const rides = db.prepare("SELECT COUNT(*) c FROM rides").get().c;
    const completed = db.prepare("SELECT COUNT(*) c FROM rides WHERE status = 'completed'").get().c;
    const cancelled = db.prepare("SELECT COUNT(*) c FROM rides WHERE status = 'cancelled'").get().c;
    const active = db.prepare("SELECT COUNT(*) c FROM rides WHERE status IN ('requested','accepted','arriving','arrived','in_progress')").get().c;
    const revenue = db.prepare("SELECT COALESCE(SUM(final_price),0) s FROM rides WHERE status='completed'").get().s;
    const users = db.prepare('SELECT COUNT(*) c FROM users').get().c;
    const driversOnline = db.prepare('SELECT COUNT(*) c FROM drivers WHERE online = 1').get().c;
    const recent = db.prepare('SELECT r.*, u.name rider_name, d.name driver_name FROM rides r LEFT JOIN users u ON u.id = r.rider_id LEFT JOIN drivers d ON d.id = r.driver_id ORDER BY r.id DESC LIMIT 12').all();
    res.json({ rides, completed, cancelled, active, revenue: Math.round(revenue * 100) / 100, users, drivers_online: driversOnline, recent });
  });

  app.get('/api/admin/drivers', adminAuth, (req, res) => {
    res.json({ drivers: db.prepare('SELECT d.*, u.phone FROM drivers d JOIN users u ON u.id = d.user_id ORDER BY d.id').all() });
  });

  app.post('/api/admin/drivers/:id/suspend', adminAuth, (req, res) => {
    const { suspend } = req.body || {};
    db.prepare('UPDATE drivers SET suspended = ?, online = 0 WHERE id = ?').run(suspend ? 1 : 0, req.params.id);
    res.json({ driver: db.prepare('SELECT * FROM drivers WHERE id = ?').get(req.params.id) });
  });

  app.get('/api/admin/rides', adminAuth, (req, res) => {
    res.json({ rides: db.prepare('SELECT r.*, u.name rider_name, d.name driver_name FROM rides r LEFT JOIN users u ON u.id = r.rider_id LEFT JOIN drivers d ON d.id = r.driver_id ORDER BY r.id DESC LIMIT 100').all() });
  });

  app.post('/api/admin/vouchers', adminAuth, (req, res) => {
    const { points = 500, code: requested } = req.body || {};
    // honor an explicit code when given (tests use this for determinism); else generate
    const code = (typeof requested === 'string' && /^[A-Z0-9]{4,12}$/.test(requested.trim().toUpperCase()))
      ? requested.trim().toUpperCase()
      : makeToken(4).toUpperCase().slice(0, 8);
    try {
      db.prepare('INSERT INTO vouchers (code, points) VALUES (?,?)').run(code, Number(points));
    } catch {
      return res.status(409).json({ error: 'Voucher code already exists' });
    }
    res.status(201).json({ voucher: { code, points: Number(points) } });
  });

  app.get('/api/health', (req, res) => res.json({ ok: true, ts: Date.now() }));

  // ---------- dev/test helpers (CI + emulator tests) ----------
  // Reassign the latest active ride to a given driver as a live (non-bot) request.
  app.post('/api/dev/assign-ride', (req, res) => {
    if (process.env.NODE_ENV === 'production') return res.status(404).json({ error: 'Not found' });
    const { driver_user_phone, rider_phone } = req.body || {};
    if (!driver_user_phone) return res.status(400).json({ error: 'driver_user_phone required' });
    const driver = db.prepare('SELECT d.* FROM drivers d JOIN users u ON u.id = d.user_id WHERE u.phone = ?').get(driver_user_phone);
    if (!driver) return res.status(404).json({ error: 'Driver not found' });
    let ride;
    if (rider_phone) {
      const rider = db.prepare('SELECT id FROM users WHERE phone = ?').get(rider_phone);
      ride = rider && db.prepare("SELECT * FROM rides WHERE rider_id = ? AND status IN ('requested','accepted') ORDER BY id DESC LIMIT 1").get(rider.id);
    }
    if (!ride) ride = db.prepare("SELECT * FROM rides WHERE status IN ('requested','accepted') ORDER BY id DESC LIMIT 1").get();
    if (!ride) return res.status(404).json({ error: 'No active ride to assign' });
    db.prepare("UPDATE rides SET driver_id = ?, status = 'requested', bot_managed = 0, accepted_at = NULL WHERE id = ?").run(driver.id, ride.id);
    res.json({ ride: rideView(db.prepare('SELECT * FROM rides WHERE id = ?').get(ride.id)) });
  });

  // static admin dashboard — the checkout layout is repo/backend/src -> repo/admin,
  // but tolerate running straight from the repo root or a flat deploy dir
  const adminDir = [
    path.resolve(__dirname, '../../admin'),   // repo layout
    path.resolve(__dirname, 'admin'),         // flat deploy layout (src/ + admin/)
    path.resolve(__dirname, '../admin'),      // backend-only deploy
  ].find((d) => fs.existsSync(path.join(d, 'index.html')));
  if (adminDir) app.use('/admin', express.static(adminDir));
  app.get('/', (req, res) => res.redirect(adminDir ? '/admin/' : '/api/health'));

  return app;
}

if (process.env.OPENRIDE_NO_SERVE !== '1') {
  const dbPath = process.env.DB_PATH || path.resolve(__dirname, '../db/openride.db');
  const db = openDb(dbPath);
  const app = createApp(db);
  app.listen(PORT, () => console.log(`OpenRide API on :${PORT} (db: ${dbPath})`));
}
