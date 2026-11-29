package com.connor.novaisland

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var overlayStatus: TextView
    private lateinit var notificationStatus: TextView
    private lateinit var bluetoothStatus: TextView
    private lateinit var phoneStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(7, 8, 12)
        window.navigationBarColor = Color.rgb(7, 8, 12)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(27), dp(22), dp(30))
            setBackgroundColor(Color.rgb(7, 8, 12))
        }

        page.addView(label("N O V A   /   D Y N A M I C   I S L A N D", 10f, Color.rgb(92, 204, 229), true))
        page.addView(label("Nova Island", 34f, Color.WHITE, true).apply { setPadding(0, dp(8), 0, dp(3)) })
        page.addView(label("A live pill built around your Galaxy A04s camera.", 14f, Color.rgb(160, 165, 179), false).apply {
            setPadding(0, 0, 0, dp(20))
        })

        val status = card()
        status.addView(label("SETUP STATUS", 10f, Color.rgb(92, 204, 229), true))
        overlayStatus = statusLine(status)
        notificationStatus = statusLine(status)
        bluetoothStatus = statusLine(status)
        phoneStatus = statusLine(status)
        page.addView(status)

        page.addView(section("TURN ON THE FEATURES"))
        addAction(page, "1  ·  Display over other apps", "Places the black pill over the camera cutout.") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName)))
        }
        addAction(page, "2  ·  Notification access", "Reads media controls and notifications. Reply only appears when an app supplies a reply action.") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        addAction(page, "3  ·  Bluetooth accessories", "Needed to detect AirPods / earbuds and any battery values Android shares.") {
            if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), REQUEST_BLUETOOTH)
            } else {
                Toast.makeText(this, "Bluetooth access is already allowed.", Toast.LENGTH_SHORT).show()
            }
        }
        addAction(page, "4  ·  Phone call status", "Optional. Shows incoming calls and call duration.") {
            if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE), REQUEST_PHONE)
            } else {
                Toast.makeText(this, "Call status permission is already allowed.", Toast.LENGTH_SHORT).show()
            }
        }

        page.addView(section("START / STOP"))
        addAction(page, "START NOVA ISLAND", "Tap the compact camera pill to expand it, or pull it down.") {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName)))
            } else if (!hasNotificationAccess()) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                Toast.makeText(this, "Enable Nova Island notification access, then start it.", Toast.LENGTH_LONG).show()
            } else {
                val intent = Intent(this, IslandService::class.java)
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
                Toast.makeText(this, "Nova Island started.", Toast.LENGTH_SHORT).show()
            }
        }
        addAction(page, "STOP NOVA ISLAND", "Remove the floating pill.") {
            stopService(Intent(this, IslandService::class.java))
            Toast.makeText(this, "Nova Island stopped.", Toast.LENGTH_SHORT).show()
        }

        page.addView(section("A NOTE ABOUT YOUR PHONE"))
        page.addView(label(
            "The face-scan mark is a visual accent, not a way to read Samsung's lock-screen face or fingerprint unlock. Android keeps real biometric authentication inside its protected system UI. AirPods left / right / case percentages appear only when the earbuds or their companion service share those separate values with Android.",
            11f, Color.rgb(119, 125, 141), false
        ).apply { setLineSpacing(dp(4).toFloat(), 1f) })

        val scroll = ScrollView(this).apply { isFillViewport = true; addView(page) }
        setContentView(scroll)
        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        if (::overlayStatus.isInitialized) refreshStatus()
    }

    private fun hasNotificationAccess(): Boolean {
        val list = Settings.Secure.getString(contentResolver, "enabled_notification_listeners").orEmpty()
        return list.contains(packageName)
    }

    private fun refreshStatus() {
        overlayStatus.text = stateLine("Overlay permission", Settings.canDrawOverlays(this))
        notificationStatus.text = stateLine("Notification access", hasNotificationAccess())
        val bt = Build.VERSION.SDK_INT < 31 || checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        bluetoothStatus.text = stateLine("Bluetooth accessories", bt)
        val phone = checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        phoneStatus.text = stateLine("Call status", phone)
    }

    private fun stateLine(name: String, ready: Boolean): String {
        return (if (ready) "●  " else "○  ") + name + if (ready) "   READY" else "   OPTIONAL / NOT SET"
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(15), dp(14), dp(15), dp(14))
        background = rounded(Color.rgb(17, 20, 29), 19, Color.rgb(38, 43, 56))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(18) }
    }

    private fun statusLine(parent: LinearLayout): TextView {
        return label("Checking…", 11f, Color.rgb(176, 183, 198), false).apply {
            setPadding(0, dp(8), 0, 0)
            parent.addView(this)
        }
    }

    private fun section(value: String) = label(value, 10f, Color.rgb(92, 204, 229), true).apply {
        letterSpacing = 0.15f
        setPadding(dp(2), dp(4), 0, dp(9))
    }

    private fun addAction(parent: LinearLayout, title: String, detail: String, action: () -> Unit) {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(13), dp(15), dp(13))
            background = rounded(Color.rgb(16, 19, 27), 15, Color.rgb(34, 39, 52))
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }
        item.addView(label(title, 14f, Color.WHITE, true))
        item.addView(label(detail, 11f, Color.rgb(145, 151, 167), false).apply { setPadding(0, dp(4), 0, 0) })
        parent.addView(item, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun rounded(color: Int, radius: Int, stroke: Int) = android.graphics.drawable.GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        setStroke(dp(1), stroke)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQUEST_BLUETOOTH = 301
        private const val REQUEST_PHONE = 302
    }
}
