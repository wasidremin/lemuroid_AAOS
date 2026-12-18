# Car build task board

The one place that says who is doing what. **Claim a task before you start it:** set its owner and change its state to `in progress` in the same commit as your first change. When you finish, set the state and fill in **Verified**. Then add a line to the log at the bottom.

**States:** `open` · `in progress` · `done` · `blocked` (say on what) · `on hold` (owner's call)

**Owners:** `Justin` · `Claude` · `Gemini` · `—` (unclaimed)

**Verified** says where the work was proven, from weakest to strongest:
- `none`
- `compiled (stubs)`: kotlinc against android.jar via `tools/car/check_car.sh`
- `unit`: JVM tests
- `built`: Gradle `assembleFreeBundleCarDebug`
- `emulator`: AAOS emulator
- `car`: the Equinox, through the Play internal track

Never write a stronger level than what actually ran.

The plan behind these tasks: [PLAN.md](PLAN.md). The rules for working here: [AGENTS.md](../../AGENTS.md).

## Tasks

| ID | Task | State | Owner | Verified | Notes |
|---|---|---|---|---|---|
| C1 | `car` flavor: automotive-only manifest, `appCategory=game`, no `distractionOptimized` | done | Claude | none | Manifest XML parsed. First Gradle build is C8 |
| C2 | App ID `wasidremin.lemuroid.car`, name "Lemuroid Car" | done | Claude | none | `car` flavor in `lemuroid-app/build.gradle.kts`; label in `src/car/AndroidManifest.xml` |
| C3 | Launch systems only (NES, SNES, GB/GBC, GBA, Genesis): library filter and core exclusion | done | Claude | unit (logic) | `CarSystems.ENABLED` ↔ `carExcludedCores` must match. `GameSystem.restrictTo` logic tested on the JVM; APK packaging not yet built |
| C4 | `PlatformHooks` (phone no-op / car) and call sites | done | Claude | compiled (stubs) | Twins' signatures checked equal. The call sites in `LemuroidApplication`, `BaseGameActivity` and `SettingsScreen` were reviewed, not compiled |
| C5 | Car diagnostics screen (Phase 0) with upload to the cloudbridge log server | done | Claude | compiled (stubs) | Settings ▸ Car ▸ Car tools ▸ Car diagnostics. Uploads `{device:"lemuroid-car"}` to `POST {base}/logs` |
| C6 | Screen fit: glass-outline editor and content padding | done | Claude | unit (math), compiled (stubs) | `ScreenFitInstaller` pads `android.R.id.content`. Calibration padding no longer stacks with an edge-to-edge screen's own bar padding (emulator, 2026-12-18). With real cutouts: untested |
| C7 | Audio focus (`USAGE_GAME`) from resume to stop, mute on loss, restore the user's choice | done | Claude | unit (policy), compiled (stubs) | Held through pause because the in-game menu is translucent. Focus is asked as `USAGE_GAME`, but LibretroDroid's stream plays as `USAGE_MEDIA` (AAudio), seen on the emulator. AAOS puts both in the MUSIC context. Not yet heard on a car |
| C8 | **First real build:** `./gradlew :lemuroid-app:assembleFreeBundleCarDebug testFreeBundleCarDebugUnitTest`, then `assembleFreeBundlePhoneDebug` to prove the phone build is unchanged | done | Claude | built, unit | Car APK 48 MB: `wasidremin.lemuroid.car`, automotive required, only the five launch cores. Phone APK unchanged: `com.swordfish.lemuroid`, all 20 cores. ktlint passes for `car`, `phone`, `testCar`; upstream's own `main` files fail ktlint (about 45 files, left alone to keep the upstream diff small). The car manifest still carries upstream's TV `leanback-launchable-activity` and the `RECORD_AUDIO` and EPG permissions: see C20 |
| C9 | Run the app on the AAOS 14 emulator, landscape 1408p and a 2914×1134 profile with synthetic top and right cutouts; walk the diagnostics, screen fit, a game, the drive block | done | Claude | emulator | AAOS 14 (`android-34-ext9` automotive x86_64), 1408×792 and 2914×1134. Diagnostics, game audio test, Screen fit save and Automatic, an NES game, drive block (gear D, 20 km/h: blocked, stream stopped; back in Park: resumes **running**), day/night switch mid-game. Fixed three bugs (see log). **Not covered:** synthetic cutouts (this image registers the cutout overlay for user 0 only, and it lands on the cluster display, not the driver's screen); Upload's success path (no test HTTPS receiver; the cleartext refusal and local copy work) |
| C10 | Play Console: new app `wasidremin.lemuroid.car`, AAOS form factor, internal track. Upload the first AAB | done | Justin | car | 252001 installed on the Equinox through the Automotive internal track (2026-12-18). Later uploads: `tools/car/play_upload.py` with the Play service account (owner allowed agents to upload to the internal track, 2026-12-18) |
| C11 | **Phase 0 on the car:** pair a BT pad, plug in a USB pad, try a USB stick in the folder picker, test audio with the radio on, shift out of Park, then Upload | in progress | Justin | car (partial) | First report 2026-12-18 13:53 (252001) only held the screen's open moment. Confirmed: screen 2914×1134, cutouts 167 top / 285 right, metrics 2629×967 @1.25; Android is a QNX guest (`QVM virtio-input`); UsbManager sees only GM's Microchip hub (`0424:4911/4915/49a0`); BT on, nothing bonded (owner keeps his phone unpaired for ocbm CarPlay). Owner: USB stick works in the picker; GM's Bluetooth settings only pair phones. 252002 reports (16:07, 16:31): **HID host profile available**; a SteelSeries Stratus Duo is found as peripheral/gamepad, links up, stays at bonding ~35 s and falls back to none, so never an input device. The "APK" volume and `1314:2d00/2d06` are the ocbm adapter's own disk, not a USB stick; no USB controller or stick reached Android in that session. Next: 252003 logs the unbond reason and the pairing method |
| C22 | App-wide car event log (input, USB, storage, every activity's lifecycle, all processes) and diagnostics **Find controllers** (scan, pair, HID host profile check) | done | Claude | unit, built | `car/diag/CarEventLog.kt`; adds `BLUETOOTH_SCAN` (neverForLocation, owner approved 2026-12-18). Shipped in 252002 |
| C12 | Read the Phase 0 report; decide the controller path (real pads / phone controller / touch) and update PLAN.md §3 | open | — | — | Needs C11 |
| C13 | Library UI for short wide screens: `NavigationRail` in place of the bottom bar, slimmer top bar, larger tiles | open | — | — | Car build only (through a hook) unless the owner says otherwise. Use the real density from C11 |
| C14 | Touch pad defaults for the car: larger, inside the safe area, menu button clear of cutouts | open | — | — | `TouchControllerSettingsManager` defaults. Emulator at 2914×1134 without cutouts or calibration: right pad and menu button at x≈2870, on the Equinox's cut-away glass (past 2629) |
| C15 | Integer-scale option for the game picture | open | — | — | |
| C16 | Take audio focus only when the game's own audio is on, so a muted game doesn't stop the driver's music | open | — | — | `CarAudioFocus.acquire` |
| C17 | Wheel favourite switch (`KEYCODE_F7`) as quick-save inside a game | open | — | — | Optional. F7 also skips the media session (ocbm finding) |
| C18 | Phone as controller (HTTP + WebSocket, QR code) | on hold | — | — | Owner, 2026-12-18 |
| C19 | Wi-Fi "Add games" upload page | on hold | — | — | Shares the server with C18 |
| C20 | Before production: keep or drop `BLUETOOTH_CONNECT` and `BLUETOOTH_SCAN` (diagnostics only); own icon; AAOS screenshots; privacy policy | open | Justin | — | Ask the owner. Also: the car manifest still has upstream's TV `leanback-launchable-activity`, `RECORD_AUDIO` and the TV EPG permissions (seen in `aapt2 dump badging`, 2026-12-18) |
| C21 | Frame-rate log during play (car build), for the PS1, N64 and PSP decision | open | — | — | Add to the diagnostics report |

## Log

Newest last. One line per session: date, who, what changed, what was verified, what is next.

- 2026-12-18 · Claude: car flavor, app ID, launch systems, PlatformHooks, audio focus, diagnostics, screen fit, `tools/car/check_car.sh`, AGENTS.md. Verified: car code compiles against android-35 `android.jar` with stubs; 25 JVM tests pass; GameSystem restriction logic tested. Not built with Gradle (no Android SDK in Claude's sandbox). Next: C8 on a machine with the SDK.
- 2026-12-18 · Claude: C8. First Gradle build on the owner's ThinkPad (SDK 35, JDK 17). Car and phone debug APKs build, 25 car JVM tests pass, ktlint style fixes in `OutlineEditorView`, `ScreenFitActivity` and `MainActivity`'s import order. Verified: built, unit. Next: C9 on the local AAOS 14 emulator image (`android-34-ext9` automotive x86_64).
- 2026-12-18 · Claude: C9 on the local AAOS 14 emulator. Fixed: (1) Screen fit crashed on open (`insetsController` before `setContentView`); (2) a calibration padded the library twice, glass margin plus Compose's own status-bar padding (new pure `ScreenFit.insetsOverContent` / `minusSelfInset`, 4 tests); (3) Home stayed blank and no game could start: `CoresSelection.getSelectedCores()` combined zero flows because no car system has a core choice, so Home never got the notification-permission card (fix in shared `CoresSelection.kt`, test in `testCar/.../car/shared/`, which `check_car.sh` skips). Also seen: an upstream crash ("Game is not loaded") when a resource overlay is toggled mid-game, which a car shouldn't do. Verified: emulator, 31 JVM tests. Next: C10 (owner, first AAB to the internal track), then C11 on the car.
- 2026-12-18 · Claude: C10 prep. New upload key for the car app (`secrets/`, git-ignored), car release variants signed with it, `secrets/` added to `.gitignore`. Built `bundleFreeBundleCarRelease`; the minified APK runs Car tools and a game on the AAOS 14 emulator. Verified: built, emulator. Next: owner creates the Play app and uploads the AAB.
- 2026-12-18 · Claude: C10. Play refused the first AAB ("automatic protection requires minSdk 24+"); car flavor now `minSdk = 29` (AAOS's floor), phone stays 23. AAB rebuilt and signed with the car upload key. Verified: built (merged manifests: car 29, phone 23). Next: owner uploads again.
- 2026-12-18 · Claude: C10. Play consumed versionCode 252 on the phone track's refused upload; the car now uses upstream × 1000 + `carBuild` (first: **252001**). Bundle goes on the Android Automotive OS internal track, not the phone one. Used codes: 252. Next: owner uploads 252001 to the Automotive track.
- 2026-12-18 · Claude: C11 first report read (only the screen's open moment: see the C11 row). C22: app-wide `CarEventLog` (all processes, survives leaving the screen) and Find controllers (scan, pair, HID host profile check), `BLUETOOTH_SCAN` added (owner approved). `tools/car/play_upload.py` for internal-track uploads. Verified: unit (35 Gradle car tests, `check_car.sh` 33), built (bundle 252002, minSdk 29, car upload key). Not run on the emulator. Play refused the service account for this app (403) while it works for `wasidremin.gmccpa`: 252002 not uploaded yet. Used codes: 252, 252001. Next: owner grants the service account Lemuroid Car, then upload 252002; on the car, Find controllers + a USB pad, then Upload.
- 2026-12-18 · Claude: uploaded **252002** to `automotive:internal` with `tools/car/play_upload.py` (service account access granted by the owner; edit committed, status completed). Used codes: 252, 252001, 252002. Next: owner runs Find controllers and a USB pad on the car, then Upload.
- 2026-12-18 · Claude: read the 252002 reports (C11 row). 252003: logs the pairing request's method and the unbond reason, PIN 0000 for a legacy PIN request on the tapped device, one DISCOVERY_FINISHED per scan. Verified: unit (Gradle car tests, `check_car.sh` 34), built. Uploaded **252003** to `automotive:internal`. Used codes: 252, 252001, 252002, 252003. Next: owner pairs the Stratus Duo again, says whether a pairing popup appeared, uploads.
