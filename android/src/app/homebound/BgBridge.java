package app.homebound;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.webkit.JavascriptInterface;

/** Restored from the original SayLess 0.4.0 Android build. */
public class BgBridge {
    private final Activity act;
    private final SharedPreferences sp;

    public BgBridge(Activity activity) {
        this.act = activity;
        this.sp = activity.getSharedPreferences("homebound", 0);
    }

    @JavascriptInterface
    public String start() {
        this.sp.edit().putString("homebound.bg.on", "1").apply();
        try {
            Intent intent = new Intent(this.act, PushService.class);
            if (Build.VERSION.SDK_INT >= 26) {
                this.act.startForegroundService(intent);
                return "OK";
            }
            this.act.startService(intent);
            return "OK";
        } catch (Exception e) {
            return "ERR:" + e.getMessage();
        }
    }

    @JavascriptInterface
    public String stop() {
        this.sp.edit().putString("homebound.bg.on", "0").apply();
        try {
            this.act.stopService(new Intent(this.act, PushService.class));
            return "OK";
        } catch (Exception e) {
            return "ERR:" + e.getMessage();
        }
    }

    @JavascriptInterface
    public String on() {
        return this.sp.getString("homebound.bg.on", "0");
    }

    @JavascriptInterface
    public String battery() {
        try {
            Intent intent = new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            intent.setData(Uri.parse("package:" + act.getPackageName()));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            act.startActivity(intent);
        } catch (Exception unavailable) {
            try {
                Intent intent = new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                act.startActivity(intent);
            } catch (Exception e) {
                return "ERR:" + e.getMessage();
            }
        }
        return "OK";
    }
}
