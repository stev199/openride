# OpenRide Progress State (for session recovery)

Repo: https://github.com/stev199/openride (public, main branch)
Token: in /home/z/.config/gh/hosts.yml + git remote URL (never commit)

## Status: mostly complete
- backend: 17/17 API integration tests PASS (CI green)
- admin: 10/10 Playwright tests PASS (CI green)
- android: APK builds (17MB), 4/4 unit tests PASS (CI green: android workflow)
- emulator UI tests: run 47568193915 FAILED (test matching bugs); fixes pushed in
  commits "fix: robust UI tests" + "fix: UI tests use testTags and substring matching";
  LAST RUN 47572594286 was in_progress at cutoff — CHECK ITS RESULT FIRST on resume:
  GH_TOKEN=... gh run list --repo stev199/openride --limit 3
  If failed: gh run view <id> --repo stev199/openride --log-failed (grep FAILED/AssertionError)
  Known risk areas: OTP auto-fill timing (LoginScreen pendingOtp -> code),
  SearchScreen "Airport" row (results from /api/search), DriverScreen step buttons.

## Resume checklist
1. Check CI: GH_TOKEN=... gh run list --repo stev199/openride --limit 5
2. Local build: cd android && JAVA_HOME=~/jdk17 ANDROID_HOME=~/android-sdk ./gradlew assembleDebug --no-daemon
   (gradle.properties tuned for 4GB RAM: -Xmx1536m, workers.max=1)
3. Local backend: cd backend && node seed.js && (setsid nohup node src/server.js > /tmp/backend.log 2>&1 &)
4. Local tests: backend node --test test/api.test.js; admin node test/admin.test.mjs (needs backend+seed);
   android ./gradlew testDebugUnitTest (backend must run)
5. APK artifact: download/OpenRide-debug.apk + CI artifact openride-debug-apk

## Stack
- Android: Kotlin + Compose + osmdroid (OSM), minSdk 24, AGP 8.5.2, Gradle 8.7, JDK 17 (JDK 21 breaks AGP)
- Backend: Node 20 + Express + better-sqlite3, port 3000, dev mode returns OTP
- Admin: vanilla JS + Leaflet, served at /admin (admin/openride)
- CI: backend.yml (api+admin), android.yml (build+unit, APK artifact), android-ui.yml (API 30 x86_64 emulator)

## Key facts
- Demo rider +213555010101 (Amira, seeded history/wallet/places); voucher WELCOME (100pts) + DEMO1234 (500, used in seed note only — actually both unused in DB)
  NOTE: seed.js inserts both vouchers as unused; wallet top-up test uses WELCOME
- Emulator reaches host backend via 10.0.2.2:3000; unit tests use localhost:3000
- Dev helper: POST /api/dev/assign-ride {driver_user_phone, rider_phone} (non-production only)
- Ride sim: POST /api/rides/:id/tick advances accepted->arriving(after RIDE_SPEED_MS)->arrived->in_progress->completed
- Driver flow: signup -> online toggle -> GET /api/driver/requests -> accept -> /api/driver/status stepwise
- PDF design system: Manrope variable font (res/font/manrope.ttf), bg #F5F5F5, radii 32/20/18, Display 44/800 Title 26/800 Body 15/500 Caption 13/500
