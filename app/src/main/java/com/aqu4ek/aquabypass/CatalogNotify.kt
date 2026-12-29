package com.aqu4ek.aquabypass

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/** Shows the "Обновление DNS-серверов" notification while the catalog is downloading. */
object CatalogNotify {

    private const val CHANNEL_ID = "aqua_dns_updates"
    private const val NOTIF_ID = 2002

    fun show(context: Context) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val openIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
            )
            val builder = if (Build.VERSION.SDK_INT >= 26)
                Notification.Builder(context, CHANNEL_ID)
            else
                Notification.Builder(context)
            if (Build.VERSION.SDK_INT >= 26) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Обновление DNS-серверов",
                    NotificationManager.IMPORTANCE_LOW
                )
                channel.description = "Ежедневное обновление списков DNS в 4:00 МСК"
                channel.setShowBadge(false)
                channel.setSound(null, null)
                nm.createNotificationChannel(channel)
            }
            val notification = builder
                .setSmallIcon(R.drawable.ic_stat_dns)
                .setContentTitle("Обновление DNS-серверов")
                .setContentText("Загрузка свежих списков DNS…")
                .setContentIntent(openIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build()
            nm.notify(NOTIF_ID, notification)
        } catch (_: Exception) {
        }
    }

    fun cancel(context: Context) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(NOTIF_ID)
        } catch (_: Exception) {
        }
    }
}
