package com.swordfish.lemuroid.car.shared

import com.swordfish.lemuroid.car.CarSystems
import com.swordfish.lemuroid.lib.core.CoresSelection
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.migration.DesmumeMigrationHandler
import dagger.Lazy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Shared code under the car's system list. Needs the shared modules on the classpath, so it runs under
 * Gradle only; tools/car/check_car.sh skips this folder.
 */
class CarCoreSelectionTest {
    @After
    fun offerEverySystemAgain() = GameSystem.restrictTo(SystemID.values().toSet())

    @Test
    fun theCarSystemsOfferNoCoreChoice() {
        GameSystem.restrictTo(CarSystems.ENABLED)
        assertTrue(GameSystem.all().none { it.systemCoreConfigs.size > 1 })
    }

    @Test
    fun theSelectedCoresArriveEvenWhenNoSystemOffersAChoice() =
        runBlocking {
            GameSystem.restrictTo(CarSystems.ENABLED)
            val selection =
                CoresSelection(
                    Lazy { error("no core choice, so no preference is read") },
                    unconstructed(DesmumeMigrationHandler::class.java),
                )
            val selected = withTimeout(5_000) { selection.getSelectedCores().first() }
            assertEquals(emptyList<CoresSelection.SelectedCore>(), selected)
        }

    /**
     * An instance whose constructor never ran. Its constructor needs an Android Context, which a plain
     * JVM test can't build, and with no core choice CoresSelection never touches it.
     */
    private fun <T> unconstructed(type: Class<T>): T {
        val field = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafe = field.get(null)
        @Suppress("UNCHECKED_CAST")
        return unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, type) as T
    }
}
