package com.connor.novaisland

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class IslandNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val notification = sbn.notification
        val extras = notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?.takeIf { it.isNotBlank() }
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()

        if (sbn.packageName == packageName || title.isBlank()) return

        IslandService.latestTitle = title
        IslandService.latestText = body
        IslandService.latestCategory = notification.category.orEmpty()
        IslandService.latestPackage = sbn.packageName
        IslandService.latestKey = sbn.key

        val actions = notification.actions ?: emptyArray()
        IslandService.latestReplyAction = actions.firstOrNull { action ->
            val inputs = action.remoteInputs
            inputs != null && inputs.any { it.allowFreeFormInput }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (IslandService.latestKey == sbn.key) {
            IslandService.latestTitle = ""
            IslandService.latestText = ""
            IslandService.latestCategory = ""
            IslandService.latestPackage = ""
            IslandService.latestKey = ""
            IslandService.latestReplyAction = null
        }
    }
}
