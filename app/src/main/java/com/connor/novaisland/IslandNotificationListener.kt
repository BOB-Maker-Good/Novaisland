package com.connor.novaisland
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
class IslandNotificationListener : NotificationListenerService() {
 override fun onNotificationPosted(sbn:StatusBarNotification) {
  val n=sbn.notification; val e=n.extras
  val title=e.getCharSequence("android.title")?.toString().orEmpty()
  val body=e.getCharSequence("android.text")?.toString().orEmpty()
  if(title.isNotBlank() && sbn.packageName!=packageName) {
   IslandService.latestTitle=title; IslandService.latestText=body
   IslandService.latestCategory=n.category.orEmpty(); IslandService.latestPackage=sbn.packageName
  }
 }
 override fun onNotificationRemoved(sbn:StatusBarNotification) {
  if(IslandService.latestPackage==sbn.packageName) { IslandService.latestTitle=""; IslandService.latestText=""; IslandService.latestCategory="" }
 }
}
