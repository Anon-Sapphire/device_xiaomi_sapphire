/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.xiaomiparts;

import android.content.ContentResolver;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.os.UserHandle;
import android.provider.Settings;

import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.widget.SettingsBasePreferenceFragment;

import lineageos.providers.LineageSettings;

/**
 * Pocket mode. SystemUI blocks touches when the phone wakes up covered, and the power manager can
 * ignore a double tap then. This page only writes the two settings they read.
 */
public class PocketFragment extends SettingsBasePreferenceFragment
        implements SensorEventListener {

    /** Read by MistouchSettingsRepository in SystemUI. */
    private static final String KEY_BLOCK_TOUCHES = "nt_mistouch_prevention_enable";

    /** Same limit as MistouchSensorRepository in SystemUI. */
    private static final float NEAR_CM = 4f;

    private SwitchPreferenceCompat mBlockTouches;
    private SwitchPreferenceCompat mDoubleTap;
    private Preference mSensorState;
    private SensorManager mSensorManager;
    private Sensor mProximity;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.pocket_settings, rootKey);
        final ContentResolver resolver = requireContext().getContentResolver();
        mSensorManager = requireContext().getSystemService(SensorManager.class);
        mProximity = mSensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY);

        mBlockTouches = findPreference("block_touches");
        mBlockTouches.setOnPreferenceChangeListener((pref, value) ->
                Settings.Secure.putIntForUser(resolver, KEY_BLOCK_TOUCHES,
                        (Boolean) value ? 1 : 0, UserHandle.USER_CURRENT));

        mDoubleTap = findPreference("double_tap");
        mDoubleTap.setVisible(lineageBool("config_proximityCheckOnWake"));
        mDoubleTap.setOnPreferenceChangeListener((pref, value) ->
                LineageSettings.System.putIntForUser(resolver,
                        LineageSettings.System.PROXIMITY_ON_WAKE,
                        (Boolean) value ? 1 : 0, UserHandle.USER_CURRENT));

        mSensorState = findPreference("sensor");
        mSensorState.setVisible(mProximity != null);
        mSensorState.setSummary(R.string.pocket_sensor_clear);
    }

    @Override
    public void onResume() {
        super.onResume();
        final ContentResolver resolver = requireContext().getContentResolver();
        mBlockTouches.setChecked(Settings.Secure.getIntForUser(resolver, KEY_BLOCK_TOUCHES, 0,
                UserHandle.USER_CURRENT) == 1);
        mDoubleTap.setChecked(LineageSettings.System.getIntForUser(resolver,
                LineageSettings.System.PROXIMITY_ON_WAKE,
                lineageBool("config_proximityCheckOnWakeEnabledByDefault") ? 1 : 0,
                UserHandle.USER_CURRENT) == 1);
        if (mProximity != null) {
            mSensorManager.registerListener(this, mProximity, SensorManager.SENSOR_DELAY_NORMAL);
        }
    }

    /** The power manager falls back to these values, so the page has to show the same. */
    private boolean lineageBool(String name) {
        final int id = getResources().getIdentifier(name, "bool", "lineageos.platform");
        return id != 0 && getResources().getBoolean(id);
    }

    @Override
    public void onPause() {
        mSensorManager.unregisterListener(this);
        super.onPause();
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        final float distance = event.values[0];
        final boolean near = distance < NEAR_CM && distance < mProximity.getMaximumRange();
        mSensorState.setSummary(near ? R.string.pocket_sensor_covered
                : R.string.pocket_sensor_clear);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }
}
