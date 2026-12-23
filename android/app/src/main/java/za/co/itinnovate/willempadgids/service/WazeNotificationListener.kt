package za.co.itinnovate.willempadgids.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import za.co.itinnovate.willempadgids.WillemApp
import za.co.itinnovate.willempadgids.data.WazeStatus

object WazeBridge {
    private val _wazeStatus = MutableStateFlow(WazeStatus())
    val wazeStatus: StateFlow<WazeStatus> = _wazeStatus.asStateFlow()

    fun update(active: Boolean, hint: String) {
        _wazeStatus.value = WazeStatus(
            active = active,
            latestHint = hint.trim(),
            lastSeenMs = if (active) System.currentTimeMillis() else _wazeStatus.value.lastSeenMs,
        )
    }

    fun isNotificationAccessEnabled(context: Context): Boolean {
        val flat = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners",
        ) ?: return false
        val cn = ComponentName(context, WazeNotificationListener::class.java).flattenToString()
        return flat.split(":").any { it.equals(cn, ignoreCase = true) }
    }
}

class WazeNotificationListener : NotificationListenerService() {
    companion object {
        private const val WAZE_PACKAGE = "com.waze"
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        try {
            val activeWaze = activeNotifications?.firstOrNull { it.packageName == WAZE_PACKAGE }
            if (activeWaze != null) {
                handleWazeNotification(activeWaze)
            }
        } catch (_: Exception) {
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn?.packageName != WAZE_PACKAGE) return
        handleWazeNotification(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn?.packageName != WAZE_PACKAGE) return
        val stillActive = try {
            activeNotifications?.any { it.packageName == WAZE_PACKAGE } == true
        } catch (_: Exception) {
            false
        }
        if (!stillActive) {
            WazeBridge.update(active = false, hint = "")
        }
    }

    private fun handleWazeNotification(sbn: StatusBarNotification) {
        val extras = sbn.notification?.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val subText = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()

        val combinedHint = listOf(title, text, bigText, subText)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" • ")
            .take(180)

        WazeBridge.update(active = true, hint = combinedHint)

        // Optional auto-start Willem when Waze navigation starts
        val app = application as? WillemApp ?: return
        if (app.settingsStore.settings.value.autoStartWithWaze && !DrivingServiceState.uiState.value.isTracking) {
            DrivingForegroundService.startTracking(applicationContext)
        }
    }
}
