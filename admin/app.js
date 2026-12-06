/* OpenRide Admin — vanilla JS, no build step. Talks to the backend API. */
const API = '';
let token = localStorage.getItem('adminToken') || '';
let map = null;
const driverMarkers = new Map();

const $ = (id) => document.getElementById(id);

async function api(method, url, body) {
  const res = await fetch(API + url, {
    method,
    headers: { 'content-type': 'application/json', ...(token ? { authorization: `Bearer ${token}` } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  });
  if (res.status === 401) { showLogin(); throw new Error('unauthorized'); }
  const json = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(json.error || res.status);
  return json;
}

function showLogin() {
  localStorage.removeItem('adminToken');
  token = '';
  $('app').classList.add('hidden');
  $('login').classList.remove('hidden');
}

async function showApp() {
  $('login').classList.add('hidden');
  $('app').classList.remove('hidden');
  if (!map) initMap();
  await refresh();
}

function initMap() {
  map = L.map('map').setView([36.7538, 3.0588], 12);
  L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
    maxZoom: 19,
    attribution: '&copy; OpenStreetMap contributors',
  }).addTo(map);
}

const statusBadge = (s) => {
  const cls = ['completed'].includes(s) ? 'completed' : ['cancelled'].includes(s) ? 'cancelled' : 'active';
  return `<span class="badge ${cls}">${s.replace('_', ' ')}</span>`;
};

async function refresh() {
  try {
    const ov = await api('GET', '/api/admin/overview');
    $('s-rides').textContent = ov.rides;
    $('s-active').textContent = ov.active;
    $('s-revenue').textContent = '$' + ov.revenue.toFixed(2);
    $('s-users').textContent = ov.users;
    $('s-drivers').textContent = ov.drivers_online;

    const { drivers } = await api('GET', '/api/admin/drivers');
    const tbody = $('drivers-table').querySelector('tbody');
    tbody.innerHTML = drivers.map((d) => `
      <tr>
        <td><b>${esc(d.name)}</b></td>
        <td>${esc(d.car_color)} ${esc(d.car_model)} · ${esc(d.plate)}</td>
        <td>${esc(d.vehicle_class)}</td>
        <td>${d.rating.toFixed(1)} ★</td>
        <td>${d.trips}</td>
        <td><span class="badge ${d.suspended ? 'suspended' : d.online ? 'online' : 'offline'}">${d.suspended ? 'suspended' : d.online ? 'online' : 'offline'}</span></td>
        <td><button class="btn ${d.suspended ? 'primary' : 'danger'} small" data-suspend="${d.id}" data-next="${d.suspended ? 'false' : 'true'}">${d.suspended ? 'Unsuspend' : 'Suspend'}</button></td>
      </tr>`).join('');
    tbody.querySelectorAll('[data-suspend]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        await api('POST', `/api/admin/drivers/${btn.dataset.suspend}/suspend`, { suspend: btn.dataset.next === 'true' });
        await refresh();
      });
    });

    // map: online drivers
    drivers.forEach((d) => {
      const icon = L.divIcon({ className: 'car-marker', html: `<div class="car ${d.suspended ? 'sus' : d.online ? 'on' : 'off'}">🚗</div>`, iconSize: [28, 28] });
      if (driverMarkers.has(d.id)) {
        driverMarkers.get(d.id).setLatLng([d.lat, d.lng]).setIcon(icon);
      } else {
        const m = L.marker([d.lat, d.lng], { icon }).addTo(map).bindPopup(`<b>${esc(d.name)}</b><br>${esc(d.car_model)} · ${d.plate}<br>${d.online ? 'Online' : 'Offline'}`);
        driverMarkers.set(d.id, m);
      }
    });

    const { rides } = await api('GET', '/api/admin/rides');
    $('rides-table').querySelector('tbody').innerHTML = rides.map((r) => `
      <tr>
        <td>#${r.id}</td>
        <td>${esc(r.rider_name || '–')}</td>
        <td>${esc(r.driver_name || '–')}</td>
        <td>${esc(r.pickup_label)} → ${esc(r.dropoff_label)}</td>
        <td>${esc(r.vehicle_class)}</td>
        <td>${statusBadge(r.status)}</td>
        <td>${r.final_price != null ? '$' + r.final_price.toFixed(2) : '$' + r.price_min + '–' + r.price_max}</td>
        <td class="muted">${new Date(r.requested_at).toLocaleString()}</td>
      </tr>`).join('');
  } catch (e) {
    if (e.message !== 'unauthorized') console.error(e);
  }
}

function esc(s) {
  return String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

$('login-form').addEventListener('submit', async (e) => {
  e.preventDefault();
  try {
    const { token: t } = await api('POST', '/api/admin/login', { username: $('login-user').value, password: $('login-pass').value });
    token = t;
    localStorage.setItem('adminToken', t);
    await showApp();
  } catch {
    $('login-err').classList.remove('hidden');
  }
});

$('logout').addEventListener('click', showLogin);
$('btn-refresh').addEventListener('click', refresh);
$('btn-voucher').addEventListener('click', async () => {
  const { voucher } = await api('POST', '/api/admin/vouchers', { points: 500 });
  $('voucher-out').textContent = `Voucher created: ${voucher.code} (${voucher.points} pts) — share it with riders.`;
});

if (token) showApp(); else showLogin();
