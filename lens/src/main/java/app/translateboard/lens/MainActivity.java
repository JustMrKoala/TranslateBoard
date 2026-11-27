package app.translateboard.lens;

import android.app.Activity;
import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.net.Uri;
import android.provider.MediaStore;
import android.provider.Settings;
import android.widget.Button;
import android.widget.Toast;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;

/** Explains the app, adds the tile, and picks the OCR languages. */
public final class MainActivity extends Activity {
    private static final int REQUEST_IMAGE = 1;
    /** Waiting for the user to grant "display over other apps". */
    private boolean mWaitingForOverlayPermission;

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        final View addTile = findViewById(R.id.add_tile);
        if (Build.VERSION.SDK_INT >= 33) {
            addTile.setOnClickListener(v -> getSystemService(StatusBarManager.class)
                    .requestAddTileService(new ComponentName(this, LensTileService.class),
                            getString(R.string.tile_label),
                            Icon.createWithResource(this, R.drawable.ic_tile),
                            getMainExecutor(), result -> { }));
        } else {
            addTile.setVisibility(View.GONE);
        }
        findViewById(R.id.bubble).setOnClickListener(v -> toggleBubble());
        findViewById(R.id.pick_image).setOnClickListener(v -> {
            final Intent pick = Build.VERSION.SDK_INT >= 33
                    ? new Intent(MediaStore.ACTION_PICK_IMAGES)
                    : new Intent(Intent.ACTION_GET_CONTENT).setType("image/*");
            startActivityForResult(pick, REQUEST_IMAGE);
        });

        final LinearLayout box = findViewById(R.id.languages);
        final List<String> selected = LensSettings.languages(this);
        for (final String lang : LensSettings.LANGUAGES) {
            final CheckBox cb = new CheckBox(this);
            cb.setText(LensSettings.displayName(lang));
            cb.setTag(lang);
            cb.setChecked(selected.contains(lang));
            cb.setOnCheckedChangeListener((b, checked) -> saveLanguages(box));
            box.addView(cb);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        findViewById(R.id.keyboard_missing).setVisibility(
                Translate.isKeyboardInstalled(this) ? View.GONE : View.VISIBLE);
        if (mWaitingForOverlayPermission && Settings.canDrawOverlays(this)) {
            mWaitingForOverlayPermission = false;
            startBubble();
        }
        updateBubbleButton();
    }

    @Override
    public void onWindowFocusChanged(final boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) updateBubbleButton();
    }

    private void updateBubbleButton() {
        ((Button) findViewById(R.id.bubble)).setText(LensService.isBubbleRunning()
                ? R.string.main_bubble_stop : R.string.main_bubble_start);
    }

    private void toggleBubble() {
        if (LensService.isBubbleRunning()) {
            LensService.stop(this);
            findViewById(R.id.bubble).postDelayed(this::updateBubbleButton, 300);
            return;
        }
        if (!Settings.canDrawOverlays(this)) {
            mWaitingForOverlayPermission = true;
            Toast.makeText(this, R.string.main_overlay_permission, Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        startBubble();
    }

    private void startBubble() {
        // So the "Stop" action in the notification is visible (Android 13+).
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(
                android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {
                    android.Manifest.permission.POST_NOTIFICATIONS }, 2);
        }
        startActivity(CaptureActivity.startBubbleIntent(this));
        // Go back to the home screen, where the button is useful.
        moveTaskToBack(true);
    }

    private void saveLanguages(final LinearLayout box) {
        final List<String> langs = new ArrayList<>();
        for (int i = 0; i < box.getChildCount(); i++) {
            final CheckBox cb = (CheckBox) box.getChildAt(i);
            if (cb.isChecked()) langs.add((String) cb.getTag());
        }
        LensSettings.setLanguages(this, langs);
    }

    @Override
    protected void onActivityResult(final int requestCode, final int resultCode,
            final Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_IMAGE && resultCode == RESULT_OK && data != null
                && data.getData() != null) {
            startActivity(ResultActivity.forUri(this, data.getData()));
        }
    }
}
