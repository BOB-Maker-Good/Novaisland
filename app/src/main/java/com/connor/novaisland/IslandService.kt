package com.connor.novaisland

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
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
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class IslandService : Service() {
    private lateinit var windowManager: WindowManager
    private lateinit var windowParams: WindowManager.LayoutParams
    private var island: LinearLayout? = null
    private var expanded = false
    private var replyEditing = false
    private var replyInput: EditText? = null
    private var mediaController: MediaController? = null
    private var mediaTitle = ""
    private var mediaArtist = ""
    private var mediaAlbum = ""
    private var mediaArtwork: android.graphics.Bitmap? = null
    private var callState = TelephonyManager.CALL_STATE_IDLE
    private var callStartedAt = 0L
    private var telephonyManager: TelephonyManager? = null
    private var phoneListener: PhoneStateListener? = null
    private val handler = Handler(Looper.getMainLooper())

    private val refreshTask = object : Runnable {
        override fun run() {
            if (!replyEditing) render()
            handler.postDelayed(this, 1800L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createForegroundNotification()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        registerPhoneState()
        if (Settings.canDrawOverlays(this)) {
            createIsland()
            handler.post(refreshTask)
        } else {
            stopSelf()
        }
    }

    private fun createForegroundNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel("nova_live", "Nova Island", NotificationManager.IMPORTANCE_LOW)
            )
            val note = Notification.Builder(this, "nova_live")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Nova Island is running")
                .setContentText("Tap the floating pill to expand it.")
                .setOngoing(true)
                .build()
            startForeground(42, note)
        }
    }

    private fun registerPhoneState() {
        if (Build.VERSION.SDK_INT >= 23 &&
            checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return

        try {
            telephonyManager = getSystemService(TELEPHONY_SERVICE) as TelephonyManager
            phoneListener = object : PhoneStateListener() {
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    callState = state
                    if (state == TelephonyManager.CALL_STATE_OFFHOOK && callStartedAt == 0L) {
                        callStartedAt = SystemClock.elapsedRealtime()
                    }
                    if (state == TelephonyManager.CALL_STATE_IDLE) callStartedAt = 0L
                    handler.post { if (!replyEditing) render() }
                }
            }
            @Suppress("DEPRECATION")
            telephonyManager?.listen(phoneListener, PhoneStateListener.LISTEN_CALL_STATE)
        } catch (_: SecurityException) {
            callState = TelephonyManager.CALL_STATE_IDLE
        }
    }

    private fun createIsland() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(15), dp(10), dp(15), dp(10))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(20, 28, 43), Color.rgb(7, 10, 17))
            ).apply {
                cornerRadius = dp(30).toFloat()
                setStroke(dp(1), Color.rgb(53, 70, 96))
            }
            elevation = dp(12).toFloat()
            isClickable = true
            contentDescription = "Nova Island live activity. Double tap to expand."
            setOnClickListener {
                expanded = !expanded
                replyEditing = false
                render()
            }
        }
        island = root

        val statusBarId = resources.getIdentifier("status_bar_height", "dimen", "android")
        val statusBarHeight = if (statusBarId > 0) resources.getDimensionPixelSize(statusBarId) else dp(26)
        windowParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = statusBarHeight + dp(5)
        }

        render()
        windowManager.addView(root, windowParams)
    }

    private data class DisplayState(
        val icon: String,
        val title: String,
        val detail: String,
        val kind: String
    )

    private fun chooseDisplayState(charging: Boolean, batteryLevel: Int): DisplayState {
        when (callState) {
            TelephonyManager.CALL_STATE_RINGING ->
                return DisplayState("☎", "Incoming call", "Your phone is ringing", "call")
            TelephonyManager.CALL_STATE_OFFHOOK ->
                return DisplayState("☎", "Call in progress", "Duration  " + callDuration(), "call")
        }

        if (IslandService.latestTitle.isNotBlank() &&
            (IslandService.latestCategory == Notification.CATEGORY_MESSAGE ||
             IslandService.latestCategory == "msg" ||
             IslandService.latestCategory == Notification.CATEGORY_EMAIL)
        ) {
            return DisplayState("✉", IslandService.latestTitle, IslandService.latestText, "message")
        }

        if (mediaTitle.isNotBlank() && mediaController != null) {
            val state = mediaController?.playbackState?.state
            if (state == android.media.session.PlaybackState.STATE_PLAYING ||
                state == android.media.session.PlaybackState.STATE_BUFFERING ||
                state == android.media.session.PlaybackState.STATE_CONNECTING
            ) {
                return DisplayState("♫", mediaTitle, mediaArtist, "media")
            }
        }

        if (charging) {
            return DisplayState("⚡", "Charging · " + batteryLevel + "%", "Battery is charging", "battery")
        }

        if (IslandService.latestTitle.isNotBlank()) {
            return DisplayState("●", IslandService.latestTitle, IslandService.latestText, "notification")
        }

        if (mediaTitle.isNotBlank()) {
            return DisplayState("♫", mediaTitle, mediaArtist, "media")
        }

        return DisplayState("✦", "Nova Island", "Tap to expand", "idle")
    }

    private fun loadMediaSession() {
        mediaController = null
        mediaTitle = ""
        mediaArtist = ""
        mediaAlbum = ""
        mediaArtwork = null
        try {
            val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val sessions: List<MediaController> = manager.getActiveSessions(
                ComponentName(this, IslandNotificationListener::class.java)
            )
            val selected = sessions.firstOrNull {
                val state = it.playbackState?.state
                state == android.media.session.PlaybackState.STATE_PLAYING ||
                    state == android.media.session.PlaybackState.STATE_BUFFERING
            } ?: sessions.firstOrNull { it.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty().isNotBlank() }

            if (selected != null) {
                mediaController = selected
                val metadata = selected.metadata
                mediaTitle = metadata?.getString(MediaSession.Metadata.METADATA_KEY_TITLE).orEmpty()
                mediaArtist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST).orEmpty()
                mediaAlbum = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty()
                mediaArtwork = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                    ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            }
        } catch (_: SecurityException) {
            // Notification access has not been granted yet.
        } catch (_: Exception) {
            // A media app can disappear while sessions are being read.
        }
    }

    private fun render() {
        val root = island ?: return
        loadMediaSession()

        val batteryIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val display = chooseDisplayState(charging, level)

        root.removeAllViews()
        replyInput = null

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        if (mediaArtwork != null && display.kind == "media") {
            header.addView(ImageView(this).apply {
                setImageBitmap(mediaArtwork)
                scaleType = ImageView.ScaleType.CENTER_CROP
                clipToOutline = true
                background = rounded(Color.rgb(36, 45, 62), 10)
            }, LinearLayout.LayoutParams(dp(39), dp(39)))
        } else {
            header.addView(TextView(this).apply {
                text = display.icon
                textSize = 20f
                gravity = Gravity.CENTER
                setTextColor(if (display.kind == "battery") Color.rgb(110, 237, 176) else Color.rgb(105, 220, 255))
                background = rounded(Color.rgb(28, 40, 59), 13)
            }, LinearLayout.LayoutParams(dp(39), dp(39)))
        }

        val labels = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(8), 0)
        }
        labels.addView(text(display.title, 13f, Color.WHITE, true, 1))
        val subtitle = when (display.kind) {
            "media" -> if (mediaAlbum.isNotBlank()) display.detail + "  ·  " + mediaAlbum else display.detail
            else -> display.detail
        }
        labels.addView(text(subtitle.ifBlank { "Live activity" }, 10f, Color.rgb(160, 174, 197), false, 1))
        header.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))

        if (display.kind == "media" && mediaController != null) {
            header.addView(text("▂▄▆▃", 13f, Color.rgb(105, 220, 255), true, 1))
        } else {
            header.addView(text(if (expanded) "⌃" else "⌄", 14f, Color.rgb(145, 164, 190), true, 1))
        }
        root.addView(header)

        if (expanded) {
            val divider = View(this).apply { setBackgroundColor(Color.rgb(42, 55, 76)) }
            val dividerParams = LinearLayout.LayoutParams(-1, dp(1))
            dividerParams.topMargin = dp(11)
            dividerParams.bottomMargin = dp(9)
            root.addView(divider, dividerParams)

            when (display.kind) {
                "media" -> {
                    addLine(root, "NOW PLAYING", 9f, Color.rgb(105, 220, 255), true)
                    addLine(root, mediaTitle, 15f, Color.WHITE, true)
                    addLine(root, listOf(mediaArtist, mediaAlbum).filter { it.isNotBlank() }.joinToString("  ·  "), 11f, Color.rgb(160, 174, 197), false)
                    val controls = row()
                    addChip(controls, if (mediaController?.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING) "Ⅱ  Pause" else "▶  Play") {
                        try {
                            val state = mediaController?.playbackState?.state
                            if (state == android.media.session.PlaybackState.STATE_PLAYING) mediaController?.transportControls?.pause()
                            else mediaController?.transportControls?.play()
                            handler.postDelayed({ if (!replyEditing) render() }, 350)
                        } catch (_: Exception) { }
                    }
                    addChip(controls, "Next  ›") {
                        try { mediaController?.transportControls?.skipToNext() } catch (_: Exception) { }
                    }
                    root.addView(controls)
                }
                "call" -> {
                    addLine(root, "PHONE", 9f, Color.rgb(105, 220, 255), true)
                    addLine(root, if (callState == TelephonyManager.CALL_STATE_RINGING) "Incoming call" else "Call in progress", 16f, Color.WHITE, true)
                    addLine(root, if (callState == TelephonyManager.CALL_STATE_OFFHOOK) "Duration  " + callDuration() else "Answer or decline using your phone app", 11f, Color.rgb(160, 174, 197), false)
                }
                else -> {
                    addLine(root, display.title, 15f, Color.WHITE, true)
                    addLine(root, display.detail, 11f, Color.rgb(160, 174, 197), false)
                }
            }

            val batteryManager = getSystemService(BATTERY_SERVICE) as BatteryManager
            val estimate = if (charging && Build.VERSION.SDK_INT >= 28) batteryManager.computeChargeTimeRemaining() else -1L
            val batteryText = "BATTERY  " + (if (level >= 0) level.toString() + "%" else "—") +
                (if (charging) "  ·  Charging" else "  ·  Not charging")
            addLine(root, batteryText, 11f, Color.rgb(112, 226, 174), true)
            if (charging && estimate > 0) {
                addLine(root, "About " + formatDuration(estimate) + " until full", 10f, Color.rgb(160, 174, 197), false)
            }

            val action = IslandService.latestReplyAction
            if (action != null && (display.kind == "message" || display.kind == "notification")) {
                val input = EditText(this).apply {
                    hint = "Write a quick reply…"
                    textSize = 13f
                    setTextColor(Color.WHITE)
                    setHintTextColor(Color.rgb(112, 126, 149))
                    setSingleLine(true)
                    isFocusableInTouchMode = true
                    background = rounded(Color.rgb(24, 33, 49), 14)
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                    setOnClickListener { enableReplyKeyboard(this) }
                }
                val inputParams = LinearLayout.LayoutParams(-1, dp(43))
                inputParams.topMargin = dp(9)
                root.addView(input, inputParams)
                replyInput = input
                val sendRow = row()
                addChip(sendRow, "Send reply  ↗") { sendReply(input.text.toString()) }
                root.addView(sendRow)
            }

            addLine(root, SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date()), 9f, Color.rgb(112, 126, 149), false)
        }
    }

    private fun enableReplyKeyboard(input: EditText) {
        try {
            replyEditing = true
            windowParams.flags = windowParams.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
            val view = island ?: return
            windowManager.updateViewLayout(view, windowParams)
            input.requestFocus()
            val keyboard = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            keyboard.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        } catch (_: Exception) { }
    }

    private fun sendReply(message: String) {
        val clean = message.trim()
        if (clean.isEmpty()) {
            Toast.makeText(this, "Write a message first.", Toast.LENGTH_SHORT).show()
            return
        }
        val action = IslandService.latestReplyAction
        val inputs = action?.remoteInputs
        if (action == null || inputs.isNullOrEmpty()) {
            Toast.makeText(this, "This notification does not support quick replies.", Toast.LENGTH_SHORT).show()
            return
        }
        val textInput = inputs.firstOrNull { it.allowFreeFormInput }
        if (textInput == null) {
            Toast.makeText(this, "This app did not provide a text reply action.", Toast.LENGTH_SHORT).show()
            return
        }

        try {
            val fillInIntent = Intent()
            val results = Bundle().apply { putCharSequence(textInput.resultKey, clean) }
            RemoteInput.addResultsToIntent(inputs, fillInIntent, results)
            action.actionIntent.send(this, 0, fillInIntent)
            replyInput?.setText("")
            replyEditing = false
            val keyboard = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            keyboard.hideSoftInputFromWindow(replyInput?.windowToken, 0)
            windowParams.flags = windowParams.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            val view = island ?: return
            windowManager.updateViewLayout(view, windowParams)
            Toast.makeText(this, "Reply sent.", Toast.LENGTH_SHORT).show()
            render()
        } catch (error: PendingIntent.CanceledException) {
            Toast.makeText(this, "The reply action expired. Open the notification to reply.", Toast.LENGTH_LONG).show()
            replyEditing = false
            render()
        } catch (_: Exception) {
            Toast.makeText(this, "Could not send this quick reply.", Toast.LENGTH_LONG).show()
            replyEditing = false
            render()
        }
    }

    private fun addLine(parent: LinearLayout, value: String, size: Float, color: Int, bold: Boolean) {
        val view = text(value, size, color, bold, 1)
        val params = LinearLayout.LayoutParams(-1, -2)
        params.topMargin = dp(5)
        parent.addView(view, params)
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean, maxLines: Int): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER_VERTICAL
            this.maxLines = maxLines
            ellipsize = android.text.TextUtils.TruncateAt.END
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(1), 0, dp(1))
        }
    }

    private fun row(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
    }

    private fun addChip(parent: LinearLayout, label: String, action: () -> Unit) {
        val chip = TextView(this).apply {
            text = label
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(211, 232, 250))
            background = rounded(Color.rgb(29, 43, 63), 13)
            setPadding(dp(13), dp(9), dp(13), dp(9))
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }
        val params = LinearLayout.LayoutParams(-2, -2)
        params.setMargins(dp(4), dp(8), dp(4), dp(3))
        parent.addView(chip, params)
    }

    private fun rounded(color: Int, radiusDp: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
            setStroke(dp(1), Color.rgb(48, 65, 89))
        }
    }

    private fun callDuration(): String {
        if (callStartedAt == 0L) return "Connecting…"
        val total = ((SystemClock.elapsedRealtime() - callStartedAt) / 1000L).coerceAtLeast(0L)
        val minutes = total / 60L
        val seconds = total % 60L
        return String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
    }

    private fun formatDuration(milliseconds: Long): String {
        val minutes = (milliseconds / 60000L).coerceAtLeast(0L)
        val hours = minutes / 60L
        val remainingMinutes = minutes % 60L
        return if (hours > 0) hours.toString() + " hr " + remainingMinutes + " min" else minutes.toString() + " min"
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try {
            @Suppress("DEPRECATION")
            telephonyManager?.listen(phoneListener, PhoneStateListener.LISTEN_NONE)
        } catch (_: Exception) { }
        try { island?.let { windowManager.removeView(it) } } catch (_: Exception) { }
        island = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        @Volatile var latestTitle = ""
        @Volatile var latestText = ""
        @Volatile var latestCategory = ""
        @Volatile var latestPackage = ""
        @Volatile var latestKey = ""
        @Volatile var latestReplyAction: Notification.Action? = null
    }
}
