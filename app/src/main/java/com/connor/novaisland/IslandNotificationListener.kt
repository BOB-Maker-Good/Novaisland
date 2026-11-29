package com.connor.novaisland

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class IslandNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val notification = sbn.notification
        val category = notification.category.orEmpty()

        // Music apps are represented by the active media session, not their persistent
        // playback notification. This prevents a stale Spotify title/artwork after playback stops.
        if (sbn.packageName == packageName ||
            sbn.packageName == IslandService.mediaPackage ||
            sbn.packageName.contains("spotify", ignoreCase = true) ||
            category == Notification.CATEGORY_TRANSPORT
        ) return

        val extras = notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?.takeIf { it.isNotBlank() }
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isBlank()) return

        IslandService.latestTitle = title
        IslandService.latestText = body
        IslandService.latestCategory = category
        IslandService.latestPackage = sbn.packageName
        IslandService.latestKey = sbn.key

        val replyAction = (notification.actions ?: emptyArray()).firstOrNull { action ->
            val remote = action.remoteInputs
            remote != null && remote.any { it.allowFreeFormInput }
        }
        IslandService.latestReplyAction = replyAction

        // Some companion apps include individual earbud battery values in their notification.
        val accessoryText = title + " " + body
        if (accessoryText.contains("airpods", ignoreCase = true) ||
            accessoryText.contains("earbuds", ignoreCase = true) ||
            accessoryText.contains("beats", ignoreCase = true)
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
