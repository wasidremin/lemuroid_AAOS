package com.swordfish.lemuroid.car.diag

import android.view.InputDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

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

    @Test
    fun controllersAndClasslessDevicesAreOfferedForPairingButPhonesAndHeadsetsAreNot() {
        assertTrue(DiagnosticsFormat.mayOfferPairing(0x0508))
        assertTrue(DiagnosticsFormat.mayOfferPairing(0x2508))
        assertTrue(DiagnosticsFormat.mayOfferPairing(0))
        assertTrue(DiagnosticsFormat.mayOfferPairing(0x1F00))
        assertFalse(DiagnosticsFormat.mayOfferPairing(0x020C))
        assertFalse(DiagnosticsFormat.mayOfferPairing(0x0404))
        assertFalse(DiagnosticsFormat.mayOfferPairing(0x010C))
    }

    @Test
    fun bondAndProfileStatesReadAsWords() {
        assertEquals("bonding", DiagnosticsFormat.bondState(11))
        assertEquals("bonded", DiagnosticsFormat.bondState(12))
        assertEquals("connected", DiagnosticsFormat.profileState(2))
        assertEquals("state 9", DiagnosticsFormat.profileState(9))
    }

    @Test
    fun anEventLineCarriesLocalTimeProcessAndText() {
        val line = DiagnosticsFormat.eventLine(0L, "main", "app start", TimeZone.getTimeZone("UTC"))
        assertEquals("01-01 00:00:00 [main] app start", line)
    }

    @Test
    fun theEventLogKeepsOnlyItsNewestLines() {
        assertEquals(listOf("c", "d"), DiagnosticsFormat.keepLast(listOf("a", "b", "c", "d"), 2))
        assertEquals(listOf("a"), DiagnosticsFormat.keepLast(listOf("a"), 2))
    }

    @Test
    fun aFailedPairingSaysWhyAndARequestSaysItsMethod() {
        assertEquals("auth timeout", DiagnosticsFormat.unbondReason(6))
        assertEquals("not given", DiagnosticsFormat.unbondReason(-1))
        assertEquals("code 42", DiagnosticsFormat.unbondReason(42))
        assertEquals("pin", DiagnosticsFormat.pairingVariant(0))
        assertEquals("consent", DiagnosticsFormat.pairingVariant(3))
    }

    @Test
    fun aUsbDrivesLabelNeverReachesTheReport() {
        assertEquals("removable", DiagnosticsFormat.volumeLabel("Someone's drive", true))
        assertEquals("Internal shared storage", DiagnosticsFormat.volumeLabel("Internal shared storage", false))
    }
}
