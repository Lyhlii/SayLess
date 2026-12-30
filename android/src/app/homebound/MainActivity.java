package app.homebound;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.Calendar;

/**
 * 回家 · 一个把网页包成手机的壳。
 *
 * 四件事必须做对，不然功能会静默失效：
 *   ① JS 开
 *   ② localStorage 开（key 和聊天记录存在这里）
 *   ③ 放开跨域（file:// 页面调第三方 API）
 *   ④ 处理文件选择（不然页面上「传图」点了没反应）← 最容易漏
 */
public class MainActivity extends Activity {

    private static final int REQ_FILE = 1001;
    private static final int REQ_CAMERA = 1002;
    private static final int REQ_CAMERA_PERMISSION = 2104;
    private static final String APP_PAGE = "file:///android_asset/index.html";
    private static final String DESK_LINK = "sayless://pocketdesk/open";
    private boolean deskEntryEnabled;
    private WebView web;
    private ValueCallback<Uri[]> fileCallback;
    private Uri cameraUri;
    private TtsBridge ttsBridge;
    private TtsLocal ttsLocal;
    private SpeechBridge speech;
    private AsrLocal offlineSpeech;
    private RecBridge recorder;
    private LocBridge locBridge;

    private final OutputMonitor routeMonitor = new OutputMonitor(this, () -> {
        if (ttsLocal != null) ttsLocal.stop();
        if (ttsBridge != null) ttsBridge.stop();
        if (web != null) web.evaluateJavascript("window.SayVoice && SayVoice.stop()", null);
    });

    private FrameLayout root;
    private FrameLayout splash;
    private View splashLockup;
    private View splashVersion;
    private boolean splashFadeScheduled = false;
    private boolean splashFading = false;
    private long splashShownAt = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        applyAppBarColor();
        getSharedPreferences("homebound", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(barListener);
        splashShownAt = SystemClock.uptimeMillis();

        web = new WebView(this);
        WebSettings s = web.getSettings();

        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);

        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        // 这两行是命门：file:// 页面去调 https 接口，靠它们才不被同源策略拦
        s.setAllowFileAccessFromFileURLs(true);
        s.setAllowUniversalAccessFromFileURLs(true);

        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);

        getWindow().setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, android.webkit.WebResourceRequest request) {
                String u = request.getUrl() == null ? "" : request.getUrl().toString();
                // One navigation action only. No desktop data or commands cross the WebView boundary.
                if (DESK_LINK.equals(u)) {
                    if (request.isForMainFrame() && request.hasGesture() && !request.isRedirect()
                            && view == web && APP_PAGE.equals(view.getUrl())) {
                        openDesk();
                    }
                    return true;
                }
                // 本地页面、本地文件、页面自己生成的 blob 都留在壳里
                if (u.startsWith("file://") || u.startsWith("content://")
                        || u.startsWith("blob:") || u.startsWith("data:")) {
                    return false;
                }
                // 没有用户手势的 http(s) 跳转，一律拦掉：这就是「自动跳浏览器」的来源
                if (!request.hasGesture()) return true;
                // 用户主动点的外链也不甩到浏览器；留在聊天里，避免页面被顶掉
                return true;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                if (url == null) return false;
                if (url.startsWith("file://") || url.startsWith("content://")
                        || url.startsWith("blob:") || url.startsWith("data:")) {
                    return false;
                }
                return true;
            }

            @Override
            public void onPageCommitVisible(WebView view, String url) {
                super.onPageCommitVisible(view, url);
                // 首帧已经画出来了，可以准备撤启动图
                scheduleSplashFade(120);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                // 兜底：有些版本 onPageCommitVisible 不回调
                scheduleSplashFade(220);
            }
        });

        // ④ 关键：接住页面里的 <input type="file">，弹出系统的选图/选文件界面
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view,
                                             ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (fileCallback != null) {
                    fileCallback.onReceiveValue(null);
                }
                fileCallback = callback;
                try {
                    // 页面里带 capture 的那个 input 要直接进相机，不能走相册。
                    if (params.isCaptureEnabled()) {
                        // Declaring CAMERA for QR scanning also changes ACTION_IMAGE_CAPTURE.
                        if (checkSelfPermission(android.Manifest.permission.CAMERA)
                                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            requestPermissions(new String[]{android.Manifest.permission.CAMERA},
                                    REQ_CAMERA_PERMISSION);
                            return true;
                        }
                        if (openCamera()) return true;
                    }
                    // 不依赖 params.createIntent()（有些机型返回的 Intent 加不上，
                    // 一调 startActivity 就抛异常，页面看起来就是「点了没反应」）。
                    // 自己拼一个最标准的选择器，最稳。
                    Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType(pickerMime(params.getAcceptTypes()));
                    startActivityForResult(intent, REQ_FILE);
                    return true;
                } catch (Exception e) {
                    // 相册类不行就退到「任意文件」，别直接放弃
                    try {
                        Intent any = new Intent(Intent.ACTION_GET_CONTENT);
                        any.addCategory(Intent.CATEGORY_OPENABLE);
                        any.setType("*/*");
                        startActivityForResult(any, REQ_FILE);
                        return true;
                    } catch (Exception e2) {
                        fileCallback = null;
                        return false;
                    }
                }
            }
        });

        web.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // ⑥ 文件桥：页面生成的文件（表格等）靠它真存到手机上
        // ⓪ 存储桥：WebView 的 localStorage 在 file:// 下可能不可用
        web.addJavascriptInterface(new StoreBridge(this), "STORE");
        web.addJavascriptInterface(new FileBridge(this), "HB");
        // ⑪ 定位桥：问一次地址权限，反查城市名给天气用
        locBridge = new LocBridge(this, web);
        web.addJavascriptInterface(locBridge, "LOC");
        // ⑫ 后台开关桥：常驻服务靠它拉起和停掉
        web.addJavascriptInterface(new BgBridge(this), "BG");
        // ⑦ 录音桥：网页里 file:// 拿不到麦克风，录音走原生
        recorder = new RecBridge(this);
        web.addJavascriptInterface(recorder, "REC");
        // 系统识别服务可能联网，优先请求离线识别。
        speech = new SpeechBridge(this);
        web.addJavascriptInterface(speech, "ASR");
        // ⑨b 离线识别兜底：没有系统语音服务时，用包里的中文模型转写
        offlineSpeech = new AsrLocal(this);
        web.addJavascriptInterface(offlineSpeech, "ASRLOCAL");
        // ⑧ 通知桥：它在后台说完话时提醒你
        web.addJavascriptInterface(new NotifyBridge(this), "NOTIFY");
        // ⑨ 本地语音桥：用手机自带的 TTS，不用联网也不用花钱
        ttsBridge = new TtsBridge(this);
        web.addJavascriptInterface(ttsBridge, "TTS");
        // ⑩ 自带语音库：sherpa-onnx + 中文模型，离线可用
        ttsLocal = new TtsLocal(this);
        web.addJavascriptInterface(ttsLocal, "TTSLOCAL");
        // ⑬ 屏幕翻译：浮球、读屏、划框取字都归它管
        web.addJavascriptInterface(new OverlayBridge(this), "OVERLAY");

        // 麦克风/通知权限不在一进应用时硬要：等用户第一次真的要用，
        // 由 REC.requestMic() / NOTIFY.requestPermission() 弹系统框。

        root = new FrameLayout(this);
        root.setBackgroundColor(0xFFF5F8F7);
        root.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        buildSplash();
        root.addView(splash, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);

        // 页面如果一直没加载完，别把启动图永远糊在上面
        splash.postDelayed(new Runnable() {
            @Override public void run() { fadeSplash(); }
        }, 6000);

        web.loadUrl(APP_PAGE);

        // 上次开了「后台」的话，这次进来把服务重新拉起来
        PushService.startIfEnabled(this);

        // 上次开着浮球的话，进来把它接上（权限被收走就不硬来）
        if (getSharedPreferences("homebound", MODE_PRIVATE).getBoolean("overlay.on", false)
                && Settings.canDrawOverlays(this)) {
            try { OverlayService.start(this); } catch (Throwable ignored) { }
        }
    }

    private void openDesk() {
        if (!deskEntryEnabled || isFinishing() || isDestroyed()) return;
        if (Build.VERSION.SDK_INT < 26) {
            android.widget.Toast.makeText(this, "归航需要 Android 8.0 或更高版本",
                    android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        deskEntryEnabled = false;
        try {
            startActivity(new Intent(this, com.yu.pocket.PocketDeskActivity.class));
        } catch (android.content.ActivityNotFoundException e) {
            deskEntryEnabled = true;
            android.widget.Toast.makeText(this, "无法打开归航，请检查 SayLess 版本",
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    /** 直接拉起系统相机，照片写进 MediaStore，回来把 content:// 交给页面。 */
    private boolean openCamera() {
        try {
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);

            ContentValues v = new ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME,
                    "sayless_" + System.currentTimeMillis() + ".jpg");
            v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            cameraUri = getContentResolver().insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            if (cameraUri == null) return false;

            i.putExtra(MediaStore.EXTRA_OUTPUT, cameraUri);
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(i, REQ_CAMERA);
            return true;
        } catch (Exception e) {
            try { if (cameraUri != null) getContentResolver().delete(cameraUri, null, null); }
            catch (Exception ignored) { }
            cameraUri = null;
            return false;
        }
    }

    // Separate media, documents and backup picks. Audio must never open the gallery.
    static String pickerMime(String[] accepts) {
        if (accepts == null) return "*/*";
        for (String item : accepts) {
            if (item == null) continue;
            String mime = item.trim().toLowerCase(java.util.Locale.ROOT);
            if (mime.startsWith("audio/") || ".mp3".equals(mime) || ".wav".equals(mime)) return "audio/*";
            if (mime.startsWith("image/")) return "image/*";
        }
        // Some providers label Markdown/JSONL as binary.
        return "*/*";
    }

    private final SharedPreferences.OnSharedPreferenceChangeListener barListener =
            new SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
                    if ("homebound.mode".equals(key) && splash == null) applyAppBarColor();
                }
            };
    private void buildSplash() {
        splash = new FrameLayout(this);
        boolean day = isDay();
        splash.setBackgroundColor(day ? 0xFFF5F8F7 : 0xFF101A20);

        ImageView lockup = new ImageView(this);
        lockup.setImageResource(getResources().getIdentifier(
                "splash_lockup", "drawable", getPackageName()));
        if (!day) lockup.setColorFilter(0xFF8EE6D0);
        lockup.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                dp(220), dp(142), Gravity.CENTER);
        splash.addView(lockup, lp);

        TextView ver = new TextView(this);
        String vn = "v0.4.0";
        try {
            vn = "v" + getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) { }
        ver.setText(vn);
        ver.setTextColor(day ? 0xFF647573 : 0xFFACC1C4);
        ver.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        ver.setTypeface(Typeface.MONOSPACE);
        ver.setLetterSpacing(0.16f);
        ver.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams vp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        vp.bottomMargin = dp(30);
        splash.addView(ver, vp);

        splashLockup = lockup;
        splashVersion = ver;
    }

    /** 页面加载完后，至少让启动图站够 0.32 秒，再开始淡出。 */
    private void scheduleSplashFade(long extraDelay) {
        if (splash == null || splashFadeScheduled || splashFading) return;
        splashFadeScheduled = true;
        long elapsed = SystemClock.uptimeMillis() - splashShownAt;
        long wait = Math.max(0, 320 - elapsed) + extraDelay;
        splash.postDelayed(new Runnable() {
            @Override public void run() { fadeSplash(); }
        }, wait);
    }

    /**
     * 两段淡出：先把字和版本号化掉，只剩纸；纸再退掉，露出应用。
     * 减少启动等待。
     */
    private void fadeSplash() {
        if (splash == null || splashFading) return;
        splashFading = true;
        final FrameLayout s = splash;
        final View lock = splashLockup;
        final View ver = splashVersion;

        if (lock != null) lock.animate().alpha(0f).setDuration(155).start();
        if (ver != null) ver.animate().alpha(0f).setDuration(155).start();
        s.animate().alpha(0f).setStartDelay(85).setDuration(155)
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        try { if (root != null) root.removeView(s); } catch (Exception ignored) { }
                        splash = null;
                        splashLockup = null;
                        splashVersion = null;
                        applyAppBarColor();
                    }
                }).start();
    }

    /** 启动图退场后，状态栏/导航栏回到应用当前的颜色。 */
    private void applyAppBarColor() {
        boolean light = isDay();
        setBarColors(light ? 0xFFF5F8F7 : 0xFF101A20, light);
    }
    private boolean isDay() {
        boolean light;
        try {
            SharedPreferences sp = getSharedPreferences("homebound", MODE_PRIVATE);
            String mode = sp.getString("homebound.mode", "auto");
            if ("light".equals(mode)) {
                light = true;
            } else if ("dark".equals(mode)) {
                light = false;
            } else {
                int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
                light = h >= 6 && h < 18;
            }
        } catch (Exception e) {
            light = true;
        }
        return light;
    }

    private void setBarColors(int color, boolean lightIcons) {
        try {
            Window w = getWindow();
            w.setStatusBarColor(color);
            if (Build.VERSION.SDK_INT >= 26) {
                w.setNavigationBarColor(color);
            } else {
                // Android 7.x 没有深色导航栏图标，只能用深底白图标
                w.setNavigationBarColor(0xFF141218);
            }
            int flags = w.getDecorView().getSystemUiVisibility();
            if (lightIcons) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= 26) {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
            } else {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= 26) {
                    flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
            }
            w.getDecorView().setSystemUiVisibility(flags);
        } catch (Exception ignored) { }
    }

    private int dp(int v) {
        return (int) (getResources().getDisplayMetrics().density * v + 0.5f);
    }

    /** ⑪ 地址权限的结果转给定位桥。 */
    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_CAMERA_PERMISSION) {
            if (fileCallback != null) {
                boolean granted = grantResults.length > 0
                        && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
                if (!granted || !openCamera()) {
                    ValueCallback<Uri[]> pending = fileCallback;
                    fileCallback = null;
                    pending.onReceiveValue(null);
                    android.widget.Toast.makeText(this, granted
                            ? "相机暂时不可用，可以从相册选图"
                            : "未开启相机，可以从相册选图或在系统设置中授权",
                            android.widget.Toast.LENGTH_LONG).show();
                }
            }
            return;
        }
        try { if (locBridge != null) locBridge.onPermissionResult(requestCode, permissions, grantResults); }
        catch (Exception ignored) { }

        // 原生权限框关掉后，让设置页的状态文字跟着变
        try {
            if (web != null) {
                web.postDelayed(new Runnable() {
                    @Override public void run() {
                        try {
                            web.evaluateJavascript(
                                    "window.__permChanged&&window.__permChanged();", null);
                        } catch (Exception ignored) { }
                    }
                }, 250);
            }
        } catch (Exception ignored) { }
    }

    /** ⑤ 系统选完文件/拍完照，把结果还给页面。 */
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_FILE) {
            if (fileCallback != null) {
                Uri[] result = null;
                if (resultCode == RESULT_OK && data != null) {
                    result = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
                }
                fileCallback.onReceiveValue(result);
                fileCallback = null;
            } else {
                super.onActivityResult(requestCode, resultCode, data);
            }
            return;
        }

        if (requestCode == REQ_CAMERA) {
            if (fileCallback != null) {
                Uri[] result = null;
                if (resultCode == RESULT_OK && cameraUri != null) {
                    result = new Uri[]{ cameraUri };
                } else if (cameraUri != null) {
                    try { getContentResolver().delete(cameraUri, null, null); } catch (Exception ignored) { }
                }
                fileCallback.onReceiveValue(result);
                fileCallback = null;
            }
            cameraUri = null;
            return;
        }

        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    protected void onResume() {
        super.onResume();
        routeMonitor.start();
        deskEntryEnabled = true;
        if (speech != null) speech.foreground(true);
        if (offlineSpeech != null) offlineSpeech.foreground(true);
        if (recorder != null) recorder.foreground(true);
        if (ttsLocal != null) ttsLocal.foreground(true);
        if (ttsBridge != null) ttsBridge.foreground(true);
        if (splash == null) applyAppBarColor();
        if (web != null) web.evaluateJavascript("window.SayVoice && SayVoice.foreground(true)", null);
    }

    /** 切到后台就把声音停掉：不然它会在裤兜里念个没完。 */
    @Override
    protected void onPause() {
        routeMonitor.stop();
        deskEntryEnabled = false;
        try {
            if (speech != null) speech.foreground(false);
            if (offlineSpeech != null) offlineSpeech.foreground(false);
            if (recorder != null) recorder.foreground(false);
            if (ttsLocal != null) ttsLocal.foreground(false);
            if (ttsBridge != null) ttsBridge.foreground(false);
            if (web != null) web.evaluateJavascript("window.__voiceBlur && window.__voiceBlur(); window.SayVoice && SayVoice.foreground(false)", null);
        } catch (Exception ignored) { }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        routeMonitor.stop();
        getSharedPreferences("homebound", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(barListener);
        try { if (offlineSpeech != null) offlineSpeech.shutdown(); } catch (Exception ignored) { }
        try { if (ttsBridge != null) ttsBridge.shutdown(); } catch (Exception ignored) { }
        try { if (ttsLocal != null) ttsLocal.shutdown(); } catch (Exception ignored) { }
        super.onDestroy();
    }

    private long lastBackAt = 0;

    /**
     * 返回键：先让页面退一层；都退到头了，要连按两次才真退出。
     * 一次就退到桌面太容易误触——尤其手上滑着、单手握的时候。
     */
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.getRepeatCount() > 0) return true;
            handleBack();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    /** 手势返回（Android 13+）不走 onKeyDown，统一收在这里。 */
    @Override
    public void onBackPressed() {
        handleBack();
    }

    private void handleBack() {
        if (web != null) {
            try {
                web.evaluateJavascript(
                        "(function(){try{return !!(window.__nativeBack&&window.__nativeBack());}catch(e){return false;}})()",
                        new ValueCallback<String>() {
                            @Override public void onReceiveValue(String value) {
                                if (!"true".equals(value)) maybeExit();
                            }
                        });
                return;
            } catch (Exception ignored) { }
        }
        maybeExit();
    }

    /** 页面已经退到底：两秒内按第二次才真的退出。 */
    private void maybeExit() {
        long now = System.currentTimeMillis();
        if (now - lastBackAt < 2000) {
            finish();
            return;
        }
        lastBackAt = now;
        try {
            android.widget.Toast.makeText(this, "再按一次退出",
                    android.widget.Toast.LENGTH_SHORT).show();
        } catch (Exception ignored) { }
    }
}
