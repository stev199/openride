// Admin dashboard Playwright tests — runs against a live backend serving /admin.
import { chromium } from 'playwright';

const BASE = process.env.ADMIN_BASE || 'http://localhost:3000';
let passed = 0, failed = 0;
const fails = [];

async function t(name, fn) {
  try { await fn(); passed++; console.log(`  ✔ ${name}`); }
  catch (e) { failed++; fails.push(`${name}: ${e.message.split('\n')[0]}`); console.log(`  ✖ ${name}\n    ${e.message.split('\n')[0]}`); }
}

const browser = await chromium.launch();
const page = await browser.newPage({ viewport: { width: 1280, height: 900 } });

// login screen shows
await t('login screen visible', async () => {
  await page.goto(BASE + '/admin/');
  await page.waitForSelector('#login', { timeout: 8000 });
  const has = await page.isVisible('#login-form');
  if (!has) throw new Error('login form not visible');
});

await t('wrong password rejected', async () => {
  await page.fill('#login-user', 'admin');
  await page.fill('#login-pass', 'wrong');
  await page.click('#login-form button[type=submit]');
  await page.waitForSelector('#login-err:not(.hidden)', { timeout: 5000 });
});

await t('login succeeds and dashboard shows', async () => {
  await page.fill('#login-pass', 'openride');
  await page.click('#login-form button[type=submit]');
  await page.waitForSelector('#app:not(.hidden)', { timeout: 8000 });
  await page.waitForSelector('#s-rides', { timeout: 5000 });
});

await t('stats populate from API', async () => {
  await page.waitForFunction(() => document.querySelector('#s-rides').textContent !== '–', null, { timeout: 8000 });
  const rides = await page.textContent('#s-rides');
  if (!/^\d+$/.test(rides.trim())) throw new Error('rides stat not numeric: ' + rides);
  const users = await page.textContent('#s-users');
  if (!/^\d+$/.test(users.trim())) throw new Error('users stat not numeric: ' + users);
});

await t('map renders with OSM tiles and driver markers', async () => {
  await page.waitForSelector('.leaflet-tile-loaded', { timeout: 10000 });
  const tiles = await page.$$eval('.leaflet-tile-loaded', (els) => els.length);
  if (tiles < 1) throw new Error('no map tiles loaded');
  await page.waitForSelector('.car-marker', { timeout: 8000 });
});

await t('drivers table lists seeded drivers', async () => {
  await page.waitForFunction(() => document.querySelectorAll('#drivers-table tbody tr').length > 0, null, { timeout: 8000 });
  const rows = await page.$$eval('#drivers-table tbody tr', (els) => els.map((e) => e.textContent));
  if (!rows.some((r) => r.includes('Karim'))) throw new Error('Karim B. not in drivers table');
});

await t('suspend and unsuspend a driver', async () => {
  await page.click('#drivers-table tbody tr:first-child [data-suspend]');
  await page.waitForFunction(() => document.querySelector('#drivers-table tbody tr:first-child .badge.suspended') !== null, null, { timeout: 8000 });
  await page.click('#drivers-table tbody tr:first-child [data-suspend]');
  await page.waitForFunction(() => document.querySelector('#drivers-table tbody tr:first-child .badge.suspended') === null, null, { timeout: 8000 });
});

await t('rides table lists rides with status badges', async () => {
  await page.waitForFunction(() => document.querySelectorAll('#rides-table tbody tr').length > 0, null, { timeout: 8000 });
  const badges = await page.$$eval('#rides-table .badge', (els) => els.length);
  if (badges < 1) throw new Error('no status badges');
});

await t('voucher creation works', async () => {
  await page.click('#btn-voucher');
  await page.waitForFunction(() => /Voucher created: [A-Z0-9]+/.test(document.querySelector('#voucher-out').textContent), null, { timeout: 8000 });
});

await t('logout returns to login', async () => {
  await page.click('#logout');
  await page.waitForSelector('#login:not(.hidden)', { timeout: 5000 });
});

await browser.close();
console.log(`\nadmin tests: ${passed} pass, ${failed} fail`);
if (failed > 0) { console.error(fails.join('\n')); process.exit(1); }
