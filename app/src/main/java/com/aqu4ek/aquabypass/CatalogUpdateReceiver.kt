package com.aqu4ek.aquabypass

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Runs at 4:00 MSK: shows "Обновление DNS-серверов" in the shade, refreshes the catalog, then removes it. */
class CatalogUpdateReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext
        CatalogScheduler.schedule(app)

        val action = intent?.action
        if (CatalogScheduler.ACTION_UPDATE != action) return

        val pendingResult = goAsync()
        CatalogNotify.show(app)

        Thread({
            try {
                Catalog.download(app)
            } catch (_: Exception) {
            } finally {
                CatalogNotify.cancel(app)
                try {
                    pendingResult.finish()
                } catch (_: Exception) {
                }
            }
        }, "aquabypass-catalog-update").start()
    }
}
