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

        val replyAction = (notification.actions ?: emptyArray()).firstOrNull { action ->
            val remote = action.remoteInputs
            remote != null && remote.any { it.allowFreeFormInput }
        }
        IslandService.latestReplyAction = replyAction

        // Some earbud companion apps put per-earbud levels in their notification text.
        val accessoryText = (title + " " + body)
        if (accessoryText.contains("airpods", ignoreCase = true) ||
            accessoryText.contains("earbuds", ignoreCase = true) ||
            accessoryText.contains("airpods pro", ignoreCase = true)
        ) {
            parseLevel(accessoryText, Regex("(?i)(left|L)\\D{0,10}(100|[1-9]?\\d)\\s*%"))?.let {
                IslandService.sharedBudsLeft = it
            }
            parseLevel(accessoryText, Regex("(?i)(right|R)\\D{0,10}(100|[1-9]?\\d)\\s*%"))?.let {
                IslandService.sharedBudsRight = it
            }
            parseLevel(accessoryText, Regex("(?i)(case)\\D{0,10}(100|[1-9]?\\d)\\s*%"))?.let {
                IslandService.sharedBudsCase = it
            }
        }
    }

    private fun parseLevel(text: String, regex: Regex): Int? {
        val match = regex.find(text) ?: return null
        return match.groupValues.getOrNull(2)?.toIntOrNull()?.takeIf { it in 0..100 }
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
