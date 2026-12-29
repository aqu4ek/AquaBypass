package com.aqu4ek.aquabypass

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/** Schedules the daily catalog refresh at 4:00 MSK. */
object CatalogScheduler {

    const val ACTION_UPDATE = "com.aqu4ek.aquabypass.action.CATALOG_UPDATE"
    private const val REQ_CODE = 3001
    private const val MSK_OFFSET_MS = 3L * 60 * 60 * 1000
    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val FOUR_MSK_MS = 4L * 60 * 60 * 1000

    fun nextTriggerAt(nowMillis: Long): Long {
        val mskNow = nowMillis + MSK_OFFSET_MS
        val dayStart = (mskNow / DAY_MS) * DAY_MS
        var next = dayStart + FOUR_MSK_MS
        if (next <= mskNow) next += DAY_MS
        return next - MSK_OFFSET_MS
    }

    fun schedule(context: Context) {
        try {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val triggerAt = nextTriggerAt(System.currentTimeMillis())
            val pi = pendingIntent(context)
            if (Build.VERSION.SDK_INT >= 23) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                am.set(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        } catch (_: Exception) {
        }
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, CatalogUpdateReceiver::class.java).setAction(ACTION_UPDATE)
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= 23) flags = flags or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, REQ_CODE, intent, flags)
    }
}
