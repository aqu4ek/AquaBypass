package com.aqu4ek.aquabypass;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Runs at 4:00 MSK: shows "Обновление DNS-серверов" in the shade, refreshes the catalog, then removes it. */
public class CatalogUpdateReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(final Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        CatalogScheduler.schedule(app);

        String action = intent == null ? null : intent.getAction();
        if (!CatalogScheduler.ACTION_UPDATE.equals(action)) return;

        final PendingResult pendingResult = goAsync();
        CatalogNotify.show(app);

        new Thread(() -> {
            try {
                Catalog.download(app);
            } catch (Exception ignored) {
            } finally {
                CatalogNotify.cancel(app);
                try {
                    pendingResult.finish();
                } catch (Exception ignored) {
                }
            }
        }, "aquabypass-catalog-update").start();
    }
}
