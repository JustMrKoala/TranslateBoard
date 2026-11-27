package app.translateboard.lens;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;

/** Quick settings tile "Translate screen". */
public final class LensTileService extends TileService {
    private static final String TAG = "LensTile";

    static void refresh(final Context c) {
        try {
            requestListeningState(c, new ComponentName(c, LensTileService.class));
        } catch (RuntimeException ignored) {
        }
    }

    @Override
    public void onStartListening() {
        final Tile tile = getQsTile();
        if (tile == null) return;
        // An action tile: always shown as available (a grey tile looks switched off).
        tile.setState(Tile.STATE_ACTIVE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.setSubtitle(getString(LensService.isBubbleRunning()
                    ? R.string.tile_subtitle_ready : R.string.tile_subtitle));
        }
        tile.updateTile();
    }

    @Override
    public void onClick() {
        final Intent intent = new Intent(this, CaptureActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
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
