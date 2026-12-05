/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.sunlight;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.TextView;

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import java.util.Locale;

/** "Right now": what Sunlight mode is doing, light level, boost and temperature. */
public class SunlightStatusPreference extends Preference {

    private String mState = "";
    private String mLux = "";
    private String mBrightness = "";
    private String mTemp = "";

    public SunlightStatusPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.sunlight_status);
    }

    void update(SunlightController c) {
        Context ctx = getContext();
        String none = ctx.getString(R.string.status_none);
        int level = c.getLevel();

        int state;
        if (!Sunlight.isEnabled(ctx)) {
            state = R.string.status_off;
        } else if (!c.isScreenOn()) {
            state = R.string.status_screen_off;
        } else if (!c.isArmed()) {
            state = R.string.status_needs_auto;
        } else if (c.isHot()) {
            state = R.string.status_hot;
        } else if (level > 0) {
            state = R.string.status_boosting;
        } else {
            state = R.string.status_waiting;
        }
        mState = ctx.getString(state);

        float lux = c.getLux();
        mLux = lux >= 0 ? String.format(Locale.getDefault(), "%,d", Math.round(lux)) : none;
        mBrightness = level > 0
                ? String.format(Locale.getDefault(), "%d%%",
                        Math.round(level * 100f / SunlightController.NORMAL_MAX))
                : ctx.getString(R.string.status_normal);
        float temp = c.getTempC();
        mTemp = Float.isNaN(temp) ? none : String.format(Locale.getDefault(), "%.0f°C", temp);
        notifyChanged();
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        ((TextView) holder.findViewById(R.id.state)).setText(mState);
        ((TextView) holder.findViewById(R.id.lux)).setText(mLux);
        ((TextView) holder.findViewById(R.id.brightness)).setText(mBrightness);
        ((TextView) holder.findViewById(R.id.temp)).setText(mTemp);
    }
}
