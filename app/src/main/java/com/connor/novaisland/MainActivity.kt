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
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var root: LinearLayout
    private lateinit var overlayStatus: TextView
    private lateinit var notificationStatus: TextView
    private lateinit var phoneStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(8, 11, 18)
        window.navigationBarColor = Color.rgb(8, 11, 18)
        window.decorView.systemUiVisibility = 0

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(28), dp(22), dp(26))
            setBackgroundColor(Color.rgb(8, 11, 18))
        }
        root = page

        page.addView(TextView(this).apply {
            text = "NOVA"
            textSize = 13f
            letterSpacing = 0.28f
            setTextColor(Color.rgb(105, 220, 255))
            typeface = Typeface.DEFAULT_BOLD
        })
        page.addView(TextView(this).apply {
            text = "Island"
            textSize = 36f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setPadding(0, dp(2), 0, dp(4))
        })
        page.addView(TextView(this).apply {
            text = "Your phone, with a smarter live pill."
            textSize = 15f
            setTextColor(Color.rgb(164, 176, 197))
            setPadding(0, 0, 0, dp(22))
        })

        val statusCard = card()
        statusCard.addView(TextView(this).apply {
            text = "SETUP"
            textSize = 11f
            letterSpacing = 0.15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(105, 220, 255))
        })
        overlayStatus = statusLine(statusCard, "Display over other apps")
        notificationStatus = statusLine(statusCard, "Notification access")
        phoneStatus = statusLine(statusCard, "Call status permission")
        page.addView(statusCard)

        addSectionTitle(page, "MAKE IT LIVE")
        addAction(page, "Allow overlay", "Lets Nova sit below your status icons.") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        addAction(page, "Enable notification access", "Needed for music sessions, previews and quick replies.") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        addAction(page, "Allow call status", "Optional. Used only to show incoming and active call status.") {
            if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE), 202)
            } else {
                Toast.makeText(this, "Call status permission is already allowed.", Toast.LENGTH_SHORT).show()
            }
        }
        addAction(page, "Start Nova Island", "Keep the live pill running on top of your apps.") {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } else {
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 203)
                    Toast.makeText(this, "Allow notifications, then tap Start Nova Island again.", Toast.LENGTH_LONG).show()
                } else {
                    val intent = Intent(this, IslandService::class.java)
                    if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
                    Toast.makeText(this, "Nova Island started.", Toast.LENGTH_SHORT).show()
                }
            }
        }
        addAction(page, "Stop Nova Island", "Remove the floating pill.") {
            stopService(Intent(this, IslandService::class.java))
            Toast.makeText(this, "Nova Island stopped.", Toast.LENGTH_SHORT).show()
        }

        addSectionTitle(page, "WHAT IT CAN SHOW")
        page.addView(TextView(this).apply {
            text = "Music with album art and play / pause · message previews and supported quick replies · call status and duration · battery percentage and charging estimate."
            textSize = 14f
            setLineSpacing(dp(5).toFloat(), 1f)
            setTextColor(Color.rgb(164, 176, 197))
            setPadding(dp(2), 0, dp(2), dp(14))
        })
        page.addView(TextView(this).apply {
            text = "The pill is positioned below the status bar so your signal, Bluetooth and battery icons stay visible. Some features depend on the app sending a supported Android notification action."
            textSize = 12f
            setLineSpacing(dp(4).toFloat(), 1f)
            setTextColor(Color.rgb(112, 126, 149))
        })

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(Color.rgb(8, 11, 18))
            addView(page)
        }
        setContentView(scroll)
        refreshStatuses()
    }

    override fun onResume() {
        super.onResume()
        if (::overlayStatus.isInitialized) refreshStatuses()
    }

    private fun refreshStatuses() {
        overlayStatus.text = statusText("Overlay permission", Settings.canDrawOverlays(this))
        val enabledListeners = android.provider.Settings.Secure.getString(contentResolver, "enabled_notification_listeners").orEmpty()
        notificationStatus.text = statusText("Notification access", enabledListeners.contains(packageName))
        val phoneAllowed = Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        phoneStatus.text = statusText("Call status permission", phoneAllowed)
    }

    private fun statusText(name: String, enabled: Boolean): String {
        return (if (enabled) "●  " else "○  ") + name + (if (enabled) "  ·  READY" else "  ·  NOT SET")
    }

    private fun card(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(15), dp(16), dp(15))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(18, 24, 37))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.rgb(38, 51, 72))
            }
            val lp = LinearLayout.LayoutParams(-1, -2)
            lp.bottomMargin = dp(20)
            layoutParams = lp
        }
    }

    private fun statusLine(parent: LinearLayout, initial: String): TextView {
        val view = TextView(this).apply {
            text = initial
            textSize = 12f
            setTextColor(Color.rgb(180, 192, 211))
            setPadding(0, dp(9), 0, 0)
        }
        parent.addView(view)
        return view
    }

    private fun addSectionTitle(parent: LinearLayout, text: String) {
        parent.addView(TextView(this).apply {
            this.text = text
            textSize = 11f
            letterSpacing = 0.16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(105, 220, 255))
            setPadding(dp(2), dp(3), 0, dp(8))
        })
    }

    private fun addAction(parent: LinearLayout, title: String, detail: String, action: () -> Unit) {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(13), dp(15), dp(13))
            isClickable = true
            isFocusable = true
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(18, 24, 37))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.rgb(34, 45, 64))
            }
            setOnClickListener { action() }
        }
        item.addView(TextView(this).apply {
            text = title
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        item.addView(TextView(this).apply {
            text = detail
            textSize = 12f
            setTextColor(Color.rgb(144, 158, 181))
            setPadding(0, dp(4), 0, 0)
        })
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.bottomMargin = dp(9)
        parent.addView(item, lp)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
