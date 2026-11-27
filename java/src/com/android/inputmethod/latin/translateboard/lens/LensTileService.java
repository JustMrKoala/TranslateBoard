package com.android.inputmethod.latin.translateboard.lens;

import com.android.inputmethod.latin.R;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;

/** Quick settings tile "Translate screen" (same as the keyboard's screen translate chip). */
public final class LensTileService extends TileService {
    private static final String TAG = "LensTile";

    @Override
    public void onStartListening() {
        final Tile tile = getQsTile();
        if (tile == null) return;
        // An action tile: shown as available (a grey tile looks switched off).
        tile.setState(Tile.STATE_ACTIVE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.setSubtitle(getString(R.string.lens_tile_subtitle));
        }
        tile.updateTile();
    }

    @Override
    public void onClick() {
        final Intent intent = CaptureActivity.intent(this);
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            } else {
                startActivityAndCollapse(intent);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "startActivityAndCollapse failed, falling back", e);
            try {
                startActivity(intent);
            } catch (RuntimeException e2) {
                Log.e(TAG, "cannot start capture", e2);
            }
        }
    }
}
