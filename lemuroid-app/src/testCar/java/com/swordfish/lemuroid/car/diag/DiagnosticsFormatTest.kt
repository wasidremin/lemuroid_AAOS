package com.swordfish.lemuroid.car.diag

import android.view.InputDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsFormatTest {
    @Test
    fun aGamepadIsNamedByEverySourceItReports() {
        val bits = InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK or InputDevice.SOURCE_DPAD
        assertEquals("gamepad+joystick+dpad", DiagnosticsFormat.sources(bits))
        assertTrue(DiagnosticsFormat.isController(bits))
    }

    @Test
    fun aTouchscreenIsNotAController() {
        assertFalse(DiagnosticsFormat.isController(InputDevice.SOURCE_TOUCHSCREEN))
        assertEquals("touchscreen", DiagnosticsFormat.sources(InputDevice.SOURCE_TOUCHSCREEN))
    }

    @Test
    fun unknownSourcesShowTheirBits() {
        assertEquals("other(0x0)", DiagnosticsFormat.sources(0))
    }

    @Test
    fun usbClassesReadAsWords() {
        assertEquals("HID", DiagnosticsFormat.usbClass(0x03))
        assertEquals("mass-storage", DiagnosticsFormat.usbClass(0x08))
        assertEquals("0x42", DiagnosticsFormat.usbClass(0x42))
    }

    @Test
    fun aBluetoothGamepadIsNamedButAPhoneIsNot() {
        assertEquals("peripheral/gamepad", DiagnosticsFormat.bluetoothMajor(0x0508))
        assertTrue(DiagnosticsFormat.mayNameBluetooth(0x0508))
        assertEquals("phone", DiagnosticsFormat.bluetoothMajor(0x020C))
        assertFalse(DiagnosticsFormat.mayNameBluetooth(0x020C))
        assertFalse(DiagnosticsFormat.mayNameBluetooth(0x0418))
    }

    @Test
    fun theUploadBodyEscapesQuotesAndLineBreaks() {
        assertEquals(
            "{\"device\":\"lemuroid-car\",\"lines\":[\"a \\\"pad\\\"\",\"x\\ny\"]}",
            DiagnosticsFormat.logsJson("lemuroid-car", listOf("a \"pad\"", "x\ny")),
        )
    }
}
