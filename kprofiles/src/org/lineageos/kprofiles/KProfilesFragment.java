/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.kprofiles;

import android.app.AlertDialog;
import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.service.quicksettings.TileService;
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

/** Settings > Battery > KProfiles. */
public class KProfilesFragment extends SettingsBasePreferenceFragment {

    private Preference mProfile;
    private SwitchPreferenceCompat mAuto;
    private Preference mAddTile;
    private FooterPreference mFooter;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        addPreferencesFromResource(R.xml.kprofiles);
        mProfile = findPreference("profile");
        mAuto = findPreference("auto_battery");
        mAddTile = findPreference("add_tile");
        mFooter = findPreference("footer");

        mProfile.setOnPreferenceClickListener(p -> {
            showPicker();
            return true;
        });
        mAuto.setOnPreferenceChangeListener((p, value) -> {
            Profiles.setAuto((Boolean) value);
            refresh();
            // refresh() already set the switch to what is in effect
            return false;
        });
        mAddTile.setOnPreferenceClickListener(p -> {
            requestAddTile();
            return true;
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        // The tile may have changed it meanwhile
        refresh();
    }

    private void refresh() {
        String mode = Profiles.get();
        mProfile.setSummary(Profiles.titleRes(mode));
        mProfile.setIcon(Profiles.badgeRes(mode));
        mAuto.setChecked(Profiles.getAuto());

        String title = getString(R.string.footer_mode, getString(Profiles.titleRes(mode)));
        SpannableStringBuilder footer = new SpannableStringBuilder(title);
        footer.setSpan(new StyleSpan(Typeface.BOLD), 0, title.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        footer.append('\n').append(getString(Profiles.summaryRes(mode)))
                .append("\n\n").append(getString(Profiles.tagsRes(mode)));
        mFooter.setTitle(footer);
    }

    private void select(String mode) {
        Profiles.set(mode);
        refresh();
        TileService.requestListeningState(requireContext(),
                new ComponentName(requireContext(), KProfilesTileService.class));
    }

    private void showPicker() {
        final String current = Profiles.get();
        final LayoutInflater inflater = LayoutInflater.from(requireContext());
        BaseAdapter adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return Profiles.ALL.length;
            }

            @Override
            public Object getItem(int position) {
                return Profiles.ALL[position];
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View view, ViewGroup parent) {
                if (view == null) {
                    view = inflater.inflate(R.layout.kprofiles_choice, parent, false);
                }
                String mode = Profiles.ALL[position];
                ((ImageView) view.findViewById(R.id.icon)).setImageResource(
                        Profiles.badgeRes(mode));
                ((TextView) view.findViewById(R.id.title)).setText(Profiles.titleRes(mode));
                ((TextView) view.findViewById(R.id.summary)).setText(Profiles.shortRes(mode));
                ((RadioButton) view.findViewById(R.id.radio)).setChecked(mode.equals(current));
                return view;
            }
        };
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.profile_title)
                .setAdapter(adapter, (d, which) -> select(Profiles.ALL[which]))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void requestAddTile() {
        Context context = requireContext();
        StatusBarManager sbm = context.getSystemService(StatusBarManager.class);
        if (sbm == null) return;
        sbm.requestAddTileService(
                new ComponentName(context, KProfilesTileService.class),
                getString(R.string.tile_label),
                Icon.createWithResource(context, R.drawable.ic_kprofile_balanced),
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
