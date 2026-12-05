/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.sunlight;

import android.app.AlertDialog;
import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Icon;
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
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.widget.FooterPreference;
import com.android.settingslib.widget.SettingsBasePreferenceFragment;

public class SunlightFragment extends SettingsBasePreferenceFragment {

    private SwitchPreferenceCompat mEnabled;
    private Preference mWhen;
    private SunlightStatusPreference mStatus;
    private Preference mAddTile;
    private FooterPreference mFooter;
    private SunlightController mController;
    private final Handler mHandler = new Handler(Looper.getMainLooper());

    private final Runnable mRefreshStatus = () -> {
        if (isAdded()) mStatus.update(mController);
    };

    // Called on the controller thread
    private final Runnable mControllerListener = () -> {
        mHandler.removeCallbacks(mRefreshStatus);
        mHandler.post(mRefreshStatus);
    };

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        addPreferencesFromResource(R.xml.sunlight_settings);
        mController = SunlightController.get(requireContext());
        mEnabled = findPreference(Sunlight.KEY_ENABLED);
        mWhen = findPreference(Sunlight.KEY_WHEN);
        mStatus = findPreference("status");
        mAddTile = findPreference("add_tile");
        mFooter = findPreference("footer");

        mEnabled.setOnPreferenceChangeListener((p, value) -> {
            Sunlight.setEnabled(requireContext(), (Boolean) value);
            updateViews((Boolean) value);
            return true;
        });
        mWhen.setOnPreferenceClickListener(p -> {
            showPicker();
            return true;
        });
        mAddTile.setOnPreferenceClickListener(p -> {
            requestAddTile();
            return true;
        });
        updateViews(Sunlight.isEnabled(requireContext()));
    }

    @Override
    public void onResume() {
        super.onResume();
        mController.addListener(mControllerListener);
        updateViews(Sunlight.isEnabled(requireContext()));
    }

    @Override
    public void onPause() {
        super.onPause();
        mController.removeListener(mControllerListener);
        mHandler.removeCallbacks(mRefreshStatus);
    }

    private void updateViews(boolean enabled) {
        Context context = requireContext();
        String when = Sunlight.getWhen(context);

        mEnabled.setChecked(enabled);
        mEnabled.setIcon(enabled ? R.drawable.ic_sun_badge : R.drawable.ic_sun_badge_off);
        mEnabled.setSummary(enabled ? R.string.enable_summary_on : R.string.enable_summary_off);
        mWhen.setEnabled(enabled);
        mWhen.setIcon(Sunlight.whenBadgeRes(when));
        mWhen.setSummary(Sunlight.whenTitleRes(when));
        mStatus.setEnabled(enabled);

        String title = getString(R.string.footer_title);
        SpannableStringBuilder footer = new SpannableStringBuilder(title);
        footer.setSpan(new StyleSpan(Typeface.BOLD), 0, title.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        footer.append('\n').append(getString(Sunlight.whenFooterRes(when)))
                .append(' ').append(getString(R.string.footer_common))
                .append("\n\n").append(getString(R.string.footer_tags));
        mFooter.setTitle(footer);

        mStatus.update(mController);
    }

    private void showPicker() {
        final Context context = requireContext();
        final String current = Sunlight.getWhen(context);
        final LayoutInflater inflater = LayoutInflater.from(context);
        BaseAdapter adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return Sunlight.WHEN_ALL.length;
            }

            @Override
            public Object getItem(int position) {
                return Sunlight.WHEN_ALL[position];
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View view, ViewGroup parent) {
                if (view == null) {
                    view = inflater.inflate(R.layout.sunlight_choice, parent, false);
                }
                String when = Sunlight.WHEN_ALL[position];
                ((ImageView) view.findViewById(R.id.icon)).setImageResource(
                        Sunlight.whenBadgeRes(when));
                ((TextView) view.findViewById(R.id.title)).setText(Sunlight.whenTitleRes(when));
                ((TextView) view.findViewById(R.id.summary)).setText(
                        Sunlight.whenShortRes(when));
                ((RadioButton) view.findViewById(R.id.radio)).setChecked(when.equals(current));
                return view;
            }
        };
        new AlertDialog.Builder(context)
                .setTitle(R.string.when_title)
                .setAdapter(adapter, (d, which) -> {
                    Sunlight.setWhen(context, Sunlight.WHEN_ALL[which]);
                    updateViews(Sunlight.isEnabled(context));
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void requestAddTile() {
        Context context = requireContext();
        StatusBarManager sbm = context.getSystemService(StatusBarManager.class);
        if (sbm == null) return;
        sbm.requestAddTileService(
                new ComponentName(context, SunlightTileService.class),
                getString(R.string.tile_label),
                Icon.createWithResource(context, R.drawable.ic_sunlight),
                context.getMainExecutor(),
                result -> {
                    if (!isAdded()) return;
                    if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) {
                        mAddTile.setSummary(R.string.add_tile_added);
                    } else if (result
                            == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) {
                        mAddTile.setSummary(R.string.add_tile_already);
                    }
                });
    }
}
