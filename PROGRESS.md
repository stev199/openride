# OpenRide Progress State (for session recovery)

Repo: https://github.com/stev199/openride (public, main branch)
Token: in /home/z/.config/gh/hosts.yml + git remote URL (never commit)

## Current state: 95% done
- backend: 17/17 API integration tests PASS (CI green)
- admin: 10/10 Playwright tests PASS (CI green)
- android: APK builds (17MB), 4/4 unit tests PASS (CI green)
- emulator UI tests: emulator now BOOTS on CI (ubuntu-24.04 + KVM fix), 5/5 tests RUN,
  but all fail at first waitForText("Ride anywhere.") — the app's login UI never appears
  (screenshot after tests shows launcher). App possibly crashes at startup on API 30.

## NEXT STEP (when resuming)
1. Check the LATEST CI run diagnostics — the newest workflow now installs + launches the app
   BEFORE running tests and uploads /tmp/app-launch.png + /tmp/app-launch-logcat.txt:
   GH_TOKEN=<token> gh run list --repo stev199/openride --limit 3
   Then download the "emulator-diagnostics" artifact:
   curl -sL -H "Authorization: Bearer <token>" https://api.github.com/repos/stev199/openride/actions/artifacts/<ID>/zip
   The logcat will show the crash (FATAL EXCEPTION) if the app dies at startup.
2. Likely suspects for a startup crash on API 30 (confirm from logcat):
   - Manrope VARIABLE font (res/font/manrope.ttf, wght 200-800): if logcat shows
     FontListParser/Typeface crash, replace with static weights (download Manrope-Regular/
     Bold/ExtraBold static TTFs from the google/fonts repo, adjust Theme.kt FontFamily)
   - Theme parent="android:Theme.Material.Light.NoActionBar" (fine on 30)
   - osmdroid Configuration in Application.onCreate (should be fine)
3. Local emulator: WORKS but TCG (no /dev/kvm in sandbox) is far too slow to fully boot
   (~30+ min on 2 cores). AVD "test30" exists with small 1.5GB qcow2 userdata
   (disk.dataPartition.path=userdata-qcow2.img trick). Do NOT retry local boot — debug via CI.

## CI debugging commands
- List runs: GH_TOKEN=<token> gh run list --repo stev199/openride --limit 5
- Artifacts: GH_TOKEN=<token> gh api repos/stev199/openride/actions/runs/<RUN_ID>/artifacts
- Download: curl -sL -H "Authorization: Bearer <token>" .../actions/artifacts/<ID>/zip
- Job logs: JOB=$(gh run view <RUN_ID> --repo stev199/openride --json jobs --jq '.jobs[0].databaseId');
  curl -sL -H "Authorization: Bearer <token>" https://api.github.com/repos/stev199/openride/actions/jobs/$JOB/logs

## Local environment
- JDK 17: ~/jdk17 (AGP 8.5 breaks on JDK 21: core-for-system-modules.jar)
- Android SDK: ~/android-sdk (platform 34, build-tools 34.0.0, emulator, API-30 image)
- Build: cd android && JAVA_HOME=~/jdk17 ANDROID_HOME=~/android-sdk ./gradlew assembleDebug --no-daemon
  (gradle.properties: -Xmx1536m, workers.max=1 — 4GB RAM box; daemon OOM otherwise)
- Backend: cd backend && node seed.js && (setsid nohup node src/server.js > /tmp/backend.log 2>&1 &)
- Verification scripts: scripts/verify-rider-flow.sh and verify-driver-flow.sh (both PASS vs live API)
- Disk is tight (~2.5GB free): cleaned ~/.gradle/caches/transforms-4, wrapper, ms-playwright

## Key facts
- Demo rider +213555010101 (Amira). Vouchers: WELCOME (100), DEMO1234 (500)
- Emulator reaches host via 10.0.2.2:3000; unit tests use localhost:3000
- Dev helper: POST /api/dev/assign-ride {driver_user_phone, rider_phone}
- Ride sim: POST /api/rides/:id/tick; RIDE_SPEED_MS=3000 (accepted->arriving window)
- UI tests: app/src/androidTest/java/com/openride/app/{RiderFlowUiTest,DriverFlowUiTest}.kt
  (waitForTextExists helper = existence check, tolerant of off-screen nodes)
- APK: download/OpenRide-debug.apk (also CI artifact openride-debug-apk)
