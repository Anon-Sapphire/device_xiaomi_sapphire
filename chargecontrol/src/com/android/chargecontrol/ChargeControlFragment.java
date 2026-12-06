/*
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.chargecontrol;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.AsyncTask;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import com.android.settingslib.widget.SettingsBasePreferenceFragment;

public class ChargeControlFragment extends SettingsBasePreferenceFragment {

    private static final String[] MODES = {
            ChargeUtils.MODE_SLOW, ChargeUtils.MODE_FAST, ChargeUtils.MODE_SUPER};
    // current_now is not broadcast on every change
    private static final long STATS_REFRESH_MS = 2000;

    private final ChargeModePreference[] mModes = new ChargeModePreference[MODES.length];
    private ChargeStatsPreference mStats;
    private BatteryManager mBatteryManager;
    private final Handler mHandler = new Handler(Looper.getMainLooper());

    private final BroadcastReceiver mBatteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            mStats.update(intent, mBatteryManager);
        }
    };

    private final Runnable mRefresh = new Runnable() {
        @Override
        public void run() {
            Intent battery = requireContext().registerReceiver(null,
                    new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            mStats.update(battery, mBatteryManager);
            mHandler.postDelayed(this, STATS_REFRESH_MS);
        }
    };

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        // Same device protected store the app reads before unlock
        getPreferenceManager().setStorageDeviceProtected();
        addPreferencesFromResource(R.xml.charge_control_settings);
        mStats = findPreference("charge_stats");
        mBatteryManager = requireContext().getSystemService(BatteryManager.class);

        for (int i = 0; i < MODES.length; i++) {
            final String mode = MODES[i];
            // Keys are charge_mode_slow, charge_mode_fast and charge_mode_super
            mModes[i] = findPreference(ChargeUtils.KEY_CHARGE_MODE + "_" + mode);
            mModes[i].setOnPreferenceClickListener(p -> {
                select(mode);
                return true;
            });
        }
        updateMode();
    }

    @Override
    public void onResume() {
        super.onResume();
        requireContext().registerReceiver(mBatteryReceiver,
                new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        mHandler.post(mRefresh);
    }

    @Override
    public void onPause() {
        super.onPause();
        mHandler.removeCallbacks(mRefresh);
        requireContext().unregisterReceiver(mBatteryReceiver);
    }

    private void updateMode() {
        String mode = ChargeUtils.getMode(requireContext());
        for (int i = 0; i < MODES.length; i++) {
            mModes[i].setChecked(MODES[i].equals(mode));
        }
    }

    private void select(String mode) {
        ChargeUtils.getPrefs(requireContext()).edit()
                .putString(ChargeUtils.KEY_CHARGE_MODE, mode).apply();
        AsyncTask.THREAD_POOL_EXECUTOR.execute(() -> ChargeUtils.applyMode(mode));
        updateMode();
    }
}
