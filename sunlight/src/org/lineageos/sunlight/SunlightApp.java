/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.sunlight;

import android.app.Application;
import android.os.UserHandle;

public class SunlightApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        // The panel is global, only the system user drives it
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) return;
        SunlightController.get(this).start();
    }
}
