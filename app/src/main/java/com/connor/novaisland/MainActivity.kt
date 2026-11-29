package com.connor.novaisland
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  val root=LinearLayout(this).apply { orientation=1; gravity=Gravity.CENTER; setPadding(28,32,28,32); setBackgroundColor(0xFF090B12.toInt()) }
  fun label(s:String,n:Float,c:Int=0xFFFFFFFF.toInt()) { root.addView(TextView(this).apply { text=s; textSize=n; setTextColor(c); gravity=Gravity.CENTER; setPadding(8,12,8,12) }) }
  fun button(s:String,run:()->Unit) { root.addView(Button(this).apply { text=s; setOnClickListener { run() } }) }
  label("NOVA ISLAND",30f)
  label("Your live activity, beautifully out of the way.",15f,0xFFB9C0D0.toInt())
  label("The pill sits below your status icons so Bluetooth, signal and battery stay visible.",14f,0xFF9DA7BA.toInt())
  button("1 · Allow display over other apps") { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName"))) }
  button("2 · Enable notification access") { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
  button("3 · Start Nova Island") { if(Settings.canDrawOverlays(this)) startForegroundService(Intent(this,IslandService::class.java)) else startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName"))) }
  button("Stop Nova Island") { stopService(Intent(this,IslandService::class.java)) }
  label("Notification previews need notification access. Reply and rich music controls are not in this starter build.",12f,0xFF8993A8.toInt())
  setContentView(root)
 }
}
