package com.aqu4ek.aquabypass;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Shows the "Обновление DNS-серверов" notification while the catalog is downloading. */
final class CatalogNotify {

    private static final String CHANNEL_ID = "aqua_dns_updates";
    private static final int NOTIF_ID = 2002;

    private CatalogNotify() {
    }

    static void show(Context context) {
        try {
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            PendingIntent openIntent = PendingIntent.getActivity(
                context,
                0,
                new Intent(context, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0)
            );
            Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, CHANNEL_ID)
                : new Notification.Builder(context);
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Обновление DNS-серверов",
                    NotificationManager.IMPORTANCE_LOW
                );
                channel.setDescription("Ежедневное обновление списков DNS в 4:00 МСК");
                channel.setShowBadge(false);
                channel.setSound(null, null);
                nm.createNotificationChannel(channel);
            }
            Notification notification = builder
                .setSmallIcon(R.drawable.ic_stat_dns)
                .setContentTitle("Обновление DNS-серверов")
                .setContentText("Загрузка свежих списков DNS…")
                .setContentIntent(openIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
            nm.notify(NOTIF_ID, notification);
        } catch (Exception ignored) {
        }
    }

    static void cancel(Context context) {
        try {
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTIF_ID);
        } catch (Exception ignored) {
        }
    }
}
