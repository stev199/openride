# OpenRide 🚗

An Uber-like ride-hailing system built end-to-end: **native Android app (rider + driver)**, **backend API**, **admin dashboard**, and **CI with real-emulator UI tests** — using only free and open services (OpenStreetMap tiles, no API keys required).

Built from the "Ride anywhere. Even offline." rider UI design (Mono UI kit: Manrope, 4/8dp grid, 32/20/18dp radii, light-first).

## 🟢 Live demo (always on)

| What | Where |
| --- | --- |
| **Backend API + admin dashboard** | `https://<current-tunnel>.trycloudflare.com` — the URL rotates every ~6h; **the current one is always published at [`demo-live/api-url.json`](demo-live/api-url.json)** (served on [GitHub Pages](https://stev199.github.io/openride/demo-live/api-url.json)) |
| **Admin dashboard (static mirror)** | https://stev199.github.io/openride/admin/ — needs the live API; open it and it uses the discovery file too |
| **User APK** | Actions artifact `openride-debug-apk` → `OpenRide-demo.apk` (release API config, debug-signed, side-loadable) |

The demo backend runs **on a GitHub Actions runner** (workflow [`demo-backend-live.yml`](.github/workflows/demo-backend-live.yml)): each run serves for ~5¾ hours behind a cloudflared quick-tunnel, publishes its URL to this repo (which Pages serves), then the 6h cron schedule starts the next run. The Android app resolves the current URL automatically from the discovery file, so the APK keeps working across rotations. Demo login: any phone number, e.g. **+213 555 010 101** (OTP auto-fills in dev mode). Admin: `admin` / `openride`.

> Note: the tunnel URL is rate-limited by Cloudflare occasionally; if the API is briefly down, the next scheduled run restores it within ~6 hours.

## What's inside

| Part | Stack | Where |
| --- | --- | --- |
| Android app (rider + driver) | Kotlin, Jetpack Compose, Material 3, osmdroid (OSM maps), kotlinx.serialization | [`android/`](android/) |
| Backend API | Node.js 20+, Express, SQLite (built-in `node:sqlite`, falls back to better-sqlite3), JWT, OTP auth | [`backend/`](backend/) |
| Admin dashboard | Vanilla HTML/CSS/JS + Leaflet (OSM), no build step | [`admin/`](admin/) |
| CI | GitHub Actions: build APK, unit tests, **instrumented UI tests on a real Android emulator**, API integration tests, admin Playwright tests | [`.github/workflows/`](.github/workflows/) |

## Screens (from the design)

1. **Login** — phone + OTP (dev mode auto-fills), Telegram/email options
2. **Home** — OSM map with live driver markers, "Where to?" sheet, saved places, drivers nearby
3. **Search** — All/Saved/Recent/Visited tabs, distance-sorted results
4. **Choose ride** — Now/Schedule, Economy/Comfort/XL/Bike with price ranges, Wallet/Cash/Promo
5. **Ride progress** — driver ETA, pickup PIN, chat (driver auto-replies), SOS, cancel
6. **Activity** — history with Rebook/Receipt, Completed/Cancelled filters
7. **Wallet** — points balance, voucher top-up, send with PIN, recent activity
8. **Account** — profile edit, language, saved places, offline settings, log out
9. **Offline maps** — cached regions, storage usage, download toggles
10. **Offline network** — Bluetooth relay mesh concept UI
11. **Driver mode** — online toggle, earnings, NEW REQUEST cards with Accept/Decline, trip progression

## Run locally

### Backend
```bash
cd backend
npm install
node seed.js        # demo data: rider Amira, 7 bot drivers, ride history
npm start           # http://localhost:3000
```

### Admin dashboard
Open http://localhost:3000/admin — login `admin` / `openride` (change via `ADMIN_USER`/`ADMIN_PASS`).

### Android app
```bash
cd android
./gradlew assembleDebug
```
Install `app/build/outputs/apk/debug/app-debug.apk`. The debug build points at `http://10.0.2.2:3000` (emulator → host), so run the backend on your machine first. Demo login: **+213 555 010 101** (OTP auto-fills in dev mode).

### Tests
```bash
cd backend && npm test                 # 17 API integration tests
cd admin && npm test                   # 10 Playwright dashboard tests
cd android && ./gradlew testDebugUnitTest          # live-API unit tests (backend must run)
cd android && ./gradlew connectedDebugAndroidTest  # emulator UI tests (backend must run)
```

## API overview

- `POST /api/auth/request-otp` / `verify-otp` — phone login (dev mode returns the OTP)
- `GET/POST /api/me`, `GET/POST/DELETE /api/places`, `GET /api/search`
- `POST /api/estimate` — price ranges for all vehicle classes
- `GET /api/drivers/nearby` — online drivers with distances
- `POST /api/rides` → lifecycle `requested → accepted → arriving → arrived → in_progress → completed` (`POST /api/rides/:id/tick` advances the simulation), `POST /api/rides/:id/cancel`, `GET /api/rides/:id/messages` chat
- Wallet: `GET /api/wallet`, `POST /api/wallet/topup|send|pin`
- Driver: `POST /api/driver/signup`, `POST /api/driver/online`, `GET /api/driver/requests`, `POST /api/driver/rides/:id/accept|decline`, `POST /api/driver/status`, `GET /api/driver/earnings`
- Admin: `POST /api/admin/login`, `GET /api/admin/overview|drivers|rides`, `POST /api/admin/drivers/:id/suspend`, `POST /api/admin/vouchers`

## CI (GitHub Actions, all free tier)

- **backend.yml** — 17 API integration tests + 10 admin Playwright tests
- **android.yml** — assembleDebug + live-API unit tests, uploads the APK artifact
- **android-ui.yml** — boots a real API 30 x86_64 emulator (KVM), starts the backend on the host, runs `connectedDebugAndroidTest`: full rider flow (login → book → completed ride), activity, wallet top-up, offline screens, and the driver flow (signup → online → accept → complete)

## Free/open services used

- Maps: **OpenStreetMap** tiles (osmdroid on Android, Leaflet on web)
- Fonts: **Manrope** (OFL, bundled in the app)
- Everything else is local: SQLite, self-hosted Node API, no third-party keys

## Notes

- Ride simulation: seeded bot drivers auto-accept; `POST /api/rides/:id/tick` advances them deterministically (CI sets `RIDE_SPEED_MS=3000`). Real drivers use `/api/driver/status`.
- Dev mode (`NODE_ENV != production`) returns OTPs in API responses for demo and testing convenience.
