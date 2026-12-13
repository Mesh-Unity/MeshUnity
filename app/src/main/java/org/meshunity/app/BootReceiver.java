// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/** Restarts the radio service after the phone boots or the app is updated, when a radio was in use. */
public final class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) return;
        SharedPreferences prefs = context.getSharedPreferences("mesh-unity", Context.MODE_PRIVATE);
        boolean remembered = false;
        for (Wire.Network network : Wire.Network.values()) {
            remembered |= prefs.getBoolean(network.name() + ":auto", false)
                    && !prefs.getString(network.name() + ":endpoint", "").isEmpty();
        }
        if (!remembered) return;
        try {
            context.startForegroundService(new Intent(context, MeshService.class));
        } catch (RuntimeException notAllowed) {
            // Android may refuse a background start; the session resumes when the app is opened.
        }
    }
}
