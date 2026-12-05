/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.sunlight;

import android.content.Context;
import android.content.SharedPreferences;

/** Settings of Sunlight mode, kept in device protected storage. */
public final class Sunlight {

    static final String KEY_ENABLED = "enabled";
    static final String KEY_WHEN = "when";

    static final String WHEN_AUTO = "auto";
    static final String WHEN_MAX = "max";
    static final String[] WHEN_ALL = {WHEN_AUTO, WHEN_MAX};

    private static final String PREFS = "sunlight";

    private Sunlight() {}

    static SharedPreferences prefs(Context context) {
        return context.createDeviceProtectedStorageContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, true);
    }

    static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    static String getWhen(Context context) {
        String when = prefs(context).getString(KEY_WHEN, WHEN_AUTO);
        return WHEN_MAX.equals(when) ? WHEN_MAX : WHEN_AUTO;
    }

    static void setWhen(Context context, String when) {
        prefs(context).edit().putString(KEY_WHEN, when).apply();
    }

    static int whenTitleRes(String when) {
        return WHEN_MAX.equals(when) ? R.string.when_max_title : R.string.when_auto_title;
    }

    static int whenShortRes(String when) {
        return WHEN_MAX.equals(when) ? R.string.when_max_short : R.string.when_auto_short;
    }

    static int whenFooterRes(String when) {
        return WHEN_MAX.equals(when) ? R.string.footer_max : R.string.footer_auto;
    }

    static int whenBadgeRes(String when) {
        return WHEN_MAX.equals(when) ? R.drawable.ic_sun_badge_max : R.drawable.ic_sun_badge_auto;
    }
}
