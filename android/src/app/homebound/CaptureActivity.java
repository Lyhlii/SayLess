package app.homebound;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;

/** Restored from the original SayLess 0.4.0 Android build. */
public class CaptureActivity extends Activity {
    private static final int REQ = 31;

    @Override
    protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        if (bundle != null) {
            finish();
            return;
        }
        try {
            startActivityForResult(((MediaProjectionManager) getSystemService("media_projection")).createScreenCaptureIntent(), 31);
        } catch (Throwable unused) {
            relay(0, null);
        }
    }

    @Override
    protected void onActivityResult(int i, int i2, Intent intent) {
        super.onActivityResult(i, i2, intent);
        if (i == 31) {
            relay(i2, intent);
        }
    }

    private void relay(int i, Intent intent) {
        try {
            Intent intent2 = new Intent(this, OverlayService.class);
            intent2.setAction("app.homebound.PROJ");
            intent2.putExtra("code", i);
            if (intent != null) {
                intent2.putExtra("data", intent);
            }
            startService(intent2);
        } catch (Throwable unused) {
        }
        finish();
    }
}
