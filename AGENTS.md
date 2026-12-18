# AGENTS.md: Lemuroid for Android Automotive OS

Instructions for every coding agent working in this repository (Claude, Gemini, or anything else) and
for the owner. `CLAUDE.md` and `GEMINI.md` only import this file. **Edit this file, not those.**

## What this is

- A fork of [Lemuroid](https://github.com/Swordfish90/Lemuroid) (GPL-3.0), the open-source retro game emulator. It adds a **car build**: a parked-only game app for Android Automotive OS (AAOS).
- **Owner:** Justin (`wasidremin`).
- **Repository:** `wasidremin/lemuroid_AAOS`. **Working branch:** `aaos`.
- **Target car:** Justin's Chevrolet Equinox EV, GM VCU head unit, AAOS 14. Then other GM cars with Google built-in, then any AAOS car.
- **The car has no adb.** Apps reach it only through the Google Play internal track. Anything you need to learn from the car must be reported by the app itself (see the Car diagnostics screen).
- **The phone, tablet and TV build must stay exactly upstream Lemuroid.** All car behaviour lives in the car build.

## Start here, every session

1. `git pull` on `aaos`.
2. Read [docs/car/TASKS.md](docs/car/TASKS.md): what is open, who owns what, what was verified where.
3. Read [docs/car/PLAN.md](docs/car/PLAN.md) for the why. Section 1 holds the platform facts; do not re-derive them.
4. **Claim a task in TASKS.md** (owner and state) before you change code. Don't start on a task someone else owns. If you need it changed, write a note in its row and tell the owner.
5. End of session: update the task row and add one line to the TASKS.md log, saying what changed, what was verified (and where), and what is next.

Two agents share this branch. Small, focused commits, one task per commit where possible. Pull before you push. Never force-push `aaos`.

## Where things are

| Path | What |
|---|---|
| `lemuroid-app/src/car/` | **Car-only** code, manifest and resources. Merged on top of `src/main` for every `*Car*` variant |
| `lemuroid-app/src/car/java/com/swordfish/lemuroid/app/platform/PlatformHooks.kt` | The car build's hooks: the only entry points from shared code into car code |
| `lemuroid-app/src/phone/java/.../app/platform/PlatformHooks.kt` | The phone build's no-op twin. **Same public signatures**, checked by `tools/car/check_car.sh` |
| `lemuroid-app/src/car/java/com/swordfish/lemuroid/car/` | `CarSystems` (launch systems), `audio/` (audio focus), `fit/` (screen fit), `diag/` (diagnostics and the app-wide `CarEventLog`), `tools/` (Car tools screen) |
| `lemuroid-app/src/testCar/` | JVM unit tests for the car build's pure decisions. `car/shared/` holds tests that need the shared modules: Gradle only, `check_car.sh` skips them |
| `lemuroid-app/src/main/java/.../app/platform/GameAudioControl.kt` | The one shared interface the hooks need |
| `tools/car/check_car.sh` | Compiles car code and runs its tests without a full Android build |
| `tools/car/play_upload.py` | Uploads the car AAB to Play's Automotive internal track (standard library and `openssl` only) |
| `docs/car/` | `PLAN.md` (what and why), `TASKS.md` (board and log), `NOTICE.md` (outside code and facts) |
| `CAR.md` | Short human guide: build, run on the emulator, what to test |

### Shared code the car build touches (keep this list exact)

These are the only edits outside `src/car`, `src/phone`, `src/testCar` and docs. Each one is a no-op for the phone build. Keep upstream diffs this small, so upstream Lemuroid can still be merged in.

| File | Change | Why |
|---|---|---|
| `lemuroid-app/build.gradle.kts` | `platform` flavor dimension (`phone` default, `car`); car `applicationId`; `carExcludedCores` packaging excludes; car `minSdk` 29; car versionCode = upstream × 1000 + `carBuild`; car release signed with `secrets/upload-key.properties` when present; JUnit for tests | Car variant, own Play listing, smaller APK, own upload key |
| `baselineprofile/build.gradle.kts` | Matching `platform` flavors | Variant matching |
| `build.gradle.kts` (root) | `missingDimensionStrategy("platform", "phone")` for dynamic-feature modules | The cores submodule doesn't know the new dimension |
| `.github/workflows/publish.yml` | Builds `assembleFreeDynamicPhone` | Keeps the upstream release the phone APK |
| `LemuroidApplication.kt` | Calls `PlatformHooks.onApplicationCreate` first | System list and screen fit set up before anything else |
| `BaseGameActivity.kt` | `onResume`/`onStop` call the hooks; `gameAudioControl` | Audio focus |
| `SettingsScreen.kt` (mobile, general) | `CarSettings()` entry, shown only when `carToolsIntent` is non-null | Reach the Car tools |
| `res/values/car_settings_strings.xml` (main) | Three strings for that entry | Both builds compile the settings screen |
| `GameSystem.kt` (retrograde-app-shared) | `restrictTo`, `isEnabled`, filtered `all()`; `findById` still sees every system | Launch systems only |
| `LibretroDBMetadataProvider.kt` | Drops scan results for systems the build doesn't offer | A CRC match can name a disabled system |
| `MainActivity.kt` (mobile) | Help text lists `GameSystem.all()` folders | Shows only the offered systems |
| `CoresSelection.kt` (retrograde-app-shared) | `getSelectedCores()` emits an empty list when no system has a core choice | `combine()` over no flows never emits; the car's Home stayed blank (emulator, 2026-12-18) |

To add a new hook: add the function to **both** `PlatformHooks` files with identical signatures, call it from shared code, and add the file to the table above.

## Build and test

- **Variant for the car:** `freeBundleCarDebug` (debug) / `freeBundleCarRelease`.
  - `free`: no Google Play services dependencies.
  - `bundle`: cores packed into the APK. The car can't download them.
  - Other car variants may build, but aren't supported.
- **The cores live in a git submodule.** Clone with `--recursive` or run `git submodule update --init`.

```sh
./gradlew :lemuroid-app:assembleFreeBundleCarDebug          # car APK
./gradlew :lemuroid-app:testFreeBundleCarDebugUnitTest      # car unit tests (src/testCar)
./gradlew :lemuroid-app:assembleFreeBundlePhoneDebug        # prove the phone build still builds
./gradlew ktlintCheck                                        # upstream style (CI runs it)
tools/car/check_car.sh                                       # no-SDK fallback: compile car code + run its tests
```

- **No Android SDK** (some agent sandboxes): run `tools/car/check_car.sh` with `ANDROID_JAR` pointing at any API 34+ `android.jar`. It cannot check shared code, Compose or resources. Say so in the log and mark the task `compiled (stubs)`, never `built`.
- **Emulator:** Android Studio ▸ Device Manager ▸ Automotive. Test landscape 1408p, portrait, and an Equinox-like profile (2914×1134 with synthetic top and right cutouts). Simulate driving under Extended controls ▸ Car data (gear, speed).
- **The car:** an AAB uploaded to the Play internal track (owner only, C10).
- **Release AAB:** `./gradlew :lemuroid-app:bundleFreeBundleCarRelease` → `lemuroid-app/build/outputs/bundle/freeBundleCarRelease/`. Signed with the car upload key in `secrets/` (git-ignored, on the owner's ThinkPad only; created 2026-12-18, SHA-256 `17:73:C1:49:…:EC:9A`). Without it the build falls back to upstream's missing `release.jks` and fails.
- **Uploading to Play:** `PLAY_SERVICE_ACCOUNT=~/Code/ocbm/play-service-account.json tools/car/play_upload.py` uploads the release AAB to `automotive:internal` and commits it. The owner allowed agents to upload to the internal track (2026-12-18); any other track or a production release still needs his say-so.
- **Car version codes:** upstream's `versionCode` × 1000 + `carBuild` (in `lemuroid-app/build.gradle.kts`). Raise `carBuild` before every Play upload, even one Play refuses (a refused upload still uses its code); reset it to 1 when upstream's code changes. Log each upload's code in TASKS.md.

## Rules

### Car and safety
- **Parked only.** Never add `distractionOptimized` to any activity. Never build UI meant for use while driving.
- Audio must stop when driving starts and must not resume while moving. Today: the system's drive block pauses the activity, LibretroDroid pauses on `ON_PAUSE`, and `CarAudioFocus` releases focus.
- Relaunching must restore the game. Auto-save is on by default; don't turn it off for the car.
- **No ROMs or BIOS files in the repo or the APK**, ever.

### Code
- **Decide in pure functions; do I/O at the edge.** Any rule (a layout rectangle, a policy, a parse, a format) goes in a pure function marked `Pure:` in its doc comment, with a JVM test in `src/testCar`. Activities, views, sockets and files call it. `GlassOutline`, `ScreenFit`, `AudioFocusPolicy` and `DiagnosticsFormat` are the pattern.
- **Every behaviour change comes with its test,** and every bug fix with the test that would have caught it. Name tests as the rule they check (`aWindowAlreadyOnTheGlassIsNotPadded`).
- **Comments say why, with evidence and a date.** For example: "measured on the 2026-10-18 drive", "owner, 2026-12-18". Don't narrate the next line, and don't leave comments describing old code.
- **Keep the system list in step:** `CarSystems.ENABLED` (car code) and `carExcludedCores` (`lemuroid-app/build.gradle.kts`). Enlarging the list is the owner's decision.
- **Style:** upstream ktlint config (`.editorconfig`, 120 columns, trailing commas). Car tool screens use plain framework views (no Compose, no DI) so `check_car.sh` can compile them without the SDK.
- **minSdk:** 23 for the phone build, 29 for the car flavor (Play's automatic protection refused 23, 2026-12-18). Car-only code may assume API 29; shared code still runs on 23, so guard newer APIs there with `Build.VERSION.SDK_INT` checks.
- **No new dependencies or permissions** without asking the owner.

### Privacy (reports leave the car)
- Diagnostics and logs carry numbers and device classes. No MAC addresses, serial numbers, coordinates, or names of people or phones.
- A Bluetooth name may be logged only for a peripheral (controller, keyboard). `DiagnosticsFormat.mayNameBluetooth` decides.

### Licences
- This repo is **GPL-3.0**. Code may come only from GPL-3.0-compatible sources (GPL-3.0, Unlicense, MIT, Apache-2.0, BSD). Credit it in the file header and in [docs/car/NOTICE.md](docs/car/NOTICE.md).
- `wasidremin/ocbm_equinoxev` is Unlicense (same author). Porting from it is fine; it is the source of much of the GM knowledge.
- The reverse does not hold: never copy code **from** this repo into an Unlicense repo.

### Git and outside actions
- Push only to `origin` = `wasidremin/lemuroid_AAOS`. Never push to or open PRs against `Swordfish90/Lemuroid`.
- Commit messages: a short summary line naming the task (`C14: car touch pad defaults`). Agents end the message with a trailer, `Agent: Claude` or `Agent: Gemini`, so `git log` shows who did what.
- To take upstream changes: `git remote add upstream https://github.com/Swordfish90/Lemuroid`, merge `upstream/master` into `master`, then into `aaos`. Re-check the shared-code table afterwards.
- **Ask the owner before:** publishing to Play (internal-track uploads of car builds are allowed, 2026-12-18), changing the app ID or signing, adding permissions or dependencies, changing the launch systems, deleting anything on his server.
- Never commit signing keys, `play-service-account.json`, `.env` files or uploaded car reports.

## GM AAOS facts (from ocbm_equinoxev; don't re-derive)

| Fact | Source in `wasidremin/ocbm_equinoxev` |
|---|---|
| Two GM platforms: gminfo3.7 (AAOS 12L, ICE trucks) and VCU (AAOS 14, all EVs including the Equinox) | `docs/host/02_GM_AAOS_FIELD_REFERENCE.md` §2 |
| Equinox 17.7" panel: window 2914×1134; cutouts `Rect(0,0-2629,167)` (sloped top) and `Rect(2629,0-2932,1134)` (right cut away); usable glass about 2629×967 at (0,167); a DEFAULT-cutout window is exactly that | `docs/host/01_ANDROID_AND_AAOS.md` (2026-10-03, 2026-10-18) |
| VCU USB: Microchip USB24915P bridge. Plain vendor gadgets get "USB device not supported" and never reach `UsbManager`; accessory + mass-storage composites do. GM can tighten this over the air. USB **HID** (controllers) is untested | `02_GM_AAOS_FIELD_REFERENCE.md` §2–§3 |
| Wheel: the favourite switch sends `KEYCODE_F7` to the focused window, then skip-next to the media session. The phone toggle never reaches a Play app. The voice button reaches an app only as the selected assistant | `01_ANDROID_AND_AAOS.md`, "steering-wheel call key" |
| The car Files app (`com.android.car.documentsui`) is installed but hidden; it shows USB drives | `host/gm_ccpa/.../FilesApp.kt` |
| The driver display is display 2, 2000×810, open to ordinary apps. **Don't put games there** | `01_ANDROID_AND_AAOS.md` |
| Car apps ship through `automotive:internal`. Version codes only go up | `host/gm_ccpa/docs/14_LESSONS_LEARNED.md` §6 |
| Controllers: Google's AAOS Bluetooth docs list HFP, PBAP, MAP, A2DP and AVRCP only. Whether GM enables HID host is unknown. **Phase 0 (C11) answers it** | `docs/car/PLAN.md` §1.1 |
