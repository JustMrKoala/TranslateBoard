package app.translateboard.lens;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.widget.Toast;

/** Hands text to the TranslateBoard keyboard's translation window. */
final class Translate {
    static final String KEYBOARD_PACKAGE = "app.translateboard.keyboard";
    static final String POPUP_CLASS =
            "com.android.inputmethod.latin.translateboard.TranslatePopupActivity";

    private Translate() {}

    static boolean isKeyboardInstalled(final Context c) {
        try {
            c.getPackageManager().getPackageInfo(KEYBOARD_PACKAGE, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    static Intent intent(final String text) {
        return new Intent(Intent.ACTION_SEND)
                .setComponent(new ComponentName(KEYBOARD_PACKAGE, POPUP_CLASS))
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, text);
    }

    static void open(final Context c, final String text) {
        try {
            c.startActivity(intent(text));
        } catch (ActivityNotFoundException | SecurityException e) {
            copy(c, text);
            Toast.makeText(c, R.string.keyboard_missing, Toast.LENGTH_LONG).show();
        }
    }

    static void copy(final Context c, final String text) {
        c.getSystemService(ClipboardManager.class)
                .setPrimaryClip(ClipData.newPlainText("text", text));
    }
}
