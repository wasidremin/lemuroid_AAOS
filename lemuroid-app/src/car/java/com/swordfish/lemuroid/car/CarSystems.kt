package com.swordfish.lemuroid.car

import com.swordfish.lemuroid.lib.library.SystemID

/** The systems the car build offers. */
object CarSystems {
    /**
     * The launch set (owner, 2026-12-18): NES, SNES, Game Boy and Game Boy Color, GBA, Genesis.
     * PS1, N64 and PSP wait for the Phase 0 frame-rate numbers from the car (docs/car/PLAN.md).
     * Keep in step with `carExcludedCores` in lemuroid-app/build.gradle.kts, which drops the other
     * cores from the car APK.
     */
    val ENABLED: Set<SystemID> =
        setOf(
            SystemID.NES,
            SystemID.SNES,
            SystemID.GB,
            SystemID.GBC,
            SystemID.GBA,
            SystemID.GENESIS,
        )
}
