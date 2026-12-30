package app.homebound;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.webkit.JavascriptInterface;

/** Restored from the original SayLess 0.4.0 Android build. */
public class NotifyBridge {
    private static final String CH_ID = "homebound_chat";
    private final Activity act;

    public NotifyBridge(Activity activity) {
        this.act = activity;
    }

    @JavascriptInterface
    public boolean notifyOK() {
        return Build.VERSION.SDK_INT < 33 || this.act.checkSelfPermission("android.permission.POST_NOTIFICATIONS") == 0;
    }

    @JavascriptInterface
    public String notifyState() {
        return (!notifyOK() && Build.VERSION.SDK_INT >= 33) ? this.act.getSharedPreferences("homebound", 0).getBoolean("perm.ntf.asked", false) ? "denied" : "prompt" : "granted";
    }

    @JavascriptInterface
    public void requestPermission() {
        if (Build.VERSION.SDK_INT < 33) {
            return;
        }
        try {
            this.act.getSharedPreferences("homebound", 0).edit().putBoolean("perm.ntf.asked", true).apply();
            this.act.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        NotifyBridge.this.act.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2102);
                    } catch (Exception unused) {
                    }
                }
            });
        } catch (Exception unused) {
        }
    }

    @JavascriptInterface
    public void openNotifySettings() {
        try {
            this.act.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Intent intent;
                    try {
                        if (Build.VERSION.SDK_INT < 26) {
                            intent = new Intent("android.settings.APPLICATION_DETAILS_SETTINGS", Uri.parse("package:" + NotifyBridge.this.act.getPackageName()));
                        } else {
                            intent = new Intent("android.settings.APP_NOTIFICATION_SETTINGS");
                            intent.putExtra("android.provider.extra.APP_PACKAGE", NotifyBridge.this.act.getPackageName());
                        }
                        intent.addFlags(268435456);
                        NotifyBridge.this.act.startActivity(intent);
                    } catch (Exception unused) {
                    }
                }
            });
        } catch (Exception unused) {
        }
    }

    private void ensureChannel(NotificationManager notificationManager) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel notificationChannel = new NotificationChannel("homebound_chat", "对话", 3);
            notificationChannel.setDescription("它把话说完时提醒你");
            notificationManager.createNotificationChannel(notificationChannel);
        }
    }

    @JavascriptInterface
    public String notify(String str, String str2) {
        Notification.Builder builder;
        if (!notifyOK()) {
            return "ERR:NOPERM";
        }
        try {
            NotificationManager notificationManager = (NotificationManager) this.act.getSystemService("notification");
            if (notificationManager == null) {
                return "ERR:拿不到通知服务";
            }
            ensureChannel(notificationManager);
            if (Build.VERSION.SDK_INT >= 26) {
                builder = new Notification.Builder(this.act, "homebound_chat");
            } else {
                builder = new Notification.Builder(this.act);
            }
            if (str == null) {
                str = "回家";
            }
            Notification.Builder contentTitle = builder.setContentTitle(str);
            if (str2 == null) {
                str2 = "它说完了";
            }
            contentTitle.setContentText(str2).setSmallIcon(17301659).setAutoCancel(true).setDefaults(-1);
            notificationManager.notify(1001, builder.build());
            return "OK";
        } catch (Exception e) {
            return "ERR:" + e.getMessage();
        }
    }

    @JavascriptInterface
    public String clear() {
        try {
            NotificationManager notificationManager = (NotificationManager) this.act.getSystemService("notification");
            if (notificationManager == null) {
                return "OK";
            }
            notificationManager.cancel(1001);
            return "OK";
        } catch (Exception e) {
            return "ERR:" + e.getMessage();
        }
    }
}
