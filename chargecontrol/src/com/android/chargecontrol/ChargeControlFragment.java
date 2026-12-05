/*
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.chargecontrol;

import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Typeface;
import android.os.AsyncTask;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.RadioButton;
import android.widget.TextView;

import androidx.preference.Preference;

import com.android.settingslib.widget.FooterPreference;
import com.android.settingslib.widget.SettingsBasePreferenceFragment;

public class ChargeControlFragment extends SettingsBasePreferenceFragment {

    private static final String[] MODES = {
            ChargeUtils.MODE_SLOW, ChargeUtils.MODE_FAST, ChargeUtils.MODE_SUPER};
    // current_now is not broadcast on every change
    private static final long STATS_REFRESH_MS = 2000;

    private Preference mMode;
    private ChargeStatsPreference mStats;
    private FooterPreference mFooter;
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
        mMode = findPreference(ChargeUtils.KEY_CHARGE_MODE);
        mStats = findPreference("charge_stats");
        mFooter = findPreference("charge_mode_footer");
        mBatteryManager = requireContext().getSystemService(BatteryManager.class);

        mMode.setOnPreferenceClickListener(p -> {
            showPicker();
            return true;
        });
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
        mMode.setSummary(ChargeUtils.titleRes(mode));
        mMode.setIcon(ChargeUtils.badgeRes(mode));

        String title = getString(R.string.footer_mode, getString(ChargeUtils.titleRes(mode)));
        SpannableStringBuilder footer = new SpannableStringBuilder(title);
        footer.setSpan(new StyleSpan(Typeface.BOLD), 0, title.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        footer.append('\n').append(getString(ChargeUtils.summaryRes(mode)))
                .append("\n\n").append(getString(ChargeUtils.tagsRes(mode)));
        mFooter.setTitle(footer);
    }

    private void select(String mode) {
        ChargeUtils.getPrefs(requireContext()).edit()
                .putString(ChargeUtils.KEY_CHARGE_MODE, mode).apply();
        AsyncTask.THREAD_POOL_EXECUTOR.execute(() -> ChargeUtils.applyMode(mode));
        updateMode();
    }

    private void showPicker() {
        final String current = ChargeUtils.getMode(requireContext());
        final LayoutInflater inflater = LayoutInflater.from(requireContext());
        BaseAdapter adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return MODES.length;
            }

            @Override
            public Object getItem(int position) {
                return MODES[position];
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View view, ViewGroup parent) {
                if (view == null) {
                    view = inflater.inflate(R.layout.charge_mode_choice, parent, false);
                }
                String mode = MODES[position];
                ((ImageView) view.findViewById(R.id.icon)).setImageResource(
                        ChargeUtils.badgeRes(mode));
                ((TextView) view.findViewById(R.id.title)).setText(ChargeUtils.titleRes(mode));
                ((TextView) view.findViewById(R.id.summary)).setText(
                        ChargeUtils.shortRes(mode));
                ((RadioButton) view.findViewById(R.id.radio)).setChecked(mode.equals(current));
                return view;
            }
        };
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.charge_mode_title)
                .setAdapter(adapter, (d, which) -> select(MODES[which]))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
