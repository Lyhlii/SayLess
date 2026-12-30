package app.homebound;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.CalendarContract;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.HashSet;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Restored from the original SayLess 0.4.0 Android build. */
public class FileBridge {
    private final Activity act;

    public FileBridge(Activity activity) {
        this.act = activity;
    }

    @JavascriptInterface
    public String saveFile(String data, String name, String mime) {
        if (data == null || name == null) return "ERR:参数为空";
        if (name.isEmpty() || name.contains("/") || name.contains("\\") || name.equals("..") || name.equals(".")) {
            return "ERR:文件名无效";
        }
        byte[] bytes;
        try {
            bytes = Base64.decode(data, Base64.DEFAULT);
        } catch (Exception e) {
            return "ERR:数据解码失败";
        }
        if (Build.VERSION.SDK_INT >= 29) {
            Uri dest = null;
            try {
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, name);
                values.put(MediaStore.Downloads.MIME_TYPE, mime);
                values.put(MediaStore.Downloads.IS_PENDING, 1);
                dest = act.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (dest == null) return "ERR:创建文件失败";
                try (OutputStream out = act.getContentResolver().openOutputStream(dest)) {
                    if (out == null) throw new IOException("打开文件失败");
                    out.write(bytes);
                }
                values.clear();
                values.put(MediaStore.Downloads.IS_PENDING, 0);
                act.getContentResolver().update(dest, values, null, null);
                return "OK:" + dest;
            } catch (Exception e) {
                if (dest != null) {
                    try { act.getContentResolver().delete(dest, null, null); }
                    catch (Exception ignored) { }
                }
            }
        }
        try {
            File downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (!downloads.exists()) downloads.mkdirs();
            return writeFile(new File(downloads, name), bytes);
        } catch (Exception unavailable) {
            File dir = act.getExternalFilesDir(null);
            if (dir == null) return "ERR:没有可用目录";
            try { return writeFile(new File(dir, name), bytes); }
            catch (Exception e) { return "ERR:" + e.getMessage(); }
        }
    }

    private String writeFile(File dest, byte[] bytes) throws IOException {
        try (FileOutputStream stream = new FileOutputStream(dest)) { stream.write(bytes); }
        return "OK:" + dest.getAbsolutePath();
    }

    @JavascriptInterface
    public String openFile(String str, String str2) {
        Uri uriFromFile;
        if (str == null || str.isEmpty()) {
            return "ERR:没有目标";
        }
        try {
            if (str.startsWith("content://") || str.startsWith("file://")) {
                uriFromFile = Uri.parse(str);
            } else {
                uriFromFile = Uri.fromFile(new File(str));
            }
            Intent intent = new Intent("android.intent.action.VIEW");
            if (str2 == null || str2.isEmpty()) {
                str2 = "application/octet-stream";
            }
            intent.setDataAndType(uriFromFile, str2);
            intent.addFlags(1);
            intent.addFlags(268435456);
            this.act.startActivity(intent);
            return "OK";
        } catch (Exception e) {
            try {
                final Activity activity = this.act;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(activity, "手机上还没装能打开这种文件的软件", 1).show();
                    }
                });
            } catch (Exception unused) {
            }
            return "ERR:" + e.getMessage();
        }
    }

    @JavascriptInterface
    public String copyText(String str) {
        try {
            ((ClipboardManager) this.act.getSystemService("clipboard")).setPrimaryClip(ClipData.newPlainText("homebound", str));
            return "OK";
        } catch (Exception e) {
            return "ERR:" + e.getMessage();
        }
    }

    @JavascriptInterface
    public String openUrl(String str) {
        if (str == null || str.isEmpty()) {
            return "ERR:no url";
        }
        try {
            Intent intent = new Intent("android.intent.action.VIEW", Uri.parse(str));
            intent.addFlags(268435456);
            this.act.startActivity(intent);
            return "OK";
        } catch (Exception e) {
            return "ERR:" + e.getMessage();
        }
    }

    @JavascriptInterface
    public String event(String str, long j, long j2) {
        if (str == null || str.trim().isEmpty()) {
            return "ERR:没有标题";
        }
        try {
            Intent intent = new Intent("android.intent.action.INSERT");
            intent.setData(CalendarContract.Events.CONTENT_URI);
            intent.putExtra("title", str.trim());
            intent.putExtra("beginTime", j);
            intent.putExtra("endTime", j2);
            intent.addFlags(268435456);
            this.act.startActivity(intent);
            return "OK";
        } catch (Exception e) {
            return "ERR:" + e.getMessage();
        }
    }

    @JavascriptInterface
    public String apps() {
        String str;
        JSONArray jSONArray = new JSONArray();
        try {
            PackageManager packageManager = act.getPackageManager();
            String[][] choices = {new String[]{"music", "com.netease.cloudmusic", "网易云音乐"}, new String[]{"music", "com.tencent.qqmusic", "QQ音乐"}, new String[]{"music", "com.kugou.android", "酷狗音乐"}, new String[]{"music", "cn.kuwo.player", "酷我音乐"}, new String[]{"music", "com.luna.music", "汽水音乐"}, new String[]{"map", "com.autonavi.minimap", "高德地图"}, new String[]{"map", "com.autonavi.amapauto", "高德地图车机版"}, new String[]{"map", "com.baidu.BaiduMap", "百度地图"}, new String[]{"map", "com.tencent.map", "腾讯地图"}, new String[]{"map", "com.huawei.maps.app", "花瓣地图"}, new String[]{"map", "com.google.android.apps.maps", "Google 地图"}};
            HashSet<String> hashSet = new HashSet<>();
            for (String[] row : choices) {
                try {
                    packageManager.getPackageInfo(row[1], 0);
                    jSONArray.put(new JSONObject().put("kind",row[0]).put("pkg",row[1]).put("name",row[2]));
                    hashSet.add(row[1]);
                } catch (Exception unavailable) {
                    // The app may be missing or invisible under Android's package visibility rules.
                }
            }
            for (PackageInfo packageInfo : packageManager.getInstalledPackages(0)) {
                String str5 = packageInfo.packageName;
                if (str5 != null && !hashSet.contains(str5)) {
                    String strValueOf = "";
                    try {
                        strValueOf = String.valueOf(packageInfo.applicationInfo.loadLabel(packageManager));
                    } catch (Exception unused6) {
                    }
                    String lowerCase = (str5 + " " + strValueOf).toLowerCase();
                    if (lowerCase.contains("autonavi") || lowerCase.contains("amap") || lowerCase.contains("高德") || lowerCase.contains("baidumap") || lowerCase.contains("百度地图") || lowerCase.contains("tencent.map") || lowerCase.contains("腾讯地图") || (lowerCase.contains("地图") && (lowerCase.contains("导航") || lowerCase.contains("map")))) {
                        str = "map";
                    } else {
                        str = (lowerCase.contains("cloudmusic") || lowerCase.contains("qqmusic") || lowerCase.contains("kugou") || lowerCase.contains("kuwo") || lowerCase.contains("luna.music") || lowerCase.contains("汽水音乐")) ? "music" : null;
                    }
                    if (str != null) {
                        JSONObject jSONObject2 = new JSONObject();
                        jSONObject2.put("kind", str);
                        jSONObject2.put("pkg", str5);
                        if (strValueOf.length() <= 0) {
                            strValueOf = str5;
                        }
                        jSONObject2.put("name", strValueOf);
                        jSONArray.put(jSONObject2);
                        hashSet.add(str5);
                    }
                }
            }
        } catch (Throwable unused7) {
        }
        return jSONArray.toString();
    }

    @JavascriptInterface
    public boolean hasApp(String str) throws PackageManager.NameNotFoundException {
        if (str != null && !str.isEmpty()) {
            try {
                this.act.getPackageManager().getPackageInfo(str, 0);
                return true;
            } catch (Exception unused) {
            }
        }
        return false;
    }

    @JavascriptInterface
    public String openApp(String str, String str2, String str3) {
        if (str == null || str.isEmpty()) {
            return "ERR:没有包名";
        }
        PackageManager packageManager = this.act.getPackageManager();
        if (str2 != null && !str2.isEmpty() && tryOpen(str, str2)) {
            return "OK";
        }
        if (str3 != null && !str3.isEmpty() && !str3.equals(str2) && tryOpen(str, str3)) {
            return "OK";
        }
        try {
            Intent launchIntentForPackage = packageManager.getLaunchIntentForPackage(str);
            if (launchIntentForPackage == null) {
                return "ERR:这个 App 没有启动页";
            }
            launchIntentForPackage.addFlags(268435456);
            this.act.startActivity(launchIntentForPackage);
            return "HOME";
        } catch (Exception e) {
            return "ERR:" + e.getMessage();
        }
    }

    private boolean tryOpen(String str, String str2) {
        try {
            Intent intent = new Intent("android.intent.action.VIEW", Uri.parse(str2));
            intent.setPackage(str);
            intent.addFlags(268435456);
            this.act.startActivity(intent);
            return true;
        } catch (Exception unused) {
            return false;
        }
    }

    @JavascriptInterface
    public String version() {
        try {
            return this.act.getPackageManager().getPackageInfo(this.act.getPackageName(), 0).versionName;
        } catch (Exception unused) {
            return "0.1.9";
        }
    }
}
