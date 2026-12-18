# Lemuroid Car: Lemuroid for Android Automotive OS

This branch (`aaos`) adds a `car` build of Lemuroid for cars running Android Automotive OS. It's a parked-only game: the car blocks it while driving, and it picks up where you left off when you park.

- **App ID:** `wasidremin.lemuroid.car`. **Name:** "Lemuroid Car".
- **Systems:** NES, SNES, Game Boy / Color, GBA, Genesis.
- **Agents and contributors:** read [AGENTS.md](AGENTS.md) first.
- **Plan:** [docs/car/PLAN.md](docs/car/PLAN.md). **Task board:** [docs/car/TASKS.md](docs/car/TASKS.md).

## What the car build adds

- **Car manifest:** automotive only, the Games category, no driving use, its own name.
- **Car tools** (Settings ▸ Car ▸ Car tools):
  - **Car diagnostics:** reports the screen, every controller and button press, USB devices, paired Bluetooth device types, storage and the folder picker, game audio focus, and the drive block. Upload sends the report to the cloudbridge log server.
  - **Screen fit:** drag eight dots onto the edge of the visible glass. Every screen then stays inside it. "Automatic" lets Android keep the app off the screen's cut-away corners.
- **Audio focus:** the game takes over from the radio while you play and goes quiet if something else takes over.
- **Smaller APK:** cores for the systems the car build doesn't offer are left out.

## Build and run on the AAOS emulator

1. Clone with the cores submodule: `git clone --recursive -b aaos https://github.com/wasidremin/lemuroid_AAOS`
   (or run `git submodule update --init` in an existing clone).
2. Open the project in Android Studio.
3. In **Device Manager**, create a device from the **Automotive** category (for example "Automotive (1408p landscape)") with a recent Android Automotive system image.
4. In **Build Variants**, set `lemuroid-app` to **freeBundleCarDebug**.
   - `free`: no Google Play services dependencies.
   - `bundle`: the cores are packed into the APK, so nothing has to download in the car.
5. Run it on the Automotive emulator.

From the command line:

```sh
./gradlew :lemuroid-app:assembleFreeBundleCarDebug testFreeBundleCarDebugUnitTest
```

## Things to test

- **Drive block:** with a game running, open Extended controls ▸ **Car data** and switch to driving (gear to Drive and/or speed above 0). The "can't use while driving" screen should cover the game and the sound should stop. Switch back to Park and the game should come back, paused at the same spot.
- **Diagnostics:** open Car tools ▸ Car diagnostics, press buttons on a controller, try each test button, then Upload.
- **Screen fit:** try Screen fit on a profile with cutouts. Save it, then check the library, a game and its menu all stay inside the green rectangle.
- **Audio:** start the radio or another media app, then a game. The other audio should stop. Leave the game and it should be free to play again.
- **Screen sizes:** landscape and portrait Automotive devices.
- **Relaunch:** leave the app, then open it again from the launcher. The game should restore (Lemuroid's auto-save is on by default).

## Before publishing

- Upload with your own key through Play App Signing. The release signing config in `lemuroid-app/build.gradle.kts` is upstream's.
- Lemuroid is GPL-3.0, so this fork stays GPL-3.0 and its source stays public. Outside code is listed in [docs/car/NOTICE.md](docs/car/NOTICE.md).
- Google Play reviews car apps separately (all tracks except internal). Check the car app quality guidelines for games, and see task C20.
