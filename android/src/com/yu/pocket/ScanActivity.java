package com.yu.pocket;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.hardware.display.DisplayManager;
import android.media.Image;
import android.media.ImageReader;
import android.os.*;
import android.util.Size;
import android.view.*;
import android.widget.*;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.nio.ByteBuffer;
import java.util.Arrays;

/** The camera is open only while the user is in this screen. No images leave memory. */
public final class ScanActivity extends Activity implements TextureView.SurfaceTextureListener,
        DisplayManager.DisplayListener {
    private static final int REQUEST_CAMERA = 81;
    private static final int DARK = 0xff091621, MINT = 0xff64e7c3, WHITE = 0xfff4fffe;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private FrameLayout root, content;
    private TextureView preview;
    private TextView hint, retry, heading;
    private Guide guide;
    private DisplayManager displays;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader reader;
    private Surface surface;
    private HandlerThread worker;
    private Handler background;
    private boolean foreground, requested, pending, finished, opening;
    private int epoch;
    private Size size;
    private int sensorRotation;
    private CaptureRequest.Builder previewRequest;
    private boolean continuous, singleFocus;
    private final Runnable refocus = () -> {
        if (singleFocus && !continuous && session != null) focus();
    };
    private final Runnable normalHint = () -> hint.setText("对准配对码，保持手机平稳");

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private GradientDrawable chip(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(radius)); d.setColor(color);
        return d;
    }
    private TextView label(String text, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setGravity(Gravity.CENTER);
        t.setText(text); t.setTextSize(sp); t.setTextColor(color);
        t.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
        t.setIncludeFontPadding(false);
        return t;
    }
    private FrameLayout.LayoutParams slot(int w, int h, int gravity) {
        return new FrameLayout.LayoutParams(w, h, gravity);
    }
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setResult(RESULT_CANCELED);
        requested = state != null && state.getBoolean("requested");
        pending = state != null && state.getBoolean("pending");
        displays = (DisplayManager) getSystemService(DISPLAY_SERVICE);
        Window window = getWindow();
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE |
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false);
        else window.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        root = new FrameLayout(this);
        root.setBackgroundColor(DARK);
        preview = new TextureView(this);
        root.addView(preview, slot(-1, -1, Gravity.CENTER));
        content = new FrameLayout(this);
        root.addView(content, slot(-1, -1, Gravity.CENTER));
        guide = new Guide(this);
        content.addView(guide, slot(-1, -1, Gravity.CENTER));
        guide.setVisibility(View.INVISIBLE);
        guide.setContentDescription("点按重新对焦");
        guide.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        guide.setOnClickListener(v -> focus());

        heading = label("扫描电脑上的配对码", 19, WHITE, true);
        heading.setPadding(dp(56), dp(12), dp(56), dp(12));
        heading.setShadowLayer(dp(4), 0, dp(1), Color.BLACK);
        FrameLayout.LayoutParams titlePos = slot(-1, -2, Gravity.TOP);
        titlePos.topMargin = dp(13);
        content.addView(heading, titlePos);

        TextView back = label("‹", 32, WHITE, false);
        back.setContentDescription("返回");
        back.setBackground(chip(0xcc132632, 26));
        back.setPadding(0, 0, 0, dp(4));
        back.setOnClickListener(v -> finish());
        FrameLayout.LayoutParams backPos = slot(dp(48), dp(48), Gravity.START | Gravity.TOP);
        backPos.leftMargin = dp(13); backPos.topMargin = dp(12);
        content.addView(back, backPos);

        LinearLayout footer = new LinearLayout(this);
        footer.setGravity(Gravity.CENTER);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setPadding(dp(16), 0, dp(16), dp(14));
        hint = label("正在准备相机…", 15, WHITE, false);
        hint.setBackground(chip(0xe40d2230, 22));
        hint.setPadding(dp(18), dp(11), dp(18), dp(11));
        footer.addView(hint);
        TextView privacy = label("仅在手机上识别，不保存照片", 13, 0xffc7dadf, false);
        privacy.setPadding(0, dp(11), 0, dp(6));
        privacy.setShadowLayer(dp(2), 0, dp(1), Color.BLACK);
        footer.addView(privacy);
        content.addView(footer, slot(-1, -2, Gravity.BOTTOM));

        retry = label("重新打开相机", 16, DARK, true);
        retry.setBackground(chip(MINT, 26));
        retry.setVisibility(View.GONE);
        retry.setOnClickListener(v -> {
            if (permitted()) startCamera();
            else if (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) request();
            else finish();
        });
        content.addView(retry, slot(dp(184), dp(52), Gravity.CENTER));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int l, t, r, b;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets safe = insets.getInsets(WindowInsets.Type.systemBars() |
                        WindowInsets.Type.displayCutout());
                l = safe.left; t = safe.top; r = safe.right; b = safe.bottom;
            } else {
                l = insets.getSystemWindowInsetLeft(); t = insets.getSystemWindowInsetTop();
                r = insets.getSystemWindowInsetRight(); b = insets.getSystemWindowInsetBottom();
            }
            FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) content.getLayoutParams();
            if (p.leftMargin != l || p.topMargin != t || p.rightMargin != r || p.bottomMargin != b) {
                p.setMargins(l, t, r, b);
                content.setLayoutParams(p);
            }
            return insets;
        });
        preview.setSurfaceTextureListener(this);
        setContentView(root);
        root.requestApplyInsets();
    }

    private boolean permitted() {
        return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }
    private void request() {
        if (pending) return;
        pending = requested = true;
        requestPermissions(new String[]{Manifest.permission.CAMERA}, REQUEST_CAMERA);
    }
    private void denied() {
        boolean ask = shouldShowRequestPermissionRationale(Manifest.permission.CAMERA);
        hint.setText(ask ? "需要相机权限才能识别配对码" : "请在系统设置里允许相机权限，再回来扫码");
        retry.setText(ask ? "允许使用相机" : "返回");
        retry.setVisibility(View.VISIBLE);
    }
    @Override public void onRequestPermissionsResult(int code, String[] names, int[] values) {
        super.onRequestPermissionsResult(code, names, values);
        if (code != REQUEST_CAMERA) return;
        pending = false;
        if (!permitted()) denied();
        else startCamera();
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        out.putBoolean("requested", requested); out.putBoolean("pending", pending);
        super.onSaveInstanceState(out);
    }
    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        displays.registerDisplayListener(this, ui);
        if (permitted()) startCamera();
        else if (!requested) request();
        else if (!pending) denied();
    }
    @Override protected void onPause() {
        foreground = false;
        displays.unregisterDisplayListener(this);
        stopCamera();
        super.onPause();
    }
    @Override public void onSurfaceTextureAvailable(SurfaceTexture t, int w, int h) { startCamera(); }
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture t,int w,int h) { transform(); }
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture t) { stopCamera(); return true; }
    @Override public void onSurfaceTextureUpdated(SurfaceTexture t) {}
    @Override public void onDisplayAdded(int id) {}
    @Override public void onDisplayRemoved(int id) {}
    @Override public void onDisplayChanged(int id) { transform(); }

    // TextureView compensates for sensor orientation. Rotate the display and center-crop
    // using the natural aspect ratio, including on landscape-first tablets.
    private void transform() {
        int w = preview.getWidth(), h = preview.getHeight();
        if (size == null || w == 0 || h == 0 || preview.getDisplay() == null) return;
        int rotation = preview.getDisplay().getRotation() * 90;
        float tw = sensorRotation % 180 == 0 ? size.getWidth() : size.getHeight();
        float th = sensorRotation % 180 == 0 ? size.getHeight() : size.getWidth();
        float fill = rotation % 180 == 0 ? Math.max(w / tw, h / th) : Math.max(w / th, h / tw);
        Matrix m = new Matrix();
        m.setScale(tw * fill / w, th * fill / h, w / 2f, h / 2f);
        m.postRotate(-rotation, w / 2f, h / 2f);
        preview.setTransform(m);
    }

    private Size chooseSize(StreamConfigurationMap map) {
        Size[] previews = map.getOutputSizes(SurfaceTexture.class);
        Size[] images = map.getOutputSizes(ImageFormat.YUV_420_888);
        if (images == null || previews == null) return null;
        Size best = null;
        double score = Double.MAX_VALUE;
        for (Size s : previews) {
            if (!Arrays.asList(images).contains(s)) continue;
            int width = Math.max(s.getWidth(), s.getHeight());
            int height = Math.min(s.getWidth(), s.getHeight());
            if (height < 240 || width > 1920 || height > 1080) continue;
            double cost = Math.abs(width - 1280) + Math.abs(height - 720) * 1.5;
            if (cost < score) { best = s; score = cost; }
        }
        return best;
    }
    private boolean active(int gen) {
        return gen == epoch && foreground && !finished && !isFinishing() && !isDestroyed();
    }
    private void startCamera() {
        if (!foreground || opening || camera != null || !preview.isAvailable() ||
                !permitted() || finished || isFinishing()) return;
        opening = true;
        retry.setVisibility(View.GONE);
        hint.setText("正在准备相机…");
        final int gen = ++epoch;
        CameraManager manager = (CameraManager) getSystemService(CAMERA_SERVICE);
        try {
            String id = null;
            for (String candidate : manager.getCameraIdList()) {
                CameraCharacteristics info = manager.getCameraCharacteristics(candidate);
                StreamConfigurationMap map = info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                if (map == null) continue;
                Size s = chooseSize(map);
                if (s == null) continue;
                id = candidate; size = s;
                Integer angle = info.get(CameraCharacteristics.SENSOR_ORIENTATION);
                sensorRotation = angle == null ? 0 : angle;
                continuous = singleFocus = false;
                int[] modes = info.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
                if (modes != null) for (int mode : modes) {
                    if (mode == CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE) continuous = true;
                    if (mode == CaptureRequest.CONTROL_AF_MODE_AUTO) singleFocus = true;
                }
                if (Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK)
                        .equals(info.get(CameraCharacteristics.LENS_FACING))) break;
            }
            if (id == null) { failure(gen, "没有可用的摄像头"); return; }
            transform();
            manager.openCamera(id, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice d) {
                    if (!active(gen)) { d.close(); return; }
                    opening = false;
                    camera = d;
                    configure(gen);
                }
                @Override public void onDisconnected(CameraDevice d) {
                    d.close();
                    failure(gen, "相机已断开，请重新打开");
                }
                @Override public void onError(CameraDevice d, int error) {
                    d.close();
                    failure(gen, "相机暂时不可用，请检查是否被其他应用占用");
                }
            }, ui);
        } catch (CameraAccessException | RuntimeException e) {
            failure(gen, "无法打开相机，请检查相机权限");
        }
    }
    @SuppressWarnings("deprecation")
    private void configure(final int gen) {
        try {
            SurfaceTexture texture = preview.getSurfaceTexture();
            if (texture == null) { failure(gen, "请重新打开相机"); return; }
            texture.setDefaultBufferSize(size.getWidth(), size.getHeight());
            surface = new Surface(texture);
            reader = ImageReader.newInstance(size.getWidth(), size.getHeight(),
                    ImageFormat.YUV_420_888, 3);
            worker = new HandlerThread("LocalQrReader");
            worker.start();
            background = new Handler(worker.getLooper());
            reader.setOnImageAvailableListener(new FrameReader(gen), background);
            CaptureRequest.Builder request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            request.addTarget(surface);
            request.addTarget(reader.getSurface());
            if (continuous) request.set(CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            else if (singleFocus) request.set(CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_AUTO);
            camera.createCaptureSession(Arrays.asList(surface, reader.getSurface()),
                    new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession ready) {
                    if (!active(gen)) { ready.close(); return; }
                    session = ready;
                    try {
                        ready.setRepeatingRequest(request.build(), null, ui);
                        previewRequest = request;
                        if (singleFocus && !continuous) focus();
                        guide.setVisibility(View.VISIBLE);
                        normalHint.run();
                    } catch (CameraAccessException | RuntimeException e) {
                        failure(gen, "相机预览中断，请重试");
                    }
                }
                @Override public void onConfigureFailed(CameraCaptureSession failed) {
                    failed.close();
                    failure(gen, "无法启动预览，请重试");
                }
            }, ui);
        } catch (CameraAccessException | RuntimeException e) {
            failure(gen, "无法启动预览，请重试");
        }
    }

    // A close monitor can be beyond a lens's focal range. Let the user refocus
    // without holding the focus lock while they move the phone away again.
    private void focus() {
        if (previewRequest == null || session == null || (!singleFocus && !continuous)) return;
        try {
            previewRequest.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_CANCEL);
            session.capture(previewRequest.build(), null, ui);
            if (continuous) return;
            previewRequest.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START);
            session.capture(previewRequest.build(), null, ui);
            ui.removeCallbacks(refocus);
            ui.postDelayed(refocus, 2300);
        } catch (CameraAccessException | RuntimeException ignored) {
            // Some fixed-focus camera drivers reject explicit AF requests.
        }
    }

    private void failure(int gen, String message) {
        if (!active(gen)) return;
        stopCamera();
        hint.setText(message);
        retry.setText("重新打开相机");
        retry.setVisibility(View.VISIBLE);
    }
    private void stopCamera() {
        ++epoch;
        opening = false;
        ui.removeCallbacks(normalHint);
        ui.removeCallbacks(refocus);
        previewRequest = null;
        guide.setVisibility(View.INVISIBLE);
        if (session != null) { session.close(); session = null; }
        if (camera != null) { camera.close(); camera = null; }
        if (surface != null) { surface.release(); surface = null; }
        if (reader != null) {
            ImageReader closing = reader;
            reader = null;
            closing.setOnImageAvailableListener(null, null);
            // Do not release the native Y plane during a read on the worker.
            if (background == null || !background.post(closing::close)) closing.close();
        }
        if (worker != null) { worker.quitSafely(); worker = null; background = null; }
    }

    private final class FrameReader implements ImageReader.OnImageAvailableListener {
        private final LocalPairDecoder decoder = new LocalPairDecoder();
        private final int gen;
        private long nextRead, nextWarning;
        private boolean found;
        FrameReader(int generation) { gen = generation; }

        @Override public void onImageAvailable(ImageReader source) {
            try (Image image = source.acquireLatestImage()) {
                long now = SystemClock.elapsedRealtime();
                if (image == null || now < nextRead || found) return;
                nextRead = now + 110;
                Image.Plane y = image.getPlanes()[0];
                String raw = decoder.decode(y.getBuffer(), image.getWidth(), image.getHeight(),
                        y.getRowStride(), y.getPixelStride());
                if (raw == null) return;
                if (!LocalPairDecoder.accepts(raw)) {
                    if (now < nextWarning) return;
                    nextWarning = now + 2200;
                    ui.post(() -> {
                        if (!active(gen)) return;
                        hint.setText("未识别为配对码，请扫描电脑端显示的码");
                        ui.removeCallbacks(normalHint);
                        ui.postDelayed(normalHint, 2000);
                    });
                    return;
                }
                found = true;
                ui.post(() -> {
                    if (!active(gen)) return;
                    finished = true;
                    stopCamera();
                    setResult(RESULT_OK, new Intent().putExtra("pair", raw));
                    finish();
                });
            } catch (RuntimeException ignored) {
                // A frame can disappear when the surface is detached. Never log its contents.
            }
        }
    }

    private final class Guide extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path mask = new Path(), marks = new Path();
        private LinearGradient tint;
        Guide(Context context) { super(context); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }
        @Override protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
            float side = Math.min(dp(404), Math.min(w * .77f, Math.max(h * .42f, h - dp(218))));
            float x = w / 2f, y = h / 2f - dp(8);
            float r = side / 2, t = Math.min(dp(24), r * .24f);
            rect.set(x-r, y-r, x+r, y+r);
            mask.reset();
            mask.setFillType(Path.FillType.EVEN_ODD);
            mask.addRect(0, 0, w, h, Path.Direction.CW);
            mask.addRoundRect(rect, t, t, Path.Direction.CW);
            marks.reset();
            for (int i = -1; i <= 1; i += 2) for (int j = -1; j <= 1; j += 2) {
                float a = x + r*i, b = y + r*j;
                marks.moveTo(a - i*t*1.9f, b);
                marks.lineTo(a - i*t, b);
                marks.quadTo(a, b, a, b - j*t);
                marks.lineTo(a, b - j*t*1.9f);
            }
            tint = new LinearGradient(0, 0, 0, Math.max(h, 1),
                    new int[] {0xe4091621, 0x87091621, 0x75091621, 0xec091621},
                    new float[] {0f, .26f, .69f, 1f}, Shader.TileMode.CLAMP);
        }
        @Override protected void onDraw(Canvas canvas) {
            p.setStyle(Paint.Style.FILL); p.setShader(tint); p.setAlpha(255);
            canvas.drawPath(mask, p);
            p.setShader(null); p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1)); p.setColor(0x55ffffff);
            canvas.drawRoundRect(rect, Math.min(dp(24),rect.width()*.12f),
                    Math.min(dp(24),rect.width()*.12f), p);
            p.setStrokeWidth(dp(4)); p.setStrokeCap(Paint.Cap.ROUND); p.setColor(MINT);
            canvas.drawPath(marks, p);
        }
    }
}

/** Plain Java so the camera's strided luminance plane can be tested independently. */
final class LocalPairDecoder {
    private static final String PREFIX = "pocketdesk://pair?";
    private final QRCodeReader qr = new QRCodeReader();
    private byte[] pixels = new byte[0];

    static boolean accepts(String raw) {
        if (raw == null || !raw.startsWith(PREFIX) || raw.length() <= PREFIX.length()
                || raw.length() > 800) return false;
        for (int i = PREFIX.length(); i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (Character.isISOControl(c) || Character.isWhitespace(c)) return false;
        }
        return true;
    }

    String decode(ByteBuffer plane, int width, int height, int rowStride, int pixelStride) {
        int side = Math.min(width, height);
        if (side < 64 || side > 2048 || rowStride <= 0 || pixelStride <= 0) return null;
        ByteBuffer data = plane.duplicate();
        int start = data.position() + ((height-side)/2)*rowStride + ((width-side)/2)*pixelStride;
        if (start < 0 || start + (long)(side-1)*(rowStride + pixelStride) >= data.limit()) return null;
        if (pixels.length != side * side) pixels = new byte[side * side];
        try {
            for (int y = 0; y < side; y++) {
                int row = start + y*rowStride;
                if (pixelStride == 1) {
                    data.position(row);
                    data.get(pixels, y*side, side);
                } else {
                    for (int x = 0; x < side; x++) pixels[y*side+x] = data.get(row + x*pixelStride);
                }
            }
            PlanarYUVLuminanceSource luma = new PlanarYUVLuminanceSource(
                    pixels, side, side, 0, 0, side, side, false);
            return qr.decode(new BinaryBitmap(new HybridBinarizer(luma))).getText();
        } catch (ReaderException e) {
            return null;
        } finally {
            qr.reset();
            Arrays.fill(pixels, (byte)0);
        }
    }
}

