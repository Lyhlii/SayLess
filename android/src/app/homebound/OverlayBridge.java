package app.homebound;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.webkit.JavascriptInterface;

/** Restored from the original SayLess 0.4.0 Android build. */
public class OverlayBridge {
    private final Activity a;

    public OverlayBridge(Activity activity) {
        this.a = activity;
    }

    @JavascriptInterface
    public String status() {
        boolean zCanDrawOverlays = Settings.canDrawOverlays(this.a);
        boolean zCapturing = OverlayService.capturing();
        boolean z = this.a.getSharedPreferences("homebound", 0).getBoolean("overlay.on", false);
        StringBuilder sb = new StringBuilder();
        sb.append(zCanDrawOverlays ? "1" : "0");
        sb.append("|");
        sb.append(zCapturing ? "1" : "0");
        sb.append("|");
        sb.append(z ? "1" : "0");
        return sb.toString();
    }

    @JavascriptInterface
    public String on() {
        if (!Settings.canDrawOverlays(this.a)) {
            return "ERR:先给悬浮窗权限";
        }
        this.a.getSharedPreferences("homebound", 0).edit().putBoolean("overlay.on", true).apply();
        OverlayService.start(this.a);
        return "OK";
    }

    @JavascriptInterface
    public String off() {
        this.a.getSharedPreferences("homebound", 0).edit().putBoolean("overlay.on", false).apply();
        OverlayService.stop(this.a);
        return "OK";
    }

    @JavascriptInterface
    public void askDraw() {
        try {
            this.a.startActivity(new Intent("android.settings.action.MANAGE_OVERLAY_PERMISSION", Uri.parse("package:" + this.a.getPackageName())));
        } catch (Throwable unused) {
        }
    }

    @JavascriptInterface
    public void askCap() {
        try {
            Intent intent = new Intent(this.a, CaptureActivity.class);
            intent.putExtra("want", "tr");
            this.a.startActivity(intent);
        } catch (Throwable unused) {
        }
    }
}
