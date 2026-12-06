# OpenRide 🚗

An Uber-like ride-hailing system built end-to-end: **native Android app (rider + driver)**, **backend API**, **admin dashboard**, and **CI with real-emulator UI tests** — using only free and open services (OpenStreetMap tiles, no API keys required).

Built from the "Ride anywhere. Even offline." rider UI design (Mono UI kit: Manrope, 4/8dp grid, 32/20/18dp radii, light-first).

## What's inside

| Part | Stack | Where |
| --- | --- | --- |
| Android app (rider + driver) | Kotlin, Jetpack Compose, Material 3, osmdroid (OSM maps), kotlinx.serialization | [`android/`](android/) |
| Backend API | Node.js 20, Express, SQLite (better-sqlite3), JWT, OTP auth | [`backend/`](backend/) |
| Admin dashboard | Vanilla HTML/CSS/JS + Leaflet (OSM), no build step | [`admin/`](admin/) |
| CI | GitHub Actions: build APK, unit tests, **instrumented UI tests on a real Android emulator**, API integration tests, admin Playwright tests | [`.github/workflows/`](.github/workflows/) |

## Screens (from the design PDF, pages 1-13)

| # | PDF page | Screen | Status |
| --- | --- | --- | --- |
| 1 | p1 | **Login** — dark hero "Ride anywhere. Even offline.", +213 phone field, Telegram/email options | ✅ |
| 2 | p2 | **Home** — OSM map with live driver markers, "Where to?" sheet, Good evening greeting, saved places, drivers-nearby pill | ✅ |
| 3 | p3 | **Search** — All/Saved/Recent/Visited tabs, distance-sorted results (Grande Poste, Grand Hôtel, Café Tantonville...) | ✅ |
| 4 | p4 | **Drivers nearby preview** — map with car markers + "2 min" tooltip, Economy/Comfort/XL/Bike chips, Karim B. driver card (4.9★, 1,204 trips) | ✅ |
| 5 | p5 | **Choose ride** — Now/Schedule toggle, Economy/Comfort/XL/Bike cards with $ ranges, Wallet/Cash/Promo, Request Economy | ✅ |
| 6 | p6 | **Activity** — history cards (Home → Airport $20.40...) with Rebook/Receipt, All/Completed/Cancelled/Scheduled filters | ✅ |
| 7 | p7 | **Wallet** — dark gradient balance card (1,240 pts), Top up/Send/Request/Scan QR, recent activity list | ✅ |
| 8 | p8 | **Account** — Amira Benali profile (4.9★ · 128 trips), settings rows, Log out | ✅ |
| 9 | p9 | **Offline maps** — cached regions (Algiers centre 86 MB...), storage progress bar, toggles | ✅ |
| 10 | p10 | **Offline network** — Bluetooth relay diagram (You → Relay → Driver), toggles | ✅ |
| 11 | p11 | **Ride progress** — "Driver is arriving" ETA badge, driver card, Chat/Call/Share/SOS, pickup PIN | ✅ |
| 12 | p12 | **Driver mode** — "You're online" pill with earnings, NEW REQUEST card ($9.40, countdown ring), Accept/Decline | ✅ |
| 13 | p13 | **Mono UI kit** — the design system spec (Manrope, colors, radii) implemented in `Theme.kt` | ✅ |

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
- **android-ui.yml** — builds both APKs up front (with retry against Maven Central 429s), boots a real API 30 x86_64 emulator (KVM), starts the backend on the host, then installs the APKs and runs the tests via `am instrument`: full rider flow (login → book → completed ride), activity, wallet top-up, offline screens, and the driver flow (signup → online → accept → complete)

## Free/open services used

- Maps: **OpenStreetMap** tiles (osmdroid on Android, Leaflet on web)
- Fonts: **Manrope** (OFL, bundled in the app)
- Everything else is local: SQLite, self-hosted Node API, no third-party keys

## Notes

- Ride simulation: seeded bot drivers auto-accept; `POST /api/rides/:id/tick` advances them deterministically (CI sets `RIDE_SPEED_MS=3000`). Real drivers use `/api/driver/status`.
- Dev mode (`NODE_ENV != production`) returns OTPs in API responses for demo and testing convenience.
