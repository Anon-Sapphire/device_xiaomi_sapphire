/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.xiaomiparts;

import android.os.Bundle;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.collapsingtoolbar.R;

/** "Xiaomi Parts": one Settings entry that collects the device's own settings pages. */
public class XiaomiPartsActivity extends CollapsingToolbarBaseActivity {

    private static final String TAG_PARTS = "xiaomi_parts";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction().replace(R.id.content_frame,
                    new XiaomiPartsFragment(), TAG_PARTS).commit();
        }
    }
}
