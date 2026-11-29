package com.connor.novaisland

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.RemoteInput
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class IslandService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var params: WindowManager.LayoutParams
    private var island: LinearLayout? = null
    private var expanded = false
    private var replyEditing = false
    private var replyInput: EditText? = null
    private var downY = 0f
    private var downX = 0f

    private var mediaController: MediaController? = null
    private var mediaTitle = ""
    private var mediaArtist = ""
    private var mediaAlbum = ""
    private var mediaArtwork: Bitmap? = null
    private var mediaDuration = 0L
    private var mediaPosition = 0L
    private var mediaPositionUpdatedAt = 0L
    private var mediaPlaying = false

    private var callState = TelephonyManager.CALL_STATE_IDLE
    private var callStartedAt = 0L
    private var telephony: TelephonyManager? = null
    private var phoneListener: PhoneStateListener? = null

    private var batteryLevel = -1
    private var charging = false
    private var chargeRemainingMs = -1L

    private var budsConnected = false
    private var budsName = "AirPods"
    private var budsAddress = ""
    private var budsOverall = -1
    private var budsLeft = -1
    private var budsRight = -1
    private var budsCase = -1
    private var budsPopupUntil = 0L
    private var budsAutoExpanded = false

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            if (!replyEditing) render()
            handler.postDelayed(this, 900L)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_BATTERY_CHANGED -> readPhoneBattery(intent)
                BluetoothDevice.ACTION_ACL_CONNECTED -> onBluetoothConnected(intent)
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> onBluetoothDisconnected(intent)
                BT_BATTERY_ACTION -> readBluetoothBattery(intent)
            }
            if (!replyEditing) render()
        }
    }

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        createForegroundNotification()
        registerSystemEvents()
        registerPhoneState()
        if (Settings.canDrawOverlays(this)) {
            createIsland()
            handler.post(ticker)
        } else {
            Toast.makeText(this, "Allow Nova Island to display over other apps first.", Toast.LENGTH_LONG).show()
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun createForegroundNotification() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Nova Island", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Keeps Nova Island live activities available"
                    setShowBadge(false)
                }
            )
            val note = Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Nova Island is active")
                .setContentText("Tap the pill to open your live controls.")
                .setOngoing(true)
                .build()
            startForeground(NOTIFICATION_ID, note)
        }
    }

    private fun registerSystemEvents() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BT_BATTERY_ACTION)
        }
        try {
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            else @Suppress("DEPRECATION") registerReceiver(receiver, filter)
        } catch (_: Exception) { }
        try {
            val sticky = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (sticky != null) readPhoneBattery(sticky)
        } catch (_: Exception) { }
    }

    private fun registerPhoneState() {
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return
        try {
            telephony = getSystemService(TELEPHONY_SERVICE) as TelephonyManager
            phoneListener = object : PhoneStateListener() {
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    if (state == TelephonyManager.CALL_STATE_OFFHOOK && callState != state) callStartedAt = SystemClock.elapsedRealtime()
                    if (state == TelephonyManager.CALL_STATE_IDLE) callStartedAt = 0L
                    callState = state
                    handler.post { if (!replyEditing) render() }
                }
            }
            @Suppress("DEPRECATION")
            telephony?.listen(phoneListener, PhoneStateListener.LISTEN_CALL_STATE)
        } catch (_: SecurityException) { }
    }

    private fun readPhoneBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        batteryLevel = if (level >= 0) (level * 100 / scale).coerceIn(0, 100) else -1
        val state = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        charging = state == BatteryManager.BATTERY_STATUS_CHARGING
        chargeRemainingMs = if (charging && Build.VERSION.SDK_INT >= 28) {
            try { (getSystemService(BATTERY_SERVICE) as BatteryManager).computeChargeTimeRemaining() } catch (_: Exception) { -1L }
        } else -1L
    }

    private fun readBluetoothBattery(intent: Intent) {
        val device = getBluetoothDevice(intent)
        val name = safeBluetoothName(device)
        if (!isTargetEarbud(name, device)) return
        budsConnected = true
        val overall = intent.getIntExtra(BT_BATTERY_EXTRA, -1)
        if (overall in 0..100) budsOverall = overall
        readSeparatedBuds(intent)
    }

    private fun onBluetoothConnected(intent: Intent) {
        val device = getBluetoothDevice(intent)
        val name = safeBluetoothName(device)
        if (!isTargetEarbud(name, device)) return
        budsConnected = true
        budsName = name.ifBlank { "AirPods" }
        budsAddress = try { device?.address.orEmpty() } catch (_: Exception) { "" }
        budsPopupUntil = SystemClock.elapsedRealtime() + BUDS_POPUP_MS
        budsAutoExpanded = !expanded
        expanded = true
        readSeparatedBuds(intent)
    }

    private fun onBluetoothDisconnected(intent: Intent) {
        val device = getBluetoothDevice(intent)
        val name = safeBluetoothName(device)
        val sameDevice = device != null && budsAddress.isNotBlank() && try { device.address == budsAddress } catch (_: Exception) { false }
        if (isTargetEarbud(name, device) || sameDevice) {
            budsConnected = false
            sharedBudsLeft = -1
            sharedBudsRight = -1
            sharedBudsCase = -1
            budsOverall = -1
            budsLeft = -1
            budsRight = -1
            budsCase = -1
        }
    }

    private fun isTargetEarbud(name: String, device: BluetoothDevice?): Boolean {
        return name.contains("airpods", true) || name.contains("beats", true) ||
            (name.isBlank() && device != null && budsAddress.isNotBlank() && safeAddress(device) == budsAddress)
    }

    private fun getBluetoothDevice(intent: Intent): BluetoothDevice? {
        return try {
            if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        } catch (_: Exception) { null }
    }

    private fun safeBluetoothName(device: BluetoothDevice?): String {
        if (device == null || checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return ""
        return try { device.name.orEmpty() } catch (_: Exception) { "" }
    }

    private fun safeAddress(device: BluetoothDevice): String {
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return ""
        return try { device.address.orEmpty() } catch (_: Exception) { "" }
    }

    private fun readSeparatedBuds(intent: Intent) {
        val extras = intent.extras ?: return
        for (key in extras.keySet()) {
            val lower = key.lowercase(Locale.ROOT)
            if (!lower.contains("batt")) continue
            val number = try { extras.get(key)?.toString()?.toIntOrNull() ?: -1 } catch (_: Exception) { -1 }
            if (number !in 0..100) continue
            when {
                lower.contains("left") -> budsLeft = number
                lower.contains("right") -> budsRight = number
                lower.contains("case") -> budsCase = number
                lower.contains("battery_level") || lower.endsWith("battery") -> budsOverall = number
            }
        }
    }

    private fun createIsland() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(7), dp(10), dp(7))
            background = pillBackground()
            clipToOutline = true
            elevation = dp(1).toFloat()
            isClickable = true
            setOnClickListener { toggleExpanded() }
            setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { downY = event.rawY; downX = event.rawX; false }
                    MotionEvent.ACTION_UP -> {
                        val dy = event.rawY - downY
                        val dx = event.rawX - downX
                        if (dy > dp(22) && abs(dy) > abs(dx)) { expanded = true; budsAutoExpanded = false; render(); true }
                        else if (dy < -dp(28) && expanded) { expanded = false; render(); true }
                        else false
                    }
                    else -> false
                }
            }
        }
        island = root
        params = makeParams()
        render()
        try { wm.addView(root, params) } catch (_: Exception) { island = null }
    }

    private fun makeParams(): WindowManager.LayoutParams {
        val p = WindowManager.LayoutParams(
            dp(72), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        p.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        // Align the capsule with the Galaxy A04s Infinity-V cutout, not below the status bar.
        p.y = cameraPillTop()
        if (Build.VERSION.SDK_INT >= 28) p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        return p
    }

    private fun statusBarOffset(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(24)
    }

    private fun cameraPillTop(): Int {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                val rect = wm.currentWindowMetrics.windowInsets.displayCutout?.boundingRects?.firstOrNull { it.top == 0 }
                if (rect != null) return max(0, rect.centerY() - dp(21))
            } catch (_: Exception) { }
        }
        return dp(1)
    }

    private fun pillBackground() = GradientDrawable().apply {
        // Pure black, no outline: it visually merges with the Galaxy A04s camera notch.
        setColor(Color.BLACK)
        cornerRadius = dp(30).toFloat()
    }

    private fun panelBackground() = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(Color.rgb(8, 9, 13), Color.BLACK)
    ).apply {
        cornerRadius = dp(29).toFloat()
        setStroke(dp(1), Color.rgb(31, 33, 40))
    }

    private fun toggleExpanded() {
        expanded = !expanded
        budsAutoExpanded = false
        replyEditing = false
        render()
    }

    private fun render() {
        val root = island ?: return
        loadMedia()
        if (budsAutoExpanded && SystemClock.elapsedRealtime() > budsPopupUntil) {
            expanded = false
            budsAutoExpanded = false
        }

        root.removeAllViews()
        root.orientation = LinearLayout.VERTICAL
        root.gravity = Gravity.CENTER
        replyInput = null

        if (expanded) {
            params.width = min(resources.displayMetrics.widthPixels - dp(24), dp(430))
            params.y = statusBarOffset() + dp(4)
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            root.background = panelBackground()
            root.setPadding(dp(16), dp(12), dp(16), dp(12))
            buildExpanded(root)
        } else {
            params.width = compactWidth()
            params.y = cameraPillTop()
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            root.background = pillBackground()
            root.setPadding(dp(10), dp(7), dp(10), dp(7))
            buildCompact(root)
        }
        try { wm.updateViewLayout(root, params) } catch (_: Exception) { }
    }

    private fun compactWidth(): Int {
        return when {
            mediaPlaying && mediaTitle.isNotBlank() -> dp(126)
            callState != TelephonyManager.CALL_STATE_IDLE -> dp(104)
            charging -> dp(92)
            latestTitle.isNotBlank() && !latestPackage.contains("spotify", true) -> dp(124)
            else -> dp(72)
        }
    }

    private fun buildCompact(root: LinearLayout) {
        root.minimumHeight = dp(28)
        root.setPadding(if (mediaPlaying) dp(7) else dp(3), dp(3), if (mediaPlaying) dp(9) else dp(3), dp(3))

        // Idle means genuinely empty: no face graphic, no permanent dot, no stale album art.
        when {
            mediaPlaying && mediaTitle.isNotBlank() -> {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                if (mediaArtwork != null) {
                    row.addView(ImageView(this).apply {
                        setImageBitmap(mediaArtwork)
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        clipToOutline = true
                        background = rounded(Color.BLACK, 7)
                    }, LinearLayout.LayoutParams(dp(25), dp(25)))
                }
                val title = TextView(this).apply {
                    text = mediaTitle
                    textSize = 10f
                    setTextColor(Color.WHITE)
                    typeface = Typeface.DEFAULT_BOLD
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(dp(7), 0, dp(6), 0)
                }
                row.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(MiniWaveform(this), LinearLayout.LayoutParams(dp(18), dp(22)))
                root.addView(row)
            }
            callState == TelephonyManager.CALL_STATE_RINGING ||
                callState == TelephonyManager.CALL_STATE_OFFHOOK -> {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                }
                row.addView(TextView(this).apply {
                    text = "☎"
                    textSize = 15f
                    setTextColor(Color.WHITE)
                })
                row.addView(TextView(this).apply {
                    text = if (callState == TelephonyManager.CALL_STATE_RINGING) "Incoming call" else callDuration()
                    textSize = 10f
                    setTextColor(Color.WHITE)
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(dp(6), 0, 0, 0)
                })
                root.addView(row)
            }
            charging -> {
                root.addView(TextView(this).apply {
                    text = "ϟ " + batteryLevel.coerceAtLeast(0) + "%"
                    textSize = 11f
                    setTextColor(Color.rgb(135, 225, 181))
                    typeface = Typeface.DEFAULT_BOLD
                })
            }
            latestTitle.isNotBlank() && !latestPackage.contains("spotify", true) -> {
                root.addView(TextView(this).apply {
                    text = "•  " + latestTitle.take(18)
                    textSize = 10f
                    setTextColor(Color.WHITE)
                    typeface = Typeface.DEFAULT_BOLD
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                })
            }
            // Nothing active: keep only the empty black camera capsule.
        }
        root.contentDescription = when {
            mediaPlaying -> "Playing " + mediaTitle + ". Tap or pull down for controls."
            callState != TelephonyManager.CALL_STATE_IDLE -> "Phone call. Tap to expand."
            charging -> "Charging. Tap to expand."
            else -> "Nova Island. Empty. Tap or pull down to expand."
        }
    }

    private fun buildExpanded(root: LinearLayout) {
        if (mediaTitle.isNotBlank() && mediaPlaying) {
            buildMusic(root)
        } else {
            addLine(root, activityTitle(), activitySubtitle(), 17f)
        }

        if (callState == TelephonyManager.CALL_STATE_RINGING || callState == TelephonyManager.CALL_STATE_OFFHOOK) {
            divider(root)
            addLabel(root, "PHONE")
            addLine(root, if (callState == TelephonyManager.CALL_STATE_RINGING) "Incoming call" else "Call in progress", callDuration(), 12f)
        }

        // Battery intentionally appears only while the phone is charging.
        if (charging) {
            divider(root)
            addLabel(root, "CHARGING")
            addLine(root, batteryLevel.toString() + "% battery", if (chargeRemainingMs > 0) formatDuration(chargeRemainingMs) + " until full" else "Charging", 12f)
        }

        if (budsConnected) buildBuds(root)

        if (latestTitle.isNotBlank()) {
            divider(root)
            addLabel(root, if (latestReplyAction != null) "MESSAGE" else "NOTIFICATION")
            addLine(root, latestTitle, latestText, 12f)
            if (latestReplyAction != null) buildReply(root)
        }

        root.addView(TextView(this).apply {
            text = "Tap to close  ·  swipe up to shrink"
            textSize = 9f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(93, 97, 108))
            setPadding(0, dp(10), 0, 0)
        })
    }

    private fun buildMusic(root: LinearLayout) {
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (mediaArtwork != null) {
            top.addView(ImageView(this).apply {
                setImageBitmap(mediaArtwork)
                scaleType = ImageView.ScaleType.CENTER_CROP
                clipToOutline = true
                background = rounded(Color.rgb(26, 29, 38), 12)
                elevation = dp(5).toFloat()
            }, LinearLayout.LayoutParams(dp(78), dp(78)))
        } else {
            top.addView(TextView(this).apply {
                text = "♫"; textSize = 34f; gravity = Gravity.CENTER
                setTextColor(Color.rgb(188, 156, 255))
                background = rounded(Color.rgb(38, 30, 55), 12)
            }, LinearLayout.LayoutParams(dp(78), dp(78)))
        }
        val details = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(13), 0, 0, 0) }
        details.addView(text(mediaTitle, 19f, Color.WHITE, true))
        details.addView(text(mediaArtist.ifBlank { "Unknown artist" }, 13f, Color.rgb(167, 169, 180), false))
        if (mediaAlbum.isNotBlank()) details.addView(text(mediaAlbum, 10f, Color.rgb(110, 115, 130), false))
        top.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(top)

        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(5)) }
        mediaButton(controls, "◀|", dp(42)) { safeMedia { mediaController?.transportControls?.skipToPrevious() } }
        mediaButton(controls, if (mediaPlaying) "Ⅱ" else "▶", dp(52), true) {
            safeMedia {
                if (mediaPlaying) mediaController?.transportControls?.pause() else mediaController?.transportControls?.play()
            }
        }
        mediaButton(controls, "|▶", dp(42)) { safeMedia { mediaController?.transportControls?.skipToNext() } }
        root.addView(controls)

        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            val pos = currentPosition()
            progress = if (mediaDuration > 0L) ((pos * 1000L) / mediaDuration).toInt().coerceIn(0, 1000) else 0
            progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(233, 234, 239))
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.rgb(56, 58, 66))
        }
        root.addView(bar, LinearLayout.LayoutParams(-1, dp(3)).apply { topMargin = dp(5) })
        val times = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        times.addView(text(formatTime(currentPosition()), 10f, Color.rgb(190, 191, 200), false), LinearLayout.LayoutParams(0, -2, 1f))
        times.addView(text(formatTime(mediaDuration), 10f, Color.rgb(190, 191, 200), false))
        root.addView(times)
    }

    private fun buildBuds(root: LinearLayout) {
        if (sharedBudsLeft in 0..100) budsLeft = sharedBudsLeft
        if (sharedBudsRight in 0..100) budsRight = sharedBudsRight
        if (sharedBudsCase in 0..100) budsCase = sharedBudsCase
        divider(root)
        addLabel(root, "ACCESSORY CONNECTED")
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(text("◉", 20f, Color.WHITE, true), LinearLayout.LayoutParams(dp(28), dp(30)))
        row.addView(text(budsName, 14f, Color.WHITE, true), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(text("CONNECTED", 8f, Color.rgb(60, 218, 143), true))
        root.addView(row)
        val split = budsLeft in 0..100 || budsRight in 0..100 || budsCase in 0..100
        if (split) {
            val cells = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(7), 0, 0) }
            addBatteryCell(cells, "LEFT", budsLeft)
            addBatteryCell(cells, "RIGHT", budsRight)
            addBatteryCell(cells, "CASE", budsCase)
            root.addView(cells)
        } else {
            val display = if (budsOverall in 0..100) budsOverall.toString() + "%" else "Not provided by accessory"
            addLine(root, "Battery: " + display, "Separate left / right / case levels depend on earbud firmware support.", 10f)
        }
    }

    private fun addBatteryCell(parent: LinearLayout, name: String, value: Int) {
        val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        cell.addView(text(name, 9f, Color.rgb(130, 135, 150), true))
        cell.addView(text(if (value in 0..100) value.toString() + "%" else "—", 16f, Color.WHITE, true))
        parent.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
    }

    private fun buildReply(root: LinearLayout) {
        val input = EditText(this).apply {
            hint = "Quick reply…"; textSize = 12f; setSingleLine(true)
            setTextColor(Color.WHITE); setHintTextColor(Color.rgb(120, 125, 139))
            background = rounded(Color.rgb(22, 24, 31), 12)
            setPadding(dp(11), dp(7), dp(11), dp(7))
            setOnFocusChangeListener { _, focus -> if (focus) setFocusableOverlay(true) }
        }
        root.addView(input, LinearLayout.LayoutParams(-1, dp(40)).apply { topMargin = dp(7) })
        replyInput = input
        val send = TextView(this).apply {
            text = "Send reply"; gravity = Gravity.CENTER; textSize = 11f
            typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.BLACK)
            background = rounded(Color.rgb(174, 152, 255), 11)
            setOnClickListener { sendReply(input.text.toString()) }
        }
        root.addView(send, LinearLayout.LayoutParams(-2, dp(34)).apply { topMargin = dp(5) })
    }

    private fun setFocusableOverlay(focusable: Boolean) {
        replyEditing = focusable
        params.flags = if (focusable) params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
            else params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        try { island?.let { wm.updateViewLayout(it, params) } } catch (_: Exception) { }
    }

    private fun sendReply(message: String) {
        val clean = message.trim()
        val action = latestReplyAction
        val inputs = action?.remoteInputs
        if (clean.isEmpty() || action == null || inputs.isNullOrEmpty()) {
            Toast.makeText(this, "This notification does not support a text reply.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val input = inputs.firstOrNull { it.allowFreeFormInput } ?: return
            val fill = Intent()
            RemoteInput.addResultsToIntent(inputs, fill, Bundle().apply { putCharSequence(input.resultKey, clean) })
            action.actionIntent.send(this, 0, fill)
            replyEditing = false
            setFocusableOverlay(false)
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(replyInput?.windowToken, 0)
            Toast.makeText(this, "Reply sent.", Toast.LENGTH_SHORT).show()
            render()
        } catch (_: Exception) {
            replyEditing = false
            setFocusableOverlay(false)
            Toast.makeText(this, "Could not send reply. Open the original notification.", Toast.LENGTH_LONG).show()
        }
    }

    private fun mediaButton(parent: LinearLayout, symbol: String, size: Int, main: Boolean = false, action: () -> Unit) {
        val button = TextView(this).apply {
            text = symbol; gravity = Gravity.CENTER
            textSize = if (main) 22f else 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (main) Color.BLACK else Color.WHITE)
            background = rounded(if (main) Color.rgb(235, 236, 241) else Color.TRANSPARENT, 28)
            setOnClickListener { action(); handler.postDelayed({ if (!replyEditing) render() }, 300L) }
        }
        parent.addView(button, LinearLayout.LayoutParams(size, size).apply {
            leftMargin = dp(11); rightMargin = dp(11)
        })
    }

    private fun divider(root: LinearLayout) {
        root.addView(View(this).apply { setBackgroundColor(Color.rgb(34, 36, 44)) },
            LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(9); bottomMargin = dp(7) })
    }

    private fun addLabel(root: LinearLayout, value: String) {
        root.addView(text(value, 9f, Color.rgb(101, 205, 227), true), topMargin(4))
    }

    private fun addLine(root: LinearLayout, title: String, subtitle: String, size: Float) {
        root.addView(text(title, size, Color.WHITE, true), topMargin(4))
        if (subtitle.isNotBlank()) root.addView(text(subtitle, 10f, Color.rgb(157, 161, 175), false), topMargin(2))
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean): TextView {
        return TextView(this).apply {
            text = value; textSize = size; setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(1), 0, dp(1))
        }
    }

    private fun topMargin(value: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(value) }
    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }

    private fun activityTitle(): String {
        return when {
            callState == TelephonyManager.CALL_STATE_RINGING -> "Incoming call"
            callState == TelephonyManager.CALL_STATE_OFFHOOK -> "Call in progress"
            latestTitle.isNotBlank() -> latestTitle
            charging -> "Charging " + batteryLevel + "%"
            else -> "Nothing active"
        }
    }

    private fun activitySubtitle(): String {
        return when {
            callState == TelephonyManager.CALL_STATE_OFFHOOK -> callDuration()
            latestText.isNotBlank() -> latestText
            charging -> "Battery is charging"
            else -> "Your island is ready when something happens"
        }
    }

    private fun loadMedia() {
        try {
            val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val sessions = manager.getActiveSessions(ComponentName(this, IslandNotificationListener::class.java))
            val selected = sessions.firstOrNull { it.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING }
                ?: sessions.firstOrNull { it.playbackState?.state == android.media.session.PlaybackState.STATE_BUFFERING }
                ?: sessions.firstOrNull { it.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty().isNotBlank() }
            mediaController = selected
            mediaPackage = selected?.packageName.orEmpty()
            // A media session is shown as a player, never duplicated as a notification.
            if (mediaPackage.isNotBlank() && latestPackage == mediaPackage) {
                latestTitle = ""
                latestText = ""
                latestCategory = ""
                latestPackage = ""
                latestKey = ""
                latestReplyAction = null
            }
            val data = selected?.metadata
            mediaTitle = data?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
            mediaArtist = data?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: data?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST).orEmpty()
            mediaAlbum = data?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty()
            mediaArtwork = data?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: data?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: data?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            mediaDuration = data?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
            val playback = selected?.playbackState
            mediaPlaying = playback?.state == android.media.session.PlaybackState.STATE_PLAYING ||
                playback?.state == android.media.session.PlaybackState.STATE_BUFFERING
            mediaPosition = playback?.position ?: 0L
            mediaPositionUpdatedAt = playback?.lastPositionUpdateTime ?: SystemClock.elapsedRealtime()
        } catch (_: SecurityException) {
            mediaController = null; mediaPackage = ""; mediaTitle = ""; mediaArtist = ""; mediaAlbum = ""; mediaArtwork = null; mediaPlaying = false
        } catch (_: Exception) { mediaController = null; mediaPackage = ""; mediaPlaying = false }
    }

    private fun currentPosition(): Long {
        if (!mediaPlaying) return mediaPosition.coerceAtLeast(0L)
        return (mediaPosition + SystemClock.elapsedRealtime() - mediaPositionUpdatedAt)
            .coerceIn(0L, mediaDuration.takeIf { it > 0 } ?: Long.MAX_VALUE)
    }

    private fun formatTime(ms: Long): String {
        val sec = ms.coerceAtLeast(0L) / 1000L
        return String.format(Locale.getDefault(), "%d:%02d", sec / 60L, sec % 60L)
    }

    private fun formatDuration(ms: Long): String {
        val minutes = ms.coerceAtLeast(0L) / 60000L
        return if (minutes >= 60L) (minutes / 60L).toString() + "h " + (minutes % 60L) + "m" else minutes.toString() + " min"
    }

    private fun callDuration(): String {
        if (callStartedAt <= 0L) return "Connecting…"
        val sec = (SystemClock.elapsedRealtime() - callStartedAt) / 1000L
        return String.format(Locale.getDefault(), "%02d:%02d", sec / 60L, sec % 60L)
    }

    private fun safeMedia(action: () -> Unit) {
        try { action() } catch (_: Exception) { Toast.makeText(this, "Music control unavailable for this player.", Toast.LENGTH_SHORT).show() }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try { unregisterReceiver(receiver) } catch (_: Exception) { }
        try {
            @Suppress("DEPRECATION")
            telephony?.listen(phoneListener, PhoneStateListener.LISTEN_NONE)
        } catch (_: Exception) { }
        try { island?.let { wm.removeView(it) } } catch (_: Exception) { }
        island = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private class MiniWaveform(context: Context) : View(context) {
        private val density = context.resources.displayMetrics.density
        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(210, 213, 222)
            strokeWidth = 1.8f * density
            strokeCap = android.graphics.Paint.Cap.ROUND
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val heights = floatArrayOf(0.35f, 0.75f, 0.48f, 0.95f, 0.55f)
            val center = height / 2f
            val step = width.toFloat() / (heights.size + 1)
            heights.forEachIndexed { index, amount ->
                val bar = amount * height * 0.72f
                val x = (index + 1) * step
                canvas.drawLine(x, center - bar / 2f, x, center + bar / 2f, paint)
            }
        }
    }

    companion object {
        const val ACTION_STOP = "com.connor.novaisland.STOP"
        private const val CHANNEL_ID = "nova_live"
        private const val NOTIFICATION_ID = 42
        private const val BUDS_POPUP_MS = 6500L
        private const val BT_BATTERY_ACTION = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        private const val BT_BATTERY_EXTRA = "android.bluetooth.device.extra.BATTERY_LEVEL"

        @Volatile var mediaPackage = ""
        @Volatile var latestTitle = ""
        @Volatile var latestText = ""
        @Volatile var latestCategory = ""
        @Volatile var latestPackage = ""
        @Volatile var latestKey = ""
        @Volatile var latestReplyAction: Notification.Action? = null
        @Volatile var sharedBudsLeft: Int = -1
        @Volatile var sharedBudsRight: Int = -1
        @Volatile var sharedBudsCase: Int = -1
    }
}
