// SPDX-License-Identifier: GPL-3.0-or-later
package org.resona.android;

import android.app.Application;

/** The persistent process: keeps Resona on the output mix from boot. */
public class ResonaApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        ResonaController.get(this).start();
    }
}
