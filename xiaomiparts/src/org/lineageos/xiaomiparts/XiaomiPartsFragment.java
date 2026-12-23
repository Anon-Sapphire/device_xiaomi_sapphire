/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.xiaomiparts;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;

import androidx.preference.Preference;
import androidx.preference.PreferenceGroup;

import com.android.settingslib.widget.SettingsBasePreferenceFragment;

/**
 * Lists the device settings pages. An entry whose app is not installed is removed, and a
 * category left empty is removed too, so the page only shows what this build ships.
 */
public class XiaomiPartsFragment extends SettingsBasePreferenceFragment {

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.xiaomi_parts, rootKey);
        hideMissing(getPreferenceScreen());
    }

    private void hideMissing(PreferenceGroup group) {
        final PackageManager pm = requireContext().getPackageManager();
        for (int i = group.getPreferenceCount() - 1; i >= 0; i--) {
            final Preference pref = group.getPreference(i);
            if (pref instanceof PreferenceGroup) {
                final PreferenceGroup child = (PreferenceGroup) pref;
                hideMissing(child);
                if (child.getPreferenceCount() == 0) {
                    group.removePreference(child);
                }
                continue;
            }
            final Intent intent = pref.getIntent();
            if (intent != null && intent.resolveActivity(pm) == null) {
                group.removePreference(pref);
            }
        }
    }
}
