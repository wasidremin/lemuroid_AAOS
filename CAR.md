# Lemuroid for Android Automotive OS (AAOS)

This branch adds a `car` build of Lemuroid for cars running Android Automotive OS.
It's a parked-only game: the car blocks it while driving, and it picks up where you left off when you park.

## What changed

- New flavor dimension `platform` with two flavors:
  - `phone`: the original Lemuroid (phones, tablets, Android TV). This is the default.
  - `car`: adds `lemuroid-app/src/car/AndroidManifest.xml`.
- The car manifest:
  - requires `android.hardware.type.automotive`
  - marks Wi-Fi, camera and both screen orientations as not required
  - sets `android:appCategory="game"` so it's listed as a game on cars
  - leaves out `distractionOptimized` on purpose, so the system blocks it while driving
- `baselineprofile` got the matching flavors.
- The root `build.gradle.kts` tells the Play dynamic core modules (in the `lemuroid-cores` submodule) to use the `phone` build.
- `publish.yml` now builds `assembleFreeDynamicPhone`, so the GitHub release is still the phone APK.

## Build and run on the AAOS emulator

1. Clone with the cores submodule:
   `git clone --recursive -b aaos <your repo URL>`
   (or run `git submodule update --init` in an existing clone)
2. Open the project in Android Studio.
3. In **Device Manager**, create a device from the **Automotive** category (for example "Automotive (1408p landscape)") with a recent Android Automotive system image.
4. In **Build Variants**, set `lemuroid-app` to **freeBundleCarDebug**.
   - `free`: no Google Play services, which many cars don't have
   - `bundle`: the emulator cores are packed into the APK, so nothing has to download in the car
5. Run the app on the Automotive emulator.

From the command line: `./gradlew :lemuroid-app:assembleFreeBundleCarDebug`

## Things to test

- **Driving block:** with a game running, open the emulator's Extended Controls → **Car data** and switch to driving (gear to Drive and/or speed above 0). The game should be covered by the "can't use while driving" screen, and the sound should stop. Switch back to Park and it should come back.
- **Controllers:** pair a Bluetooth gamepad with the emulator or car and check the buttons.
- **Screen sizes:** try both the landscape and portrait Automotive devices.
- **Relaunch:** leave the app, then open it again from the launcher. Your game should restore (Lemuroid's auto-save is on by default). The full roadmap is in `AAOS_PLAN.md`.

## Before publishing

- Change `applicationId` in `lemuroid-app/build.gradle.kts` (`com.swordfish.lemuroid` belongs to the original app).
- Use your own signing key. The release config here uses the upstream keystore settings.
- Lemuroid is GPL-3.0, so this fork has to stay GPL-3.0 and its source has to stay public.
- Google Play has a separate review for car apps. Check the Android for Cars app quality guidelines for games.
