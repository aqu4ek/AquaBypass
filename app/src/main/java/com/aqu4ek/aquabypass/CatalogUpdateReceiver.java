package com.aqu4ek.aquabypass;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Runs at 4:00 MSK: shows "Обновление DNS-серверов" in the shade, refreshes the catalog, then removes it. */
public class CatalogUpdateReceiver extends BroadcastReceiver {

    private static final String CHANNEL_ID = "aqua_dns_updates";
    private static final int NOTIF_ID = 2002;

    @Override
    public void onReceive(final Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        CatalogScheduler.schedule(app);

        String action = intent == null ? null : intent.getAction();
        if (!CatalogScheduler.ACTION_UPDATE.equals(action)) return;

        final PendingResult pendingResult = goAsync();
        final NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        showNotification(app, nm);

        new Thread(() -> {
            try {
                Catalog.download(app);
            } catch (Exception ignored) {
            } finally {
                try {
                    if (nm != null) nm.cancel(NOTIF_ID);
                } catch (Exception ignored) {
                }
                try {
                    pendingResult.finish();
                } catch (Exception ignored) {
                }
            }
        }, "aquabypass-catalog-update").start();
    }

    private void showNotification(Context app, NotificationManager nm) {
        if (nm == null) return;
        try {
            PendingIntent openIntent = PendingIntent.getActivity(
                app,
                0,
                new Intent(app, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0)
            );
            Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(app, CHANNEL_ID)
                : new Notification.Builder(app);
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
}
