# Lemuroid for Android Automotive OS: full plan

Target: Justin's Chevrolet Equinox EV (GM VCU head unit, AAOS 14) first. Then any GM car with Google built-in, then any AAOS car.
Written 2026-12-18. Facts come from `wasidremin/ocbm_equinoxev` (cited by path), Google's docs and GM's announcements (links at the end).

This file says **what** and **why**. Who is doing what, the state of each task and where it was verified are in [TASKS.md](TASKS.md). How to work in this repo is in [AGENTS.md](../../AGENTS.md).

---

## 1. What we know

### 1.1 Controllers: the biggest unknown

Nobody has published whether a GM VCU car accepts a game controller, over Bluetooth or USB.

- **Bluetooth.** Google's AAOS Bluetooth documentation covers five car profiles: calls (HFP), contacts (PBAP), messages (MAP), audio (A2DP) and media remote (AVRCP). Controllers use the HID host profile, which isn't on that list. So each car maker decides whether to turn it on, and GM hasn't said. One hint: EV Play Max, a GM add-on box, sells pairing controllers to its own Bluetooth. That's an inference, not proof.
- **USB.** On the VCU platform, the USB port sits behind a Microchip USB24915P bridge. GM shows "USB device not supported" for anything it doesn't admit (`docs/host/02_GM_AAOS_FIELD_REFERENCE.md` §2):
  - A plain vendor gadget never showed up in `UsbManager`.
  - An accessory + mass-storage composite did show up.
  - The upstream adapter developer warned that GM can block unknown devices with an over-the-air update.
  - A USB controller is a HID device, which the kernel claims, not `UsbManager`. Whether GM lets HID through is untested.
- **What the car does deliver** (`docs/host/01_ANDROID_AND_AAOS.md`, "steering-wheel call key"):
  - The favourite switch sends `KEYCODE_F7` to the focused window, then skip-next to the media session.
  - The voice button reaches an app only if it holds the assistant role.
  - The phone toggle never reaches a Play app.
- **Lemuroid already handles controllers well.** It hides the touch pad as soon as an enabled gamepad is present (`GameViewModelTouchControls.isTouchControllerVisible`), and it has per-device button binding.

**Consequence:** test this on the car before building anything that depends on it (Phase 0). Plan a fallback that doesn't need GM's Bluetooth or USB policy: your phone as the controller over Wi-Fi. VW does this with AirConsole.

### 1.2 GM platform facts that shape the app (from ocbm_equinoxev)

| Fact | Source | What it means here |
|---|---|---|
| The car has no adb. Apps arrive only through Play. You already use the `automotive:internal` track. | `CLAUDE.md`, `docs/host/01_ANDROID_AND_AAOS.md` | Every car test is a Play internal-track build. The diagnostics have to live inside the app. |
| 17.7" panel: window 2914×1134. Cutouts are `Rect(0,0-2629,167)` (sloped top) and `Rect(2629,0-2932,1134)` (right side cut away). Usable glass is about 2629×967 at (0,167). | `docs/host/01_ANDROID_AND_AAOS.md`, "non-rectangular panel fitment" (2026-10-18 drive) | Anything right-aligned to the window edge lands on missing glass. The right touch pad and menu buttons are at risk. |
| `layoutInDisplayCutoutMode` must be set before the first measurement. A GM status bar can reappear for a moment. | same, "reclaim the former GM status-bar region" | Lemuroid still uses the deprecated `systemUiVisibility` flags and never sets a cutout mode. |
| 8-point glass-outline calibration: the driver drags dots onto the visible edge, and `GlassOutline.maxRect()` finds the largest usable rectangle. Pure Kotlin, unit tested, stored as per-mille. | `host/gm_ccpa/.../GlassOutline.kt`, `OutlineView.kt`, `ScribbleActivity.kt`, `DisplayGeometry.kt` | Port it. It's Unlicense code, so it can go into a GPL app (credit it in the file header). |
| Car Files app (`com.android.car.documentsui`) is installed but hidden. It shows USB drives in its side list. | `host/gm_ccpa/.../FilesApp.kt` | ROMs from a USB stick may work through Lemuroid's existing folder picker. Still unproven on the car. |
| Driver display: display 2, 2000×810, open to ordinary apps. | `docs/host/01_ANDROID_AND_AAOS.md` | Don't put games there. It would invite a distraction rejection. |
| GM's audio routing (gminfo3.7 reference) sends `USAGE_GAME` to the media bus. Apps have no control over routing. | `carlink_native/documents/reference/gminfo/third_party_access.md` | Request audio focus so the game doesn't play on top of the radio. This mapping is from gminfo3.7, not verified on the VCU. |
| LibretroDroid's game stream plays as `USAGE_MEDIA` (AAudio), not `USAGE_GAME`. AAOS puts both usages in its MUSIC context, so a `USAGE_GAME` focus request still covers it. | AAOS 14 emulator, `dumpsys audio`, 2026-12-18 | Routing and focus behave as media. Check on the car (C11). |
| An upload receiver on your server already takes logs from the car. | `CLAUDE.md`, "On this server" | Reuse it for Phase 0 probe reports. Logs carry numbers only: no MAC addresses. |
| On the Equinox, Android runs as a guest under QNX: its touchscreen and keys are `QVM virtio-input` devices. `UsbManager` lists only GM's Microchip hub chips (`0424:4911`, `4915`, `49a0`). A USB stick still works in the folder picker (owner). | Car diagnostics report 2026-12-18 (252001), owner | Hardware access is decided outside Android. Expect USB controllers to be filtered; test them with 252002's always-on log. |
| GM's Bluetooth settings offer to pair a phone only. Android's HID host profile is present, but GM shows a pairing prompt only for passkey confirmation (phones); a controller's consent request gets no prompt and fails after 30 s, and no system pairing screen is open to apps. | Owner; car reports 252002–252004, 2026-12-18 | Bluetooth pads (Stratus Duo tested) can't pair from a Play app on the Equinox. Try USB pads and receivers. |
| A USB drive reaches Android, mounts, and the folder picker reads it. | Car report 252004, 2026-12-18 (`0781:558c`) | Games go in from a USB stick (Phase 4). |
| The ocbm adapter can't pose as a USB controller: its gadget functions are compiled into its kernel (accessory, adb, mtp, mass_storage, ncm, iap2), no HID. | `wasidremin/ocbm_equinoxev` `docs/carplay/00_ARCHITECTURE.md` | A dongle route would have to relay input through the ocbm app over its USB link, sharing the CarPlay Bluetooth radio. Last resort only. |

### 1.3 Google's and GM's rules for car games

- The games category for AAOS with Google built-in went to general availability on 2026-09-21. Open testing and production tracks are open, and the internal track skips review.
- **Parked only.** No `distractionOptimized`. Audio must stop when driving starts and must not resume while moving. Relaunching must restore state.
- **Quality checklist items that apply to us:**
  - EP-2: restore state on relaunch.
  - EP-3: responsive, no stutter.
  - DO-1: works on screens with a fixed orientation.
  - CP-1: works on both x86_64 and ARM.
  - AR-1: UI not covered by system bars or cutouts.
  - The listing needs AAOS screenshots.
- **Lemuroid against those rules:**
  - The bundled cores ship arm64-v8a, armeabi-v7a, x86 and x86_64, so CP-1 is met.
  - Auto-save is on by default (`SettingsManager.autoSave`, default true), so EP-2 is mostly met.
  - Emulation and audio pause on `ON_PAUSE` (LibretroDroid `GLRetroView.RenderLifecycleObserver`).
- **GM:** since June 2026, select 2024+ GM cars with Google built-in and current software get parked games and video in a "car compatible apps" section of Play. Google also filters parked apps away from cars that lack the needed OEM fixes.

---

## 2. Phases

Each phase ends with something you can install from the Play internal track.

### Phase 0: find out what the car can do (one build, one parked session)

Add a **Car diagnostics** screen to the car flavor: Settings ▸ Car ▸ Diagnostics. It writes a report and uploads it to your log server.

| Probe | How | Pass looks like |
|---|---|---|
| Bluetooth controller | Pair an Xbox (BT model) or 8BitDo pad in the car's Bluetooth settings. Then list `InputDevice.getDeviceIds()` with sources, vendor/product and `SOURCE_GAMEPAD`. A "press every button" screen logs keycodes and axes. | The pad appears with `SOURCE_GAMEPAD`, and buttons and sticks register. |
| USB controller | Plug a wired pad into each USB port. Log `UsbManager.deviceList` and the input-device list. Note any GM toast. | The pad appears as an input device, with no "USB device not supported" toast. |
| USB stick ROMs | Fire `ACTION_OPEN_DOCUMENT_TREE`. List `StorageManager.storageVolumes`. | The picker opens and a USB folder can be granted and read. |
| Phone controller network | *Deferred: the phone controller is on hold (owner, 2026-12-18).* Start a socket on port 8099 and show its address and a QR code. From the phone's browser on the same Wi-Fi, load a test page. | The page loads, and a round-trip ping is under about 30 ms. |
| Screen | Log the window size, `densityDpi`, cutout rects, safe insets and refresh rate, with cutout mode `ALWAYS` and with `DEFAULT`. | Numbers match the 2026-10-18 drive, or record the new ones. |
| Audio | Play the core's audio with the radio on, with and without audio focus. | The game ducks or pauses other media only when it holds focus. |
| Performance | Run 60 s each of NES, SNES, GBA and Genesis test content (homebrew or your own dumps). For now: watch for stutter; an fps log is task C21. | Steady 60 fps (50 for PAL). PS1, N64 and PSP aren't in the car build yet. |
| Drive block | Shift out of Park mid-game, then back. | The game is blocked and silent, then resumes paused at the same spot. |

**Decision point after Phase 0:**
- If the controller works on Bluetooth or USB, Phase 3 is mostly done already.
- If it doesn't, the phone controller (Phase 3b) becomes the main input, with touch as the backup.

### Phase 1: car basics (code done 2026-12-18, not yet built)

- [x] `car` flavor: automotive-only, `appCategory="game"`, unneeded hardware not required, no `distractionOptimized`.
- [x] Own `applicationId` `wasidremin.lemuroid.car` and name "Lemuroid Car" (owner, 2026-12-18). Icon still upstream's. Signing: use Play App Signing with your own upload key.
- [x] Launch systems only: NES, SNES, Game Boy / Color, GBA, Genesis (owner, 2026-12-18). The other cores are dropped from the car APK.
- [x] **Audio focus:** `AUDIOFOCUS_GAIN` with `USAGE_GAME` from the game's resume until it stops. Holding through a pause keeps the radio from starting while the translucent in-game menu is open. On loss the game is muted, not paused (the drive block already pauses it), and the user's own audio choice comes back on gain.
- [ ] ~~Turn off `requestLegacyExternalStorage` and the TV EPG permission~~: left alone. Both are harmless on a car, and removing them risks the shared code paths.
- [ ] Optional: map the wheel's `KEYCODE_F7` to quick-save inside a game. The key also skips the active media session, so only map it while a game has focus.

### Phase 2: fit the screen (AR-1, DO-1)

1. **One car-safe rectangle for the whole app.** *Decided 2026-12-18:* keep Android's DEFAULT cutout mode for the app's own screens. In that mode Android keeps every window off the reported cutouts. On the Equinox that window is exactly the 2629×967 visible glass (ocbm's 2026-10-03 log). ALWAYS would put content under the cut-away glass and then every Compose screen would have to inset itself.
2. **Glass-outline calibration** (done 2026-12-18, not yet run): Settings ▸ Car ▸ Car tools ▸ Screen fit.
   - Ported `GlassOutline` and the outline editor from ocbm. The editor runs full-panel (cutout mode ALWAYS, bars hidden).
   - The outline is stored in per-mille of the whole display, not of one window, because windows can sit at different offsets.
   - With a calibration, `ScreenFitInstaller` pads every activity's content view so it stays inside `maxRect()`. That's one place for the library, game, menu and settings, and no Compose screen changes.
   - No calibration means automatic (step 1).
   - Unit tests: `src/testCar`.
3. **Game screen.**
   - Lay the game view out inside the safe rectangle, not the window. Today `MobileGameScreen` pads only the top cutout.
   - At about 2629×967, a 4:3 game is about 1290 px wide, which leaves gutters of about 670 px each side. Put the touch pads there with no overlap. On narrower screens, fall back to the overlay.
   - Add an integer-scale option for crisp pixels.
4. **Touch pad defaults for car.**
   - Start larger than on a phone, anchored inside the safe rectangle, with the menu button kept off the right cutout.
   - Lemuroid's existing pad customizer (scale, margins) stays.
5. **Library UI** (Compose, `MainActivity`).
   - On wide, short windows, swap the bottom `NavigationBar` for a `NavigationRail`, and thin or drop the top bar. Vertical space is the scarce thing here.
   - Raise `GridCells.Adaptive(144.dp)` so tiles are easy to hit.
   - Follow the car's day/night `uiMode`.
6. **Test geometry on the emulator.**
   - Run an AAOS 14 emulator at 2914×1134 with a synthetic top and right cutout. This is your ocbm bench method.
   - Also test Google's bundled automotive profiles: landscape 4:3 anchor and portrait 10:16.

### Phase 3: input

- **3a. Real controllers, if Phase 0 passes.**
  - First-run hint: "Pair your controller in the car's Bluetooth settings".
  - A controller test screen.
  - Lemuroid's existing binding UI.
- **3b. Phone as the controller** (the main path if Phase 0 fails, and a good feature either way).
  - The car app runs a small HTTP + WebSocket server on the Wi-Fi interface and shows a QR code.
  - The phone's browser opens a touch pad page. Button and stick events feed Lemuroid's virtual input path, the same one `handleVirtualInputEvent` uses for the on-screen pad.
  - Up to 4 phones for multiplayer.
  - Pair each session with a code shown on screen, and accept only local addresses.
  - No phone app needed, so iPhone and Android both work.
- **3c. Touch** stays as the always-available backup.

### Phase 4: getting games into the car

- **USB stick:** Lemuroid's existing folder picker, if Phase 0 shows the car's Files app can grant a USB folder.
- **Wi-Fi upload:** the same small server serves an "Add games" page. Drop files from the phone's browser into Lemuroid's local `roms` folder (`getExternalFilesDir/roms`, already scanned by `LocalStorageProvider`, enabled by default).
- **Optional:** download a package from your own server, as ocbm already does for lyrics.
- **No ROMs ship with the app, ever.** Play's policy and the license both require that.

### Phase 5: testing

| Where | What | Proves |
|---|---|---|
| JVM unit tests | Safe-rectangle math, glass outline, controller-event mapping, WebSocket protocol | Logic |
| AAOS 14 emulator (x86_64), Equinox geometry | Layout, cutouts, drive-block simulation (Car data ▸ gear and speed), audio focus, relaunch restore | Everything but GM's hardware and policy |
| Equinox, Play internal track | Phase 0 probes, then each phase's build | Real car |

Mark which checks ran on the emulator and which on the car, as in ocbm.

### Phase 6: publishing

- Play Console: opt in to Android Automotive OS and use the dedicated AAOS track. `android.hardware.type.automotive` `required="true"` is allowed there.
- Release order: internal, then closed, then open or production. Every track except internal is reviewed against the car app quality checklist.
- **Listing:** AAOS screenshots, the "game" category, the controller feature declared (it helps discovery).
- **GPL-3.0:** the source stays public. Credit Lemuroid and LibretroDroid. Code from ocbm is Unlicense and fine to include, credited.
- **Risks:**
  - Play reviewers' view of emulators in the car category is untested.
  - GM's parked-app filtering may hide the app on some trims or software versions.
  - A GM over-the-air update could change USB or Bluetooth behaviour.

---

## 3. Decisions

| Date | Decision | By |
|---|---|---|
| 2026-12-18 | Start from Lemuroid; fork `wasidremin/lemuroid_AAOS`, work on branch `aaos` | Justin |
| 2026-12-18 | App ID `wasidremin.lemuroid.car`, name "Lemuroid Car" | Justin |
| 2026-12-18 | Launch systems: NES, SNES, Game Boy / Color, GBA, Genesis. PS1, N64 and PSP after the Phase 0 numbers | Justin |
| 2026-12-18 | Phase 0 diagnostics first. Phone controller (3b) and Wi-Fi upload (Phase 4) on hold | Justin |
| 2026-12-18 | Work is shared between Claude and Gemini, coordinated through `AGENTS.md` and `TASKS.md` | Justin |
| 2026-12-18 | DEFAULT cutout mode plus optional calibration padding, instead of cutout mode ALWAYS | Claude (Phase 2 step 1) |
| 2026-12-18 | The app is for the owner only: getting games from his server is acceptable (Phase 4). The USB stick works, so it is not urgent | Justin |
| 2026-12-18 | Controllers: try pairing from the app first (252002). The ocbm-adapter relay only if that fails and the owner wants it | Justin |
| 2026-12-18 | Agents may upload car builds to the Automotive internal track themselves (`tools/car/play_upload.py`) | Justin |

## Sources

- AAOS Bluetooth profiles: https://source.android.com/docs/automotive/ivi_connectivity
- Games for cars: https://developer.android.com/training/cars/parked/games
- Parked apps on AAOS: https://developer.android.com/training/cars/parked/automotive-os
- Car app quality: https://developer.android.com/docs/quality-guidelines/car-app-quality
- Games GA announcement (2026-09-21): https://android-developers.googleblog.com/2026/09/bring-android-game-to-car-screen.html
- GM, 200+ new apps (2026-06-24): https://news.gm.com/home.detail.html/Pages/topic/us/en/2026/jun/0624-summer-drives-200-new-apps-google-play.html
- EV Play Max: https://evplay.io/shop/ev-play-max-for-chevy-gm-cadillac-evs
- AirConsole in VW cars: https://www.techradar.com/vehicle-tech/hybrid-electric-vehicles/volkswagen-and-mercedes-announce-ev-gaming-upgrades-to-help-you-survive-lengthy-charging-breaks
