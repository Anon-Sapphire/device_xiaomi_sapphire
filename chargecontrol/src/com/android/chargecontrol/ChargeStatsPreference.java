/*
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.chargecontrol;

import android.content.Context;
import android.content.Intent;
import android.os.BatteryManager;
import android.util.AttributeSet;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import java.util.Locale;

/** Hero card: battery level, charging state, power into the battery and temperature. */
public class ChargeStatsPreference extends Preference {

    private String mState = "";
    private String mPower = "";
    private String mLevel = "";
    private String mTemp = "";
    private boolean mPlugged;

    public ChargeStatsPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.charge_stats);
    }

    /** @param battery the sticky ACTION_BATTERY_CHANGED intent */
    void update(Intent battery, BatteryManager bm) {
        Context c = getContext();
        String none = c.getString(R.string.stats_none);
        if (battery == null) return;

        int plugged = battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        int status = battery.getIntExtra(BatteryManager.EXTRA_STATUS,
                BatteryManager.BATTERY_STATUS_UNKNOWN);
        int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int tempTenths = battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
        int voltageMv = battery.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);

        boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING;
        mPlugged = plugged != 0;
        if (!mPlugged) {
            mState = c.getString(R.string.stats_unplugged);
        } else if (status == BatteryManager.BATTERY_STATUS_FULL) {
            mState = c.getString(R.string.stats_full);
        } else if (charging) {
            mState = c.getString(R.string.stats_charging);
        } else {
            mState = c.getString(R.string.stats_not_charging);
        }

        mPower = none;
        if (charging && bm != null && voltageMv > 0) {
            long currentUa = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
            if (currentUa != Long.MIN_VALUE && currentUa != 0) {
                double watts = Math.abs(currentUa) / 1e6 * voltageMv / 1e3;
                mPower = String.format(Locale.getDefault(), "%.1f W", watts);
            }
        }
        mLevel = level >= 0 && scale > 0 ? (level * 100 / scale) + "%" : none;
        mTemp = tempTenths != Integer.MIN_VALUE
                ? String.format(Locale.getDefault(), "%.0f°C", tempTenths / 10f) : none;
        notifyChanged();
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        ((TextView) holder.findViewById(R.id.state)).setText(mState);
        ((TextView) holder.findViewById(R.id.power)).setText(mPower);
        ((TextView) holder.findViewById(R.id.level)).setText(mLevel);
        ((TextView) holder.findViewById(R.id.temp)).setText(mTemp);
        // Dim the plug while nothing is attached
        ((ImageView) holder.findViewById(R.id.state_icon)).setAlpha(mPlugged ? 1f : 0.38f);
    }
}
