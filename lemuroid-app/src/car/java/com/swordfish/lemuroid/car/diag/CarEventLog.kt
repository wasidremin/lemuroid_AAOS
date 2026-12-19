package com.swordfish.lemuroid.car.diag

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.input.InputManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.view.InputDevice
import java.io.File

/**
 * The car build's event log, kept from the moment the app starts, in every process, in one file
 * the diagnostics report includes.
 *
 * Why: the first car report (2026-12-18) only had what happened while the diagnostics screen was
 * open; the owner had plugged in the USB stick and left the screen before uploading, so the report
 * showed nothing of it. Now controllers, USB devices, storage volumes and every activity's
 * lifecycle (the drive block during a game included) are logged whenever the app runs.
 *
 * Same privacy rule as the report: device classes and numbers, no addresses or serial numbers.
 */
object CarEventLog {
    private const val FILE_NAME = "car-events.log"
    private const val MAX_BYTES = 256 * 1024

    // Raised when older lines must not be uploaded again: 2 drops USB drive labels (2026-12-18).
    private const val FORMAT = 2

    private var file: File? = null
    private var process = "?"

    /** Called once per process from PlatformHooks.onApplicationCreate. */
    fun install(app: Application) {
        val log = File(app.filesDir, FILE_NAME)
        val format = File(app.filesDir, "$FILE_NAME.format")
        synchronized(this) {
            runCatching {
                if (format.takeIf { it.exists() }?.readText()?.trim() != FORMAT.toString()) {
                    log.delete()
                    format.writeText(FORMAT.toString())
                }
            }
        }
        file = log
        val processName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Application.getProcessName() else null
        val isMain = processName == null || processName == app.packageName
        process = if (isMain) "main" else processName.orEmpty().substringAfter(':')
        log("app start")
        app.registerActivityLifecycleCallbacks(LifecycleLogger)
        // Device listeners once, in the main process: every process would log each event again.
        if (isMain) watchDevices(app)
    }

    fun log(text: String) {
        val target = file ?: return
        val line = DiagnosticsFormat.eventLine(System.currentTimeMillis(), process, text)
        synchronized(this) {
            runCatching {
                if (target.length() > MAX_BYTES) {
                    val kept = DiagnosticsFormat.keepLast(target.readLines(), DiagnosticsFormat.EVENT_LINES_KEPT)
                    target.writeText(kept.joinToString("\n", postfix = "\n"))
                }
                target.appendText(line + "\n")
            }
        }
    }

    /** The newest [count] lines, oldest first. */
    fun recent(count: Int): List<String> =
        synchronized(this) {
            runCatching { DiagnosticsFormat.keepLast(file?.readLines().orEmpty(), count) }.getOrDefault(emptyList())
        }

    fun describeInput(device: InputDevice?): String {
        if (device == null) return "?"
        val external = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) " external=" + device.isExternal else ""
        return "id=" + device.id + " '" + device.name + "' " + DiagnosticsFormat.sources(device.sources) +
            " vid:pid=" + DiagnosticsFormat.hex4(device.vendorId) + ":" + DiagnosticsFormat.hex4(device.productId) +
            " controller#" + device.controllerNumber + external
    }

    fun describeUsb(device: UsbDevice): String {
        val interfaces =
            (0 until device.interfaceCount).joinToString(",") {
                DiagnosticsFormat.usbClass(device.getInterface(it).interfaceClass)
            }
        return DiagnosticsFormat.hex4(device.vendorId) + ":" + DiagnosticsFormat.hex4(device.productId) +
            " class=" + DiagnosticsFormat.usbClass(device.deviceClass) + " interfaces=[" + interfaces + "]"
    }

    fun describeVolume(
        context: Context,
        volume: StorageVolume,
    ): String =
        "'" + DiagnosticsFormat.volumeLabel(volume.getDescription(context), volume.isRemovable) +
            "' removable=" + volume.isRemovable +
            " primary=" + volume.isPrimary + " state=" + volume.state

    private fun watchDevices(app: Application) {
        val main = Handler(Looper.getMainLooper())
        val input = app.getSystemService(InputManager::class.java)
        InputDevice.getDeviceIds().map { InputDevice.getDevice(it) }
            .filter { it != null && DiagnosticsFormat.isController(it.sources) }
            .forEach { log("controller present: " + describeInput(it)) }
        input?.registerInputDeviceListener(
            object : InputManager.InputDeviceListener {
                override fun onInputDeviceAdded(deviceId: Int) {
                    log("input added: " + describeInput(InputDevice.getDevice(deviceId)))
                }

                override fun onInputDeviceRemoved(deviceId: Int) {
                    log("input removed: id=$deviceId")
                }

                override fun onInputDeviceChanged(deviceId: Int) {}
            },
            main,
        )

        app.getSystemService(UsbManager::class.java)?.deviceList?.values?.forEach {
            log("usb present: " + describeUsb(it))
        }
        val usbFilter =
            IntentFilter().apply {
                addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
                addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            }
        val usbReceiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent,
                ) {
                    val device =
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                        }
                    log(intent.action.orEmpty().substringAfterLast('.') + ": " + (device?.let(::describeUsb) ?: "?"))
                }
            }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            app.registerReceiver(usbReceiver, usbFilter, Context.RECEIVER_EXPORTED)
        } else {
            app.registerReceiver(usbReceiver, usbFilter)
        }

        val storage = app.getSystemService(StorageManager::class.java) ?: return
        storage.storageVolumes.filter { it.isRemovable }.forEach { log("volume present: " + describeVolume(app, it)) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            storage.registerStorageVolumeCallback(
                app.mainExecutor,
                object : StorageManager.StorageVolumeCallback() {
                    override fun onStateChanged(volume: StorageVolume) {
                        log("volume: " + describeVolume(app, volume))
                    }
                },
            )
        }
    }

    // Lifecycle of every activity, in every process: shows the drive block during a game (the
    // game's pause and resume) as well as on the diagnostics screen.
    private object LifecycleLogger : Application.ActivityLifecycleCallbacks {
        private fun note(
            activity: Activity,
            what: String,
        ) = log("lifecycle: " + activity.javaClass.simpleName + " " + what)

        override fun onActivityCreated(
            activity: Activity,
            savedInstanceState: Bundle?,
        ) = note(activity, "create")

        override fun onActivityStarted(activity: Activity) = note(activity, "start")

        override fun onActivityResumed(activity: Activity) = note(activity, "resume")

        override fun onActivityPaused(activity: Activity) = note(activity, "pause")

        override fun onActivityStopped(activity: Activity) = note(activity, "stop")

        override fun onActivitySaveInstanceState(
            activity: Activity,
            outState: Bundle,
        ) {}

        override fun onActivityDestroyed(activity: Activity) = note(activity, "destroy")
    }
}
