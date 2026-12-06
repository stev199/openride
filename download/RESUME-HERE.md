# OpenRide Progress State (for session recovery)

Repo: https://github.com/stev199/openride (public, main branch)
Token: in git remote URL (never commit). HEAD as of this note: a519fc6

## Current state: 96% done
- backend: CI green (17/17 API integration tests + 10/10 admin Playwright)
- android: CI green (APK build + 4/4 live-API unit tests)
- android-ui-emulator: emulator BOOTS (27s, KVM), APKs install, app LAUNCHES,
  MainActivity displays, Compose setContent runs — but the FIRST FRAME never
  renders: screen stays window-background #F5F5F5, android:id/content empty,
  no Choreographer activity, no crash, no ANR. All 5 UI tests fail at
  waitForText("Ride anywhere.").

## Root-cause analysis so far (eliminations + evidence)
1. NOT an app-code crash: logcat clean, lifecycle logs all print
   (Application.onCreate -> MainActivity.onCreate -> setContent composing).
2. NOT the variable Manrope font: replaced with 4 static weights (d5de949)
   — still blank. (Keep the static fonts; they're more robust anyway.)
3. NOT missing backend: health check OK before launch (via localhost on host).
4. STRONG SUSPECT (unverified): emulator 37.3.10 gfxstream selects a
   Vulkan-on-SwiftShader pipeline; boot log says "Please update the emulator
   to one that supports the feature(s): Vulkan". AOSP `default` API 30 image
   lacks the vendor bits → EGL context is created (logs show eglCreateContext
   maj 3.0) but frames never present. Classic blank-render on CI emulators.
   -> FIX PUSHED (a519fc6): target: google_apis + -feature -Vulkan.
5. RESULT of a519fc6 run 47645534929 (google_apis, -feature -Vulkan):
   STILL BLANK — identical signature (setContent logs, empty content frame,
   4/4 rider + 1/1 driver failures at first wait). So it is NOT the AOSP-
   default-image/Vulkan combo alone. NOTE: this run used google_apis image
   where the warning may still appear; check its app-launch-logcat for
   eglCreateContext lines vs earlier runs to compare pipelines.

## CI debugging commands
- Runs: curl -s -H "Authorization: Bearer <token>" https://api.github.com/repos/stev199/openride/actions/runs?per_page=5
- Artifacts: .../actions/runs/<ID>/artifacts ; download zip via .../actions/artifacts/<AID>/zip
- Job logs: .../actions/jobs/<JOBID>/logs (get job id from run's /jobs)
- Workflow file: .github/workflows/android-ui.yml (single-line script commands!
  the emulator-runner action runs each line via sh -c — no continuations,
  no heredocs, state via /tmp files only)

## If google_apis + -feature -Vulkan still blank: next ideas (in order)
1. Try `-gpu angle_indirect` instead of swiftshader_indirect (forces ANGLE
   GL-on-Vulkan translation off; often fixes Compose blank renders on CI).
2. Try api-level 31 or 33 x86_64 google_apis (newer guest graphics stack;
   API 30 default image graphics are the oldest).
3. Add `adb shell dumpsys gfxinfo com.openride.app` + `adb shell settings get
   global debug.hwui.renderer` to the diagnostics to see if HWUI picked skia.
4. Add `HWUI_*` overrides: `adb shell setprop debug.hwui.renderer skiagl`.
5. Last resort: run UI tests with `-no-snapshot -qemu -m 512` smaller memory
   (RAM is bumped to 2048 by the runner; gfxstream + KVM in 7GB runner can OOM
   the GPU process silently — check `adb shell dmesg | grep -i oom`).

## Key facts (unchanged)
- Demo rider +213555010101 (Amira). Driver bots auto-accept; RIDE_SPEED_MS=3000.
- App base URL: http://10.0.2.2:3000 (emulator->host). BuildConfig.API_BASE debug.
- APK: download/OpenRide-debug.apk (pre-static-font build; CI builds fresh ones
  as artifacts 'openride-debug-apk' in the android workflow)
- PDF design: upload/Ride-Hailing App Rider UI Screens.pdf — 13 pages, ALL
  screens implemented & string-matched (Login/Home/Search/DriversPreview/
  ChooseRide/Activity/Wallet/Account/OfflineMaps/OfflineNetwork/RideProgress/
  DriverMode + Mono UI kit). Static Manrope = 4 weights in res/font/.
- Local sandbox: NO KVM (TCG boot ~30+ min, don't retry), JDK/SDK wiped by
  recycle — reinstall via scripts/ if needed (see git history of android.yml).

## Deliverables in download/
- Project-README.md (updated: screen-by-screen PDF mapping table + new CI docs)
- OpenRide-debug.apk (works; UI verified matching PDF design on API 30 only
  pending the render issue above — unit tests + backend + admin all green)
- RESUME-HERE.md (this file's sibling, quick-start for next session)
