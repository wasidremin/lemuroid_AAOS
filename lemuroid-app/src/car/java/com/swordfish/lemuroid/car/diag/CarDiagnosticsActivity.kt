package com.swordfish.lemuroid.car.diag

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.input.InputManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.car.fit.FullWindowActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Phase 0 (docs/car/PLAN.md): finds out what this car allows, on the car, with no adb.
 *
 * One screen that reports the display geometry, every input device (and every key or stick it
 * sends while the screen is open), USB devices, paired Bluetooth device classes, storage volumes,
 * whether the folder picker can reach a USB stick, whether game audio focus is granted, and the
 * activity's own lifecycle (shift out of Park with it open to see the drive block). Upload sends
 * the report to the owner's log server; a copy stays in the app's files.
 */
class CarDiagnosticsActivity : Activity(), FullWindowActivity {
    private val startedAt = SystemClock.elapsedRealtime()
    private val events = ArrayDeque<String>()
    private val main = Handler(Looper.getMainLooper())

    private lateinit var reportView: TextView
    private lateinit var eventsView: TextView
    private lateinit var statusView: TextView
    private lateinit var serverField: EditText

    private val lastAxes = mutableMapOf<String, Float>()

    private val inputListener =
        object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) {
                log("input added: " + describeInput(InputDevice.getDevice(deviceId)))
                refresh()
            }

            override fun onInputDeviceRemoved(deviceId: Int) {
                log("input removed: id=$deviceId")
                refresh()
            }

            override fun onInputDeviceChanged(deviceId: Int) {
                log("input changed: id=$deviceId")
            }
        }

    private val usbReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                val device = usbDeviceFrom(intent)
                log(intent.action.orEmpty().substringAfterLast('.') + ": " + (device?.let(::describeUsb) ?: "?"))
                refresh()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        log("diagnostics opened")
        getSystemService(InputManager::class.java).registerInputDeviceListener(inputListener, main)
        val filter =
            IntentFilter().apply {
                addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
                addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(usbReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(usbReceiver, filter)
        }
        reportView.post { refresh() }
    }

    override fun onDestroy() {
        getSystemService(InputManager::class.java).unregisterInputDeviceListener(inputListener)
        unregisterReceiver(usbReceiver)
        super.onDestroy()
    }

    // The lifecycle lines are the drive-block test: shift out of Park with this screen open, and
    // the system's blocking screen shows up here as pause (and stop, in compatibility mode).
    override fun onStart() {
        super.onStart()
        log("lifecycle: start")
    }

    override fun onResume() {
        super.onResume()
        log("lifecycle: resume")
    }

    override fun onPause() {
        log("lifecycle: pause")
        super.onPause()
    }

    override fun onStop() {
        log("lifecycle: stop")
        super.onStop()
    }

    // Every key from every device is logged before the screen handles it, so a controller's buttons
    // show up even though the buttons on this screen can take focus.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            log(
                "key " + KeyEvent.keyCodeToString(event.keyCode) + " from " +
                    DiagnosticsFormat.sources(event.source) + " '" + (event.device?.name ?: "?") + "'",
            )
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (DiagnosticsFormat.isController(event.source) && event.action == MotionEvent.ACTION_MOVE) {
            for ((name, axis) in AXES) {
                val value = event.getAxisValue(axis)
                val previous = lastAxes[name] ?: 0f
                // Log a stick or trigger only when it moves noticeably, not every sample.
                if (abs(value - previous) >= 0.5f) {
                    lastAxes[name] = value
                    val shown = String.format(Locale.US, "%.2f", value)
                    log("axis $name=$shown '" + (event.device?.name ?: "?") + "'")
                }
            }
        }
        return super.dispatchGenericMotionEvent(event)
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
    ) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_FOLDER) return
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) {
            log("folder picker: cancelled or nothing chosen (result=$resultCode)")
            return
        }
        log("folder picker: granted, authority=" + uri.authority + ", entries=" + (countChildren(uri) ?: "unreadable"))
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_BLUETOOTH) {
            val granted = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
            log("bluetooth permission: " + if (granted) "granted" else "denied")
            refresh()
        }
    }

    private fun buildUi(): ScrollView {
        val column =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(12), dp(16), dp(24))
            }
        column.addView(text(getString(R.string.car_diag_intro), 18f))
        column.addView(
            row(
                button(getString(R.string.car_diag_refresh)) { refresh() },
                button(getString(R.string.car_diag_bluetooth)) { askBluetooth() },
                button(getString(R.string.car_diag_folder)) { testFolderPicker() },
                button(getString(R.string.car_diag_audio)) { testAudioFocus() },
            ),
        )
        serverField =
            EditText(this).apply {
                setText(ReportUploader.baseUrl(this@CarDiagnosticsActivity))
                textSize = 16f
                setSingleLine()
            }
        column.addView(text(getString(R.string.car_diag_server), 16f))
        column.addView(serverField)
        column.addView(row(button(getString(R.string.car_diag_upload)) { upload() }))
        statusView = text("", 16f)
        column.addView(statusView)
        column.addView(text(getString(R.string.car_diag_events), 18f))
        eventsView = text("", 15f).apply { setTextIsSelectable(true) }
        column.addView(eventsView)
        column.addView(text(getString(R.string.car_diag_report), 18f))
        reportView = text("", 15f).apply { setTextIsSelectable(true) }
        column.addView(reportView)
        return ScrollView(this).apply { addView(column) }
    }

    private fun refresh() {
        reportView.text = snapshot().joinToString("\n")
    }

    /** The full report: a fresh snapshot of every section, then the event log. */
    private fun report(): List<String> = snapshot() + listOf("--- events (oldest first)") + events.toList()

    private fun snapshot(): List<String> =
        buildList {
            add("--- device")
            addAll(deviceLines())
            add("--- screen")
            addAll(screenLines())
            add("--- input devices")
            addAll(inputLines())
            add("--- usb")
            addAll(usbLines())
            add("--- bluetooth")
            addAll(bluetoothLines())
            add("--- storage")
            addAll(storageLines())
        }

    private fun deviceLines(): List<String> {
        val version =
            runCatching {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0).versionName
            }.getOrNull()
        val features =
            listOf(
                "android.hardware.type.automotive",
                "android.hardware.usb.host",
                "android.hardware.bluetooth",
                "android.hardware.touchscreen",
            ).joinToString(" ") { it.substringAfterLast('.') + "=" + packageManager.hasSystemFeature(it) }
        return listOf(
            "app $packageName $version",
            "build " + Build.MANUFACTURER + " / " + Build.MODEL + " / " + Build.PRODUCT + " / " + Build.DEVICE,
            "android " + Build.VERSION.RELEASE + " (sdk " + Build.VERSION.SDK_INT + "), display build " + Build.DISPLAY,
            "features $features",
        )
    }

    private fun screenLines(): List<String> {
        val metrics = resources.displayMetrics
        val config = resources.configuration
        val lines =
            mutableListOf(
                "metrics " + metrics.widthPixels + "x" + metrics.heightPixels + " density=" + metrics.density +
                    " dpi=" + metrics.densityDpi,
                "config " + config.screenWidthDp + "x" + config.screenHeightDp + "dp" +
                    " sw=" + config.smallestScreenWidthDp + "dp" +
                    " night=" + (config.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK),
            )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            lines += "window now " + windowManager.currentWindowMetrics.bounds.toShortString() +
                " max " + windowManager.maximumWindowMetrics.bounds.toShortString()
            lines += "refresh " + display?.refreshRate + " Hz"
        }
        val decor = window.decorView
        val location = IntArray(2).also { decor.getLocationOnScreen(it) }
        lines += "decor " + decor.width + "x" + decor.height + " at " + location[0] + "," + location[1]
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val cutout = decor.rootWindowInsets?.displayCutout
            lines +=
                if (cutout == null) {
                    "cutout none"
                } else {
                    "cutout safe l/t/r/b " + cutout.safeInsetLeft + "/" + cutout.safeInsetTop + "/" +
                        cutout.safeInsetRight + "/" + cutout.safeInsetBottom + " rects " +
                        cutout.boundingRects.joinToString(" ") { it.toShortString() }
                }
        }
        return lines
    }

    private fun inputLines(): List<String> {
        val devices = InputDevice.getDeviceIds().toList().mapNotNull { InputDevice.getDevice(it) }
        val controllers = devices.count { DiagnosticsFormat.isController(it.sources) }
        return listOf("controllers=$controllers of ${devices.size} devices") + devices.map(::describeInput)
    }

    private fun describeInput(device: InputDevice?): String {
        if (device == null) return "?"
        val external = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) " external=" + device.isExternal else ""
        return "id=" + device.id + " '" + device.name + "' " + DiagnosticsFormat.sources(device.sources) +
            " vid:pid=" + DiagnosticsFormat.hex4(device.vendorId) + ":" + DiagnosticsFormat.hex4(device.productId) +
            " controller#" + device.controllerNumber + external
    }

    private fun usbLines(): List<String> {
        val devices = getSystemService(UsbManager::class.java)?.deviceList?.values.orEmpty()
        return listOf("usb devices=${devices.size}") + devices.map(::describeUsb)
    }

    private fun describeUsb(device: UsbDevice): String {
        val interfaces =
            (0 until device.interfaceCount).joinToString(",") {
                DiagnosticsFormat.usbClass(device.getInterface(it).interfaceClass)
            }
        return DiagnosticsFormat.hex4(device.vendorId) + ":" + DiagnosticsFormat.hex4(device.productId) +
            " class=" + DiagnosticsFormat.usbClass(device.deviceClass) + " interfaces=[" + interfaces + "]"
    }

    // The permission is checked just below; lint cannot follow the early return through runCatching.
    @SuppressLint("MissingPermission")
    private fun bluetoothLines(): List<String> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            return listOf("no permission yet: tap '" + getString(R.string.car_diag_bluetooth) + "'")
        }
        val adapter = getSystemService(BluetoothManager::class.java)?.adapter ?: return listOf("no bluetooth adapter")
        return runCatching {
            val bonded = adapter.bondedDevices.orEmpty()
            // Profile 4 is HID host (a hidden constant): CONNECTED (2) means a controller or keyboard is on.
            val hidHost = runCatching { adapter.getProfileConnectionState(4) }.getOrNull()
            listOf("enabled=" + adapter.isEnabled + " bonded=" + bonded.size + " hidHostState=" + hidHost) +
                bonded.map { device ->
                    val deviceClass = device.bluetoothClass?.deviceClass ?: 0
                    val name = if (DiagnosticsFormat.mayNameBluetooth(deviceClass)) " '" + device.name + "'" else ""
                    "paired " + DiagnosticsFormat.bluetoothMajor(deviceClass) + " type=" + device.type + name
                }
        }.getOrElse { listOf("bluetooth read failed: " + it.javaClass.simpleName) }
    }

    private fun storageLines(): List<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return listOf("storage volumes need Android 7+")
        val volumes = getSystemService(StorageManager::class.java)?.storageVolumes.orEmpty()
        return listOf("volumes=${volumes.size}") +
            volumes.map { v ->
                "'" + v.getDescription(this) + "' removable=" + v.isRemovable +
                    " primary=" + v.isPrimary + " state=" + v.state
            }
    }

    private fun askBluetooth() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), REQUEST_BLUETOOTH)
        } else {
            refresh()
        }
    }

    private fun testFolderPicker() {
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQUEST_FOLDER)
            log("folder picker: opened")
        } catch (e: ActivityNotFoundException) {
            log("folder picker: no app handles it on this car")
        }
    }

    private fun countChildren(tree: Uri): Int? =
        runCatching {
            val treeId = DocumentsContract.getTreeDocumentId(tree)
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeId)
            contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)
                ?.use { it.count }
        }.getOrNull()

    /** Asks for game audio focus and plays a short tone, logging what the car answers. */
    private fun testAudioFocus() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val audioManager = getSystemService(AudioManager::class.java)
        val attributes =
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        val request =
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener({ change -> log("audio focus change: $change") }, main)
                .build()
        val result = audioManager.requestAudioFocus(request)
        val granted = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        log("audio focus request: " + if (granted) "granted" else "not granted ($result)")
        val track = toneTrack(attributes)
        track.play()
        main.postDelayed({
            track.release()
            audioManager.abandonAudioFocusRequest(request)
            log("audio focus released")
        }, TONE_MS.toLong() + 300)
    }

    private fun toneTrack(attributes: AudioAttributes): AudioTrack {
        val rate = 48_000
        val samples = ShortArray(rate * TONE_MS / 1000) { i -> (sin(2 * PI * 440 * i / rate) * 6000).toInt().toShort() }
        return AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(rate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * 2)
            .build()
            .apply { write(samples, 0, samples.size) }
    }

    private fun upload() {
        ReportUploader.setBaseUrl(this, serverField.text.toString())
        val base = ReportUploader.baseUrl(this)
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val lines = listOf("lemuroid-car diagnostics $stamp") + report()
        val copy = ReportUploader.saveCopy(this, lines, stamp)
        statusView.text = getString(R.string.car_diag_uploading)
        Thread {
            val result = ReportUploader.upload(base, lines)
            main.post {
                val outcome = result.fold({ it }, { it.message ?: it.javaClass.simpleName })
                statusView.text = getString(R.string.car_diag_upload_result, outcome, copy?.name ?: "-")
                log("upload: $outcome")
            }
        }.start()
    }

    private fun log(line: String) {
        val seconds = (SystemClock.elapsedRealtime() - startedAt) / 1000.0
        events.addLast(String.format(Locale.US, "%7.1fs ", seconds) + line)
        while (events.size > MAX_EVENTS) events.removeFirst()
        if (::eventsView.isInitialized) eventsView.text = events.toList().takeLast(SHOWN_EVENTS).joinToString("\n")
    }

    private fun usbDeviceFrom(intent: Intent): UsbDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }

    private fun text(
        value: String,
        size: Float,
    ): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setPadding(0, dp(8), 0, dp(4))
        }

    private fun button(
        label: String,
        onClick: () -> Unit,
    ): Button =
        Button(this).apply {
            text = label
            textSize = 18f
            isAllCaps = false
            setOnClickListener { onClick() }
        }

    private fun row(vararg buttons: Button): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START
            for (b in buttons) {
                addView(b, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
            }
        }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    private companion object {
        const val REQUEST_FOLDER = 1
        const val REQUEST_BLUETOOTH = 2
        const val MAX_EVENTS = 400
        const val SHOWN_EVENTS = 40
        const val TONE_MS = 1500

        val AXES =
            listOf(
                "X" to MotionEvent.AXIS_X,
                "Y" to MotionEvent.AXIS_Y,
                "Z" to MotionEvent.AXIS_Z,
                "RZ" to MotionEvent.AXIS_RZ,
                "HAT_X" to MotionEvent.AXIS_HAT_X,
                "HAT_Y" to MotionEvent.AXIS_HAT_Y,
                "LTRIGGER" to MotionEvent.AXIS_LTRIGGER,
                "RTRIGGER" to MotionEvent.AXIS_RTRIGGER,
                "BRAKE" to MotionEvent.AXIS_BRAKE,
                "GAS" to MotionEvent.AXIS_GAS,
            )
    }
}
