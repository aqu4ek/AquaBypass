package com.aqu4ek.aquabypass;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Schedules the daily catalog refresh at 4:00 MSK. */
final class CatalogScheduler {

    static final String ACTION_UPDATE = "com.aqu4ek.aquabypass.action.CATALOG_UPDATE";
    private static final int REQ_CODE = 3001;
    private static final long MSK_OFFSET_MS = 3L * 60 * 60 * 1000;
    private static final long DAY_MS = 24L * 60 * 60 * 1000;
    private static final long FOUR_MSK_MS = 4L * 60 * 60 * 1000;

    private CatalogScheduler() {
    }

    static long nextTriggerAt(long nowMillis) {
        long mskNow = nowMillis + MSK_OFFSET_MS;
        long dayStart = (mskNow / DAY_MS) * DAY_MS;
        long next = dayStart + FOUR_MSK_MS;
        if (next <= mskNow) next += DAY_MS;
        return next - MSK_OFFSET_MS;
    }

    static void schedule(Context context) {
        try {
            AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            long triggerAt = nextTriggerAt(System.currentTimeMillis());
            PendingIntent pi = pendingIntent(context);
            if (Build.VERSION.SDK_INT >= 23) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi);
            } else {
                am.set(AlarmManager.RTC_WAKEUP, triggerAt, pi);
            }
        } catch (Exception ignored) {
        }
    }

    private static PendingIntent pendingIntent(Context context) {
        Intent intent = new Intent(context, CatalogUpdateReceiver.class).setAction(ACTION_UPDATE);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(context, REQ_CODE, intent, flags);
    }
}
