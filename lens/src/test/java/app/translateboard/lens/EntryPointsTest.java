package app.translateboard.lens;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.provider.Settings;
import android.service.quicksettings.Tile;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowSettings;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class EntryPointsTest {
    @Test
    public void tileIsShownAsAvailableAndStartsCapture() {
        final LensTileService tile = Robolectric.setupService(LensTileService.class);
        tile.onStartListening();
        assertEquals(Tile.STATE_ACTIVE, tile.getQsTile().getState());
        tile.onClick();
        final Intent started = Shadows.shadowOf(RuntimeEnvironment.getApplication())
                .getNextStartedActivity();
        assertNotNull("tile did not start anything", started);
        assertEquals(CaptureActivity.class.getName(), started.getComponent().getClassName());
    }

    @Test
    public void captureActivityAsksForScreenCapturePermission() {
        final CaptureActivity a = Robolectric.buildActivity(CaptureActivity.class).setup().get();
        final org.robolectric.shadows.ShadowActivity.IntentForResult consent =
                Shadows.shadowOf(a).getNextStartedActivityForResult();
        assertNotNull("no consent dialog requested", consent);
        assertTrue(!a.isFinishing());
    }

    @Test
    public void bubbleButtonAsksForOverlayPermissionFirst() {
        ShadowSettings.setCanDrawOverlays(false);
        final MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        a.findViewById(R.id.bubble).performClick();
        final Intent started = Shadows.shadowOf(a).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, started.getAction());
    }

    @Test
    public void bubbleButtonStartsConsentWhenAllowed() {
        ShadowSettings.setCanDrawOverlays(true);
        final MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        a.findViewById(R.id.bubble).performClick();
        ShadowLooper.idleMainLooper();
        final Intent started = Shadows.shadowOf(a).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(CaptureActivity.class.getName(), started.getComponent().getClassName());
        assertTrue(started.getBooleanExtra(CaptureActivity.EXTRA_START_BUBBLE, false));
    }
}
