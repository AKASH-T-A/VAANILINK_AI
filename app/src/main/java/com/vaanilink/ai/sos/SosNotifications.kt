package com.vaanilink.ai.sos

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.vaanilink.ai.MainActivity
import com.vaanilink.ai.data.local.EmergencyAlert

const val CHANNEL = "nearby_sos"
const val OPEN_ALERT = "open_sos"

fun Context.sosNotificationsEnabled(): Boolean {
    val manager = getSystemService(NotificationManager::class.java) ?: return false
    return manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
}

fun Context.showSos(alert: EmergencyAlert) {
    val manager = getSystemService(NotificationManager::class.java) ?: return
    if (alert.deliveryStatus == "Cancelled") {
        manager.cancel(alert.alertId, 1)
        return
    }
    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
        != PackageManager.PERMISSION_GRANTED) return
    manager.createNotificationChannel(NotificationChannel(CHANNEL, "Nearby SOS", NotificationManager.IMPORTANCE_HIGH))
    if (!sosNotificationsEnabled()) return
    val open = Intent(this, MainActivity::class.java).putExtra(OPEN_ALERT, alert.alertId)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val action = PendingIntent.getActivity(this, alert.alertId.hashCode(), open,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val notification = Notification.Builder(this, CHANNEL)
        .setSmallIcon(android.R.drawable.stat_sys_warning)
        .setContentTitle(if (alert.alertType == TEST_TYPE) "SOS test only" else "Emergency SOS")
        .setContentText(if (alert.alertType == TEST_TYPE) TEST_TEXT else "A connected device is asking for help. Tap for details.")
        .setContentIntent(action).setAutoCancel(true).setOnlyAlertOnce(true)
        .setVisibility(Notification.VISIBILITY_PRIVATE).build()
    manager.notify(alert.alertId, 1, notification)
}
