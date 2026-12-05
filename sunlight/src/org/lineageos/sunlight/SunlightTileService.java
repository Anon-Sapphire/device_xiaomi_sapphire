/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.sunlight;

import android.graphics.drawable.Icon;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Quick Settings tile: turns Sunlight mode on and off. */
public class SunlightTileService extends TileService {

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        Sunlight.setEnabled(this, !Sunlight.isEnabled(this));
        updateTile();
    }

    private void updateTile() {
        Tile tile = getQsTile();
        if (tile == null) return;
        boolean enabled = Sunlight.isEnabled(this);
        tile.setLabel(getString(R.string.tile_label));
        tile.setSubtitle(enabled
                ? getString(Sunlight.whenTitleRes(Sunlight.getWhen(this)))
                : getString(R.string.status_off));
        tile.setIcon(Icon.createWithResource(this, R.drawable.ic_sunlight));
        tile.setState(enabled ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.updateTile();
    }
}
