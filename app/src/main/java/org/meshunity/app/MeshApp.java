// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.app.Application;

/** Runs first in every process start: puts a staged data restore in place before anything opens the database. */
public final class MeshApp extends Application {
    @Override protected void attachBaseContext(android.content.Context base) { super.attachBaseContext(Lang.wrap(base)); }

    @Override public void onCreate() {
        super.onCreate();
        Text.init(this);
        Mirror.applyStaged(this);
    }
}
