// API integration tests — runs against an in-process app with a temp DB.
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import os from 'node:os';

process.env.NODE_ENV = 'test'; // OTP visible
process.env.RIDE_SPEED_MS = '500'; // fast simulation
process.env.OPENRIDE_NO_SERVE = '1'; // set BEFORE importing server (imports are hoisted)

const { openDb } = await import('../src/db.js');
const { createApp } = await import('../src/server.js');

const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'openride-test-'));
const db = openDb(path.join(tmp, 'test.db'));

// Minimal POI seed so search endpoints have data
for (const [label, address, lat, lng] of [
  ['Grande Poste', 'Algiers Centre', 36.7719, 3.0589],
  ['Airport Houari Boumediene', 'Dar El Beida', 36.6979, 3.2154],
  ['Café Tantonville', 'Hydra', 36.7469, 3.0350],
]) {
  db.prepare('INSERT INTO places (user_id, label, address, lat, lng, kind, visits, minutes, created_at) VALUES (NULL,?,?,?,?,?,?,?,?)')
    .run(label, address, lat, lng, 'poi', 2, 8, Date.now());
}

const app = createApp(db);

let server;
const BASE = 'http://localhost:3999';
async function api(method, url, { token, body } = {}) {
  const res = await fetch(BASE + url, {
    method,
    headers: { 'content-type': 'application/json', ...(token ? { authorization: `Bearer ${token}` } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  });
  let json = null;
  try { json = await res.json(); } catch { /* html error */ }
  return { status: res.status, json };
}

test.before(async () => {
  await new Promise((r) => { server = app.listen(3999, r); });
});

test.after(async () => {
  await new Promise((r) => server.close(r));
  fs.rmSync(tmp, { recursive: true, force: true });
});

test('health', async () => {
  const { status, json } = await api('GET', '/api/health');
  assert.equal(status, 200);
  assert.equal(json.ok, true);
});

test('otp flow rejects wrong code', async () => {
  const phone = '+213555999001';
  await api('POST', '/api/auth/request-otp', { body: { phone } });
  const bad = await api('POST', '/api/auth/verify-otp', { body: { phone, code: '000000' } });
  assert.equal(bad.status, 401);
});

test('full auth: otp -> token -> me, new user gets referral points', async () => {
  const phone = '+213555999002';
  const { json: req } = await api('POST', '/api/auth/request-otp', { body: { phone } });
  assert.ok(req.otp, 'dev mode returns otp');
  const { status, json } = await api('POST', '/api/auth/verify-otp', { body: { phone, code: req.otp, name: 'Test Rider' } });
  assert.equal(status, 200);
  assert.ok(json.token);
  assert.equal(json.user.name, 'Test Rider');
  assert.equal(json.user.wallet_points, 100);
  const me = await api('GET', '/api/me', { token: json.token });
  assert.equal(me.json.user.phone, phone);
  globalThis.TOKEN = json.token;
});

test('invalid phone rejected', async () => {
  const { status } = await api('POST', '/api/auth/request-otp', { body: { phone: '123' } });
  assert.equal(status, 400);
});

test('places: create, list, delete', async () => {
  const t = globalThis.TOKEN;
  const { status, json } = await api('POST', '/api/places', {
    token: t, body: { label: 'Gym', address: 'Hydra', lat: 36.75, lng: 3.03, kind: 'saved' },
  });
  assert.equal(status, 201);
  const list = await api('GET', '/api/places', { token: t });
  assert.ok(list.json.places.some((p) => p.label === 'Gym'));
  const del = await api('DELETE', `/api/places/${json.place.id}`, { token: t });
  assert.equal(del.status, 200);
  const list2 = await api('GET', '/api/places', { token: t });
  assert.ok(!list2.json.places.some((p) => p.label === 'Gym'));
});

test('seed POIs searchable', async () => {
  const t = globalThis.TOKEN;
  const { json } = await api('GET', '/api/search?q=grande', { token: t });
  assert.ok(json.results.length >= 1);
  assert.ok(json.results[0].label.toLowerCase().includes('grande'));
  assert.ok(typeof json.results[0].distance_km === 'number');
});

test('estimate returns all vehicle classes with prices', async () => {
  const t = globalThis.TOKEN;
  const { status, json } = await api('POST', '/api/estimate', {
    token: t, body: { pickup_lat: 36.7621, pickup_lng: 3.0493, dropoff_lat: 36.6979, dropoff_lng: 3.2154 },
  });
  assert.equal(status, 200);
  assert.equal(json.options.length, 4);
  for (const o of json.options) {
    assert.ok(o.price_min > 0 && o.price_max > o.price_min);
    assert.ok(o.eta_min >= 1);
  }
  // economy cheaper than xl
  const eco = json.options.find((o) => o.vehicle_class === 'economy');
  const xl = json.options.find((o) => o.vehicle_class === 'xl');
  assert.ok(eco.price_max < xl.price_min);
});

test('estimate validates input', async () => {
  const t = globalThis.TOKEN;
  const { status } = await api('POST', '/api/estimate', { token: t, body: { pickup_lat: 1 } });
  assert.equal(status, 400);
});

test('drivers nearby with distances', async () => {
  const t = globalThis.TOKEN;
  // Seed some bot drivers
  const uid = db.prepare('SELECT id FROM users WHERE phone = ?').get('+213555999002').id;
  db.prepare('INSERT INTO users (phone,name,is_driver,created_at) VALUES (?,?,1,?)').run('+213661999001', 'Bot One', Date.now());
  const uid2 = db.prepare('SELECT id FROM users WHERE phone = ?').get('+213661999001').id;
  db.prepare('INSERT INTO drivers (user_id,name,car_model,car_color,plate,vehicle_class,rating,trips,languages,online,is_bot,lat,lng,home_lat,home_lng,updated_at) VALUES (?,?,?,?,?,?,?,?,?,1,1,?,?,?,?,?)')
    .run(uid2, 'Bot One', 'Kia Picanto', 'Red', '999 999 16', 'economy', 4.8, 100, 'Arabic', 36.763, 3.050, 36.763, 3.050, Date.now());
  const { json } = await api('GET', '/api/drivers/nearby?lat=36.7621&lng=3.0493', { token: t });
  assert.ok(json.count >= 1);
  assert.ok(json.drivers[0].distance_km !== undefined);
});

test('ride lifecycle: create -> accepted -> arriving -> arrived -> in_progress -> completed', async () => {
  const t = globalThis.TOKEN;
  const { status, json } = await api('POST', '/api/rides', {
    token: t,
    body: { vehicle_class: 'economy', pickup_label: 'Home', pickup_lat: 36.7621, pickup_lng: 3.0493, dropoff_label: 'Airport', dropoff_lat: 36.6979, dropoff_lng: 3.2154, payment_method: 'cash' },
  });
  assert.equal(status, 201);
  const ride = json.ride;
  assert.ok(ride.id > 0);
  assert.ok(['requested', 'accepted'].includes(ride.status));
  assert.equal(ride.driver.name, 'Bot One'); // nearest
  assert.ok(/^\d{4}$/.test(ride.pickup_pin));
  const id = ride.id;

  await new Promise((r) => setTimeout(r, 600)); // RIDE_SPEED_MS
  const s1 = await api('POST', `/api/rides/${id}/tick`, { token: t, body: {} });
  assert.equal(s1.json.ride.status, 'arriving');
  const s2 = await api('POST', `/api/rides/${id}/tick`, { token: t, body: {} });
  assert.equal(s2.json.ride.status, 'arrived');
  const s3 = await api('POST', `/api/rides/${id}/tick`, { token: t, body: {} });
  assert.equal(s3.json.ride.status, 'in_progress');
  const s4 = await api('POST', `/api/rides/${id}/tick`, { token: t, body: {} });
  assert.equal(s4.json.ride.status, 'completed');
  const final = s4.json.ride.final_price;
  assert.ok(final >= s4.json.ride.price_min && final <= s4.json.ride.price_max);

  // active ride list empty now
  const act = await api('GET', '/api/rides?status=active', { token: t });
  assert.equal(act.json.rides.length, 0);
  const all = await api('GET', '/api/rides', { token: t });
  assert.ok(all.json.rides.some((r) => r.id === id && r.status === 'completed'));
});

test('cannot create second active ride', async () => {
  const t = globalThis.TOKEN;
  await api('POST', '/api/rides', {
    token: t,
    body: { vehicle_class: 'economy', pickup_lat: 36.7621, pickup_lng: 3.0493, dropoff_lat: 36.6979, dropoff_lng: 3.2154 },
  });
  const dup = await api('POST', '/api/rides', {
    token: t,
    body: { vehicle_class: 'economy', pickup_lat: 36.7621, pickup_lng: 3.0493, dropoff_lat: 36.7, dropoff_lng: 3.2 },
  });
  assert.equal(dup.status, 409);
  // cleanup
  const act = await api('GET', '/api/rides?status=active', { token: t });
  await api('POST', `/api/rides/${act.json.rides[0].id}/cancel`, { token: t, body: { reason: 'cleanup' } });
});

test('cancel ride works', async () => {
  const t = globalThis.TOKEN;
  const { json } = await api('POST', '/api/rides', {
    token: t,
    body: { vehicle_class: 'economy', pickup_lat: 36.7621, pickup_lng: 3.0493, dropoff_lat: 36.7, dropoff_lng: 3.2 },
  });
  const c = await api('POST', `/api/rides/${json.ride.id}/cancel`, { token: t, body: { reason: 'test' } });
  assert.equal(c.json.ride.status, 'cancelled');
});

test('chat: send message, driver auto-replies', async () => {
  const t = globalThis.TOKEN;
  const { json } = await api('POST', '/api/rides', {
    token: t,
    body: { vehicle_class: 'economy', pickup_lat: 36.7621, pickup_lng: 3.0493, dropoff_lat: 36.7, dropoff_lng: 3.2 },
  });
  const id = json.ride.id;
  const send = await api('POST', `/api/rides/${id}/messages`, { token: t, body: { text: 'At the entrance' } });
  assert.equal(send.status, 201);
  const msgs = send.json.messages;
  assert.ok(msgs.some((m) => m.sender === 'rider' && m.text === 'At the entrance'));
  assert.ok(msgs.some((m) => m.sender === 'driver'));
  await api('POST', `/api/rides/${id}/cancel`, { token: t, body: {} });
});

test('wallet: voucher topup, send with PIN, wrong PIN rejected', async () => {
  const t = globalThis.TOKEN;
  // admin creates voucher
  const adm = await api('POST', '/api/admin/login', { body: { username: 'admin', password: 'openride' } });
  const v = await api('POST', '/api/admin/vouchers', { token: adm.json.token, body: { points: 500 } });
  const code = v.json.voucher.code;
  const top = await api('POST', '/api/wallet/topup', { token: t, body: { voucher: code } });
  assert.equal(top.status, 200);
  assert.equal(top.json.points, 600); // 100 referral + 500

  // second user for send
  const phone = '+213555999003';
  const { json: r2 } = await api('POST', '/api/auth/request-otp', { body: { phone } });
  const v2 = await api('POST', '/api/auth/verify-otp', { body: { phone, code: r2.otp, name: 'Sara Test' } });
  assert.equal(v2.status, 200);

  const wrongPin = await api('POST', '/api/wallet/send', { token: t, body: { phone, points: 50, pin: '9999' } });
  assert.equal(wrongPin.status, 403);
  const ok = await api('POST', '/api/wallet/send', { token: t, body: { phone, points: 150, pin: '4821' } });
  assert.equal(ok.status, 200);
  assert.equal(ok.json.points, 450);
  const w = await api('GET', '/api/wallet', { token: t });
  assert.equal(w.json.points, 450);
  assert.ok(w.json.transactions.some((x) => x.note === 'Sent to Sara Test'));
  const w2 = await api('GET', '/api/wallet', { token: v2.json.token });
  assert.equal(w2.json.points, 250); // 100 referral + 150
});

test('driver signup, online toggle, requests, accept, earnings', async () => {
  const t = globalThis.TOKEN;
  const su = await api('POST', '/api/driver/signup', {
    token: t, body: { car_model: 'Toyota Corolla', car_color: 'White', plate: '111 222 16', vehicle_class: 'economy' },
  });
  assert.equal(su.status, 201);
  const online = await api('POST', '/api/driver/online', { token: t, body: { online: true, lat: 36.7621, lng: 3.0493 } });
  assert.equal(online.json.driver.online, 1);
  const me = await api('GET', '/api/driver/me', { token: t });
  assert.equal(me.json.driver.plate, '111 222 16');

  // rider 2 requests; driver sees it (bot_managed=0 required)... our rides always assign bot;
  // for the driver-request flow we insert a direct pending request for this driver.
  const phone = '+213555999004';
  const { json: r2 } = await api('POST', '/api/auth/request-otp', { body: { phone } });
  const v2 = await api('POST', '/api/auth/verify-otp', { body: { phone, code: r2.otp, name: 'Rider Two' } });
  const rt = v2.json.token;
  const created = await api('POST', '/api/rides', {
    token: rt, body: { vehicle_class: 'economy', pickup_lat: 36.7621, pickup_lng: 3.0493, dropoff_lat: 36.7, dropoff_lng: 3.2 },
  });
  // reassign to the human driver as a pending request
  db.prepare("UPDATE rides SET driver_id = (SELECT id FROM drivers WHERE user_id = (SELECT id FROM users WHERE phone='+213555999002')), status='requested', bot_managed=0, accepted_at=NULL WHERE id = ?").run(created.json.ride.id);
  const reqs = await api('GET', '/api/driver/requests', { token: t });
  assert.ok(reqs.json.requests.length >= 1);
  assert.equal(reqs.json.requests[0].rider_name, 'Rider Two');
  const acc = await api('POST', `/api/driver/rides/${created.json.ride.id}/accept`, { token: t, body: {} });
  assert.equal(acc.json.ride.status, 'accepted');
  // advance to completion via driver status (accepted -> arriving after RIDE_SPEED_MS)
  await new Promise((r) => setTimeout(r, 600));
  const st = await api('POST', '/api/driver/status', { token: t, body: { ride_id: created.json.ride.id } });
  assert.ok(['arriving', 'arrived'].includes(st.json.ride.status), `got ${st.json.ride.status}`);
  const earn = await api('GET', '/api/driver/earnings', { token: t });
  assert.ok(typeof earn.json.total.total === 'number');
});

test('admin: login, overview, drivers, suspend', async () => {
  const bad = await api('POST', '/api/admin/login', { body: { username: 'admin', password: 'nope' } });
  assert.equal(bad.status, 401);
  const adm = await api('POST', '/api/admin/login', { body: { username: 'admin', password: 'openride' } });
  assert.ok(adm.json.token);
  const ov = await api('GET', '/api/admin/overview', { token: adm.json.token });
  assert.equal(ov.status, 200);
  assert.ok(ov.json.rides >= 3);
  assert.ok(ov.json.users >= 2);
  const dr = await api('GET', '/api/admin/drivers', { token: adm.json.token });
  assert.ok(dr.json.drivers.length >= 1);
  const someDriver = dr.json.drivers[0];
  const sus = await api('POST', `/api/admin/drivers/${someDriver.id}/suspend`, { token: adm.json.token, body: { suspend: true } });
  assert.equal(sus.json.driver.suspended, 1);
  const uns = await api('POST', `/api/admin/drivers/${someDriver.id}/suspend`, { token: adm.json.token, body: { suspend: false } });
  assert.equal(uns.json.driver.suspended, 0);
  // unauthorized
  const no = await api('GET', '/api/admin/overview');
  assert.equal(no.status, 401);
});

test('security: bad token rejected', async () => {
  const { status } = await api('GET', '/api/me', { token: 'garbage.token.here' });
  assert.equal(status, 401);
});
