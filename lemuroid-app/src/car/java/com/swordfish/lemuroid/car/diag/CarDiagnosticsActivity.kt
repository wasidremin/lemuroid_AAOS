package com.swordfish.lemuroid.car.diag

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.input.InputManager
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
 * app-wide event log ([CarEventLog], kept since the app started). "Find controllers" pairs a
 * Bluetooth pad from here, because GM's Bluetooth settings only offer to pair a phone (owner,
 * 2026-12-18). Upload sends the report to the owner's log server; a copy stays in the app's files.
 */
class CarDiagnosticsActivity : Activity(), FullWindowActivity {
    private val main = Handler(Looper.getMainLooper())

    private lateinit var reportView: TextView
    private lateinit var eventsView: TextView
    private lateinit var statusView: TextView
    private lateinit var serverField: EditText
    private lateinit var foundList: LinearLayout

    // Addresses stay in memory only, to tell devices apart; they never reach the log.
    private val seen = mutableSetOf<String>()
    private var pairingAddress: String? = null

    // The car sends DISCOVERY_FINISHED several times per cancel (car, 2026-12-18): log it once.
    private var scanning = false

    private val lastAxes = mutableMapOf<String, Float>()

    private val inputListener =
        object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) = refresh()

            override fun onInputDeviceRemoved(deviceId: Int) = refresh()

            override fun onInputDeviceChanged(deviceId: Int) {}
        }

    private val usbReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                refresh()
            }
        }

    private val bluetoothReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) = onBluetoothEvent(intent)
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
        val bluetoothFilter =
            IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_FOUND)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
                addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                addAction(HID_HOST_STATE_CHANGED)
                addAction(BluetoothDevice.ACTION_PAIRING_REQUEST)
            }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(usbReceiver, filter, Context.RECEIVER_EXPORTED)
            registerReceiver(bluetoothReceiver, bluetoothFilter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(usbReceiver, filter)
            registerReceiver(bluetoothReceiver, bluetoothFilter)
        }
        reportView.post { refresh() }
    }

    @SuppressLint("MissingPermission")
    override fun onDestroy() {
        getSystemService(InputManager::class.java).unregisterInputDeviceListener(inputListener)
        unregisterReceiver(usbReceiver)
        unregisterReceiver(bluetoothReceiver)
        if (hasBluetoothScan()) runCatching { bluetoothAdapter()?.cancelDiscovery() }
        super.onDestroy()
    }

    // Lifecycle lines (the drive-block test) come from CarEventLog; this only redraws them.
    override fun onResume() {
        super.onResume()
        showEvents()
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
        if (requestCode == REQUEST_BLUETOOTH || requestCode == REQUEST_SCAN) {
            val answers =
                permissions.indices.joinToString(" ") { i ->
                    permissions[i].substringAfterLast('.') + "=" +
                        if (grantResults.getOrNull(i) == PackageManager.PERMISSION_GRANTED) "granted" else "denied"
                }
            log("bluetooth permission: $answers")
            refresh()
            if (requestCode == REQUEST_SCAN && hasBluetoothScan()) findControllers()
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
                button(getString(R.string.car_diag_find_controllers)) { findControllers() },
                button(getString(R.string.car_diag_folder)) { testFolderPicker() },
                button(getString(R.string.car_diag_audio)) { testAudioFocus() },
            ),
        )
        column.addView(text(getString(R.string.car_diag_found), 16f))
        foundList =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }
        column.addView(foundList)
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
        showEvents()
    }

    private fun showEvents() {
        if (::eventsView.isInitialized) eventsView.text = CarEventLog.recent(SHOWN_EVENTS).joinToString("\n")
    }

    /** The full report: a fresh snapshot of every section, then the app-wide event log. */
    private fun report(): List<String> =
        snapshot() + listOf("--- events since the app started (oldest first)") + CarEventLog.recent(REPORT_EVENTS)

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
        return listOf("controllers=$controllers of ${devices.size} devices") + devices.map(CarEventLog::describeInput)
    }

    private fun usbLines(): List<String> {
        val devices = getSystemService(UsbManager::class.java)?.deviceList?.values.orEmpty()
        return listOf("usb devices=${devices.size}") + devices.map(CarEventLog::describeUsb)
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
        return listOf("volumes=${volumes.size}") + volumes.map { CarEventLog.describeVolume(this, it) }
    }

    private fun askBluetooth() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            requestPermissions(BLUETOOTH_PERMISSIONS, REQUEST_BLUETOOTH)
        } else {
            refresh()
        }
    }

    private fun bluetoothAdapter(): BluetoothAdapter? = getSystemService(BluetoothManager::class.java)?.adapter

    private fun hasBluetoothScan(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            BLUETOOTH_PERMISSIONS.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /**
     * Scans for nearby Bluetooth devices and offers to pair controllers. Also asks the system for
     * the HID host profile, the part of Android's Bluetooth that turns a paired pad into an input
     * device: if it never answers, this car cannot use Bluetooth controllers at all.
     */
    @SuppressLint("MissingPermission")
    private fun findControllers() {
        if (!hasBluetoothScan()) {
            requestPermissions(BLUETOOTH_PERMISSIONS, REQUEST_SCAN)
            return
        }
        val adapter = bluetoothAdapter()
        if (adapter == null) {
            log("find controllers: no bluetooth adapter")
            return
        }
        if (!adapter.isEnabled) log("find controllers: bluetooth is off")
        checkHidHost(adapter)
        if (adapter.isDiscovering) adapter.cancelDiscovery()
        val started = runCatching { adapter.startDiscovery() }
        val outcome = started.fold({ if (it) "started" else "refused" }, { "failed: " + it.javaClass.simpleName })
        log("find controllers: discovery $outcome")
    }

    @SuppressLint("MissingPermission")
    private fun checkHidHost(adapter: BluetoothAdapter) {
        var answered = false
        val listener =
            object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(
                    profile: Int,
                    proxy: BluetoothProfile,
                ) {
                    answered = true
                    val connected = runCatching { proxy.connectedDevices.size }.getOrNull()
                    log("hid host profile: available, connected devices=$connected")
                    adapter.closeProfileProxy(HID_HOST, proxy)
                }

                override fun onServiceDisconnected(profile: Int) {}
            }
        val asked = runCatching { adapter.getProfileProxy(this, listener, HID_HOST) }.getOrDefault(false)
        if (!asked) {
            log("hid host profile: not supported (proxy refused)")
            return
        }
        main.postDelayed({ if (!answered) log("hid host profile: no answer after 5 s") }, 5_000)
    }

    @SuppressLint("MissingPermission")
    private fun onBluetoothEvent(intent: Intent) {
        val device = bluetoothDeviceFrom(intent)
        val deviceClass = device?.let { runCatching { it.bluetoothClass?.deviceClass }.getOrNull() } ?: 0
        val label = device?.let { describeBluetooth(it, deviceClass) } ?: "?"
        when (intent.action) {
            BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                scanning = true
                log("discovery: scanning")
            }
            BluetoothAdapter.ACTION_DISCOVERY_FINISHED ->
                if (scanning) {
                    scanning = false
                    log("discovery: finished, " + seen.size + " devices seen")
                }
            BluetoothDevice.ACTION_FOUND -> if (device != null) onFound(device, deviceClass, label)
            BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                val from = intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, -1)
                val to = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1)
                // The reason is a hidden extra; it says why a pairing fell back to none.
                val reason = intent.getIntExtra(EXTRA_UNBOND_REASON, -1)
                val why = if (to == BluetoothDevice.BOND_NONE) ", " + DiagnosticsFormat.unbondReason(reason) else ""
                val change = DiagnosticsFormat.bondState(from) + " -> " + DiagnosticsFormat.bondState(to)
                log("bond $label: $change$why")
                refresh()
            }
            BluetoothDevice.ACTION_PAIRING_REQUEST -> if (device != null) onPairingRequest(device, intent, label)
            BluetoothDevice.ACTION_ACL_CONNECTED -> log("link up: $label")
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> log("link down: $label")
            HID_HOST_STATE_CHANGED -> {
                val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
                log("hid host $label: " + DiagnosticsFormat.profileState(state))
            }
        }
    }

    /**
     * Logs which pairing method the device asks for. The 252002 car report showed the Stratus Duo
     * connect, stay at "bonding" for about 35 s and fall back to none (2026-12-18), as if a
     * confirmation was never answered. A legacy PIN request from a device the driver tapped Pair
     * on gets the usual controller PIN, 0000; any other method needs the system's own dialog.
     */
    @SuppressLint("MissingPermission")
    private fun onPairingRequest(
        device: BluetoothDevice,
        intent: Intent,
        label: String,
    ) {
        val variant = intent.getIntExtra(BluetoothDevice.EXTRA_PAIRING_VARIANT, -1)
        log("pairing request $label: " + DiagnosticsFormat.pairingVariant(variant))
        if (variant == BluetoothDevice.PAIRING_VARIANT_PIN && device.address == pairingAddress) {
            val set = runCatching { device.setPin("0000".toByteArray()) }
            val outcome = set.fold({ if (it) "sent" else "refused" }, { "failed: " + it.javaClass.simpleName })
            log("pairing pin 0000: $outcome")
        }
        if (variant == PAIRING_VARIANT_CONSENT && device.address == pairingAddress) {
            openSystemPairingScreen(intent)
        }
    }

    /**
     * A consent request needs the system's "Pair with…?" question: only a privileged app may answer
     * it. GM's car never shows it, so pairing fails with "auth failed" after 30 s (252003 report,
     * 2026-12-18). Try opening the system's pairing screen ourselves and log what the car has.
     */
    private fun openSystemPairingScreen(request: Intent) {
        val screen =
            Intent(BluetoothDevice.ACTION_PAIRING_REQUEST).apply {
                request.extras?.let { putExtras(it) }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        val handlers =
            runCatching {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(screen, 0).map {
                    val info = it.activityInfo
                    info.packageName + "/" + info.name.substringAfterLast('.') + " exported=" + info.exported +
                        " permission=" + (info.permission ?: "none")
                }
            }.getOrElse { listOf("query failed: " + it.javaClass.simpleName) }
        log("system pairing screens: " + if (handlers.isEmpty()) "none" else handlers.joinToString("; "))
        val opened = runCatching { startActivity(screen) }
        log("system pairing screen: " + opened.fold({ "opened" }, { "failed: " + it.javaClass.simpleName }))
    }

    @SuppressLint("MissingPermission")
    private fun onFound(
        device: BluetoothDevice,
        deviceClass: Int,
        label: String,
    ) {
        if (!seen.add(device.address)) return
        log("found $label type=" + device.type)
        if (!DiagnosticsFormat.mayOfferPairing(deviceClass)) return
        val shownName = runCatching { device.name }.getOrNull() ?: getString(R.string.car_diag_unnamed)
        val pair =
            button(getString(R.string.car_diag_pair)) {
                runCatching { bluetoothAdapter()?.cancelDiscovery() }
                pairingAddress = device.address
                val asked = runCatching { device.createBond() }
                val outcome =
                    asked.fold({ if (it) "requested" else "refused" }, { "failed: " + it.javaClass.simpleName })
                log("pair $label: $outcome")
            }
        val row = row(pair)
        row.addView(text("$shownName  (" + DiagnosticsFormat.bluetoothMajor(deviceClass) + ")", 16f))
        foundList.addView(row)
    }

    // Only a peripheral's name goes in the log (DiagnosticsFormat.mayNameBluetooth).
    @SuppressLint("MissingPermission")
    private fun describeBluetooth(
        device: BluetoothDevice,
        deviceClass: Int,
    ): String {
        val name =
            if (DiagnosticsFormat.mayNameBluetooth(deviceClass)) {
                runCatching { device.name }.getOrNull()?.let { " '$it'" }.orEmpty()
            } else {
                ""
            }
        return DiagnosticsFormat.bluetoothMajor(deviceClass) + name
    }

    private fun bluetoothDeviceFrom(intent: Intent): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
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
        CarEventLog.log(line)
        showEvents()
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
        const val REQUEST_SCAN = 3
        const val SHOWN_EVENTS = 40
        const val REPORT_EVENTS = 1500

        // BluetoothProfile.HID_HOST and its broadcast are hidden constants; the values are stable
        // since Android 4 (BluetoothProfile.java, BluetoothHidHost.java).
        const val HID_HOST = 4
        const val HID_HOST_STATE_CHANGED = "android.bluetooth.input.profile.action.CONNECTION_STATE_CHANGED"

        // BluetoothDevice.EXTRA_REASON, hidden; values are the UNBOND_REASON_* constants.
        const val EXTRA_UNBOND_REASON = "android.bluetooth.device.extra.REASON"

        // BluetoothDevice.PAIRING_VARIANT_CONSENT, hidden.
        const val PAIRING_VARIANT_CONSENT = 3

        val BLUETOOTH_PERMISSIONS =
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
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
