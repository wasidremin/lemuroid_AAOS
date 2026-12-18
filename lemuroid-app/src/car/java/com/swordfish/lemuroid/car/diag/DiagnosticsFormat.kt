package com.swordfish.lemuroid.car.diag

import android.view.InputDevice

/**
 * Pure: how the diagnostics report describes what it finds. Unit-tested (src/testCar).
 *
 * The report is uploaded, so it follows the ocbm rule: numbers, not personal names. No MAC
 * addresses or serial numbers anywhere; a Bluetooth device's name only when its class says it is
 * a peripheral (controller, keyboard), never for phones or headsets.
 */
object DiagnosticsFormat {
    private val SOURCE_NAMES =
        listOf(
            InputDevice.SOURCE_GAMEPAD to "gamepad",
            InputDevice.SOURCE_JOYSTICK to "joystick",
            InputDevice.SOURCE_DPAD to "dpad",
            InputDevice.SOURCE_KEYBOARD to "keyboard",
            InputDevice.SOURCE_TOUCHSCREEN to "touchscreen",
            InputDevice.SOURCE_MOUSE to "mouse",
            InputDevice.SOURCE_TOUCHPAD to "touchpad",
            InputDevice.SOURCE_ROTARY_ENCODER to "rotary",
        )

    /** Pure: an input device's source bits as words, e.g. "gamepad+joystick+dpad". */
    fun sources(bits: Int): String {
        val names = SOURCE_NAMES.filter { (flag, _) -> bits and flag == flag }.map { it.second }
        return if (names.isEmpty()) "other(0x" + Integer.toHexString(bits) + ")" else names.joinToString("+")
    }

    /** Pure: whether an input device with these source bits is a game controller. */
    fun isController(bits: Int): Boolean =
        bits and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
            bits and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK

    /** Pure: a USB class code as a word (device or interface class). */
    fun usbClass(code: Int): String =
        when (code) {
            0x00 -> "per-interface"
            0x01 -> "audio"
            0x02 -> "comms"
            0x03 -> "HID"
            0x08 -> "mass-storage"
            0x09 -> "hub"
            0x0E -> "video"
            0xE0 -> "wireless"
            0xFF -> "vendor"
            else -> "0x" + hex2(code)
        }

    /** Pure: a Bluetooth class-of-device major class as a word. */
    fun bluetoothMajor(deviceClass: Int): String =
        when (deviceClass and 0x1F00) {
            0x0100 -> "computer"
            0x0200 -> "phone"
            0x0400 -> "audio-video"
            // Peripheral minor class: bits 2-5 the device kind, bits 6-7 keyboard / pointer.
            0x0500 ->
                when {
                    deviceClass and 0x3C == 0x04 -> "peripheral/joystick"
                    deviceClass and 0x3C == 0x08 -> "peripheral/gamepad"
                    deviceClass and 0xC0 == 0x40 -> "peripheral/keyboard"
                    else -> "peripheral"
                }
            0x0700 -> "wearable"
            else -> "other(0x" + hex4(deviceClass) + ")"
        }

    /** Pure: whether a Bluetooth device's name may go in the report (peripherals only). */
    fun mayNameBluetooth(deviceClass: Int): Boolean = deviceClass and 0x1F00 == 0x0500

    /** Pure: the JSON body the cloudbridge log server takes on POST /logs. */
    fun logsJson(
        device: String,
        lines: List<String>,
    ): String =
        buildString {
            append("{\"device\":")
            appendJsonString(device)
            append(",\"lines\":[")
            lines.forEachIndexed { i, line ->
                if (i > 0) append(',')
                appendJsonString(line)
            }
            append("]}")
        }

    fun hex4(v: Int): String = String.format("%04x", v and 0xFFFF)

    private fun hex2(v: Int): String = String.format("%02x", v and 0xFF)

    private fun StringBuilder.appendJsonString(s: String) {
        append('"')
        for (c in s) {
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c == '\n' -> append("\\n")
                c == '\r' -> append("\\r")
                c == '\t' -> append("\\t")
                c < ' ' -> append(String.format("\\u%04x", c.code))
                else -> append(c)
            }
        }
        append('"')
    }
}
