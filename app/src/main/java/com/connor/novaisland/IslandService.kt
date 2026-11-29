package com.connor.novaisland
import android.app.*
import android.content.*
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class IslandService:Service() {
 private lateinit var wm:WindowManager
 private var pill:LinearLayout?=null
 private var expanded=false
 private val handler=Handler(Looper.getMainLooper())
 private val refresh=object:Runnable { override fun run(){ render(); handler.postDelayed(this,2500) } }
 override fun onCreate() {
  super.onCreate()
  if(Build.VERSION.SDK_INT>=26) {
   val channel=NotificationChannel("nova_live","Nova Island",NotificationManager.IMPORTANCE_LOW)
   getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
   val note=Notification.Builder(this,"nova_live").setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("Nova Island is active").setContentText("Live activity overlay is running").build()
   startForeground(42,note)
  }
  wm=getSystemService(WINDOW_SERVICE) as WindowManager
  if(Settings.canDrawOverlays(this)) { createPill(); handler.post(refresh) } else stopSelf()
 }
 private fun createPill() {
  val root=LinearLayout(this).apply {
   orientation=1; gravity=Gravity.CENTER; setPadding(22,12,22,12)
   background=android.graphics.drawable.GradientDrawable().apply { setColor(Color.rgb(8,10,16)); cornerRadius=48f; setStroke(2,Color.rgb(47,52,70)) }
   elevation=16f; setOnClickListener { expanded=!expanded; render() }
  }
  pill=root; render()
  val p=WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.WRAP_CONTENT,
   WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
   WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT)
  p.gravity=Gravity.TOP or Gravity.CENTER_HORIZONTAL
  p.y=(resources.displayMetrics.density*34).toInt()
  wm.addView(root,p)
 }
 private fun render() {
  val root=pill?:return
  root.removeAllViews()
  val b=registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))
  val level=b?.getIntExtra(BatteryManager.EXTRA_LEVEL,-1)?:-1
  val status=b?.getIntExtra(BatteryManager.EXTRA_STATUS,-1)?:-1
  val charging=status==BatteryManager.BATTERY_STATUS_CHARGING || status==BatteryManager.BATTERY_STATUS_FULL
  val icon:String; val title:String; val detail:String
  when {
   latestCategory=="call" -> { icon="☎"; title="Call"; detail=latestTitle }
   latestCategory=="msg" || latestCategory=="message" -> { icon="✉"; title=latestTitle; detail=latestText }
   latestCategory=="transport" -> { icon="♫"; title=latestTitle; detail=latestText }
   charging -> { icon="⚡"; title="Charging · "+level+"%"; detail=if(status==BatteryManager.BATTERY_STATUS_FULL) "Fully charged" else "Tap for battery status" }
   latestTitle.isNotBlank() -> { icon="●"; title=latestTitle; detail=latestText }
   else -> { icon="✦"; title="Nova Island"; detail="Tap to expand" }
  }
  fun line(s:String,size:Float,color:Int,bold:Boolean=false) {
   root.addView(TextView(this).apply { text=s; textSize=size; setTextColor(color); gravity=Gravity.CENTER; if(bold) typeface=Typeface.DEFAULT_BOLD; maxWidth=(resources.displayMetrics.widthPixels*.82f).toInt(); setPadding(8,2,8,2) })
  }
  if(expanded) {
   line(icon+"  "+title,16f,Color.WHITE,true); line(detail.ifBlank{"No preview available"},13f,0xFFB8C1D5.toInt())
   line("BATTERY  "+(if(level>=0) "$level%" else "—")+(if(charging) " · Charging" else ""),12f,0xFF76E5B1.toInt())
   line(SimpleDateFormat("h:mm a",Locale.getDefault()).format(Date()),11f,0xFF8792A8.toInt()); line("Tap to collapse",10f,0xFF8792A8.toInt())
  } else line(icon+"   "+title.take(25),13f,Color.WHITE,true)
 }
 override fun onDestroy(){ handler.removeCallbacks(refresh); pill?.let{try{wm.removeView(it)}catch(_:Exception){}}; pill=null; super.onDestroy() }
 override fun onBind(intent:Intent?):IBinder?=null
 companion object {
  @Volatile var latestTitle=""; @Volatile var latestText=""; @Volatile var latestCategory=""; @Volatile var latestPackage=""
 }
}
