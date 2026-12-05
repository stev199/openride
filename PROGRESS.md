# OpenRide Progress State (for session recovery)

Repo: https://github.com/stev199/openride (public, main branch)
Token: in /home/z/.config/gh/hosts.yml + git remote URL (never commit)

## Stack decisions
- Android: Kotlin + Jetpack Compose + osmdroid (OSM tiles, free, no keys), minSdk 24, target 34
- Backend: Node 20 + Express + better-sqlite3, JWT, port 3000 (TEST env: 3000)
- Admin: vanilla HTML/JS + Leaflet (free, no keys)
- Design system (from PDF p13): Manrope font, 4/8dp grid, radii sheet 32/card 20/button 18/chip 18,
  colors bg #F5F5F5 surface #FFFFFF surface-2 #F0F0F0 line #E0E0E0 text #0A0A0A muted #5E5E5E accent #000000
- Type scale: Display 44/800, Title 26/800, Body strong 17/700, Body 15/500, Caption 13/500

## Screens (from PDF)
1. Login (phone +213, Telegram/email continue, ToS)
2. Home map (Where to?, saved Home/Work/Airport, drivers nearby, bottom nav Ride/Activity/Wallet/Account, "Offline maps ready" banner)
3. Search destination (tabs All/Saved/Recent/Visited, results w/ distances, saved places)
4. Ride options (Economy/Comfort/XL/Bike chips, driver card Karim B 4.9★, $19, Request this driver)
5. Choose ride (Now/Schedule, ride class cards with prices, Wallet balance, Request Economy, Promo)
6. Activity (All/Completed/Cancelled tabs, trip history w/ Rebook + Receipt)
7. Wallet (points balance 1,240 pts ≈ $42.10, Top up/Send/Request/Scan QR, recent activity, PIN)
8. Account (profile Amira Benali 4.9★ 128 trips, settings rows, Log out)
9. Offline maps (412 MB of 1GB, pinned regions, download toggles)
10. Offline network (Bluetooth relay, 2 hops, toggles)
11. Ride in progress (driver arriving 3 min, driver card, Chat/Call/Share, SOS, pickup PIN 4821, Cancel)
12. Driver mode (You're online, $86.40 earned, NEW REQUEST $9.40, 4.8★ rider, decline/accept)
13. Design system (Mono UI kit)

## Architecture
- backend/: server.js (Express), lib/db.js (sqlite schema), seed.js, test/api.test.js (node:test + fetch)
- admin/: index.html + app.js + style.css (served by backend at /admin), test/admin.test.mjs (Playwright)
- android/: OpenRide app, Gradle Kotlin DSL, compose BOM, retrofit + kotlinx-serialization, osmdroid 6.1.18
- CI workflows: android.yml (build+unit), ui-test.yml (emulator + gradle connectedCheck against local backend), backend.yml (API tests), admin.yml (Playwright)

## Status
- [x] PDF analyzed, repo created & pushed
- [ ] backend
- [ ] android
- [ ] admin
- [ ] tests
- [ ] CI green

## Key facts for resume
- Push with: cd /home/z/my-project && git add -A && git commit -m "..." && git push
- Emulator API level: use reactivecircus/android-emulator-runner@v2 API 30 (fast, KVM)
- Demo rider phone +213 555 0101 (Amira), demo driver Karim +213 661 0202 (seeded, online)
- OTP: in dev mode backend returns otp in response AND logs it; app auto-fills in demo mode
