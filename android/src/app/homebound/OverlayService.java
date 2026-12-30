package app.homebound;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.SpannableString;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.BackgroundColorSpan;
import android.text.style.ClickableSpan;
import android.util.Base64;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Restored from the original SayLess 0.4.0 Android build. */
public class OverlayService extends Service {
    static final String ACT_PROJ = "app.homebound.PROJ";
    private static final String CH = "screen";
    private static final int INK = -15000805;
    private static final int LINE = -1842726;
    private static OverlayService LIVE = null;
    private static final int MINT = -15765924;
    private static final int MINT_BG = -1772562;
    private static final int NID = 9911;
    private static final int PAPER = -263177;
    private static final int SUB = -8751250;
    private View ball;
    private WindowManager.LayoutParams ballLp;
    private TextView bodyView;
    private int capH;
    private int capW;
    private TextView copyBtn;
    private int downX;
    private int downY;
    private Bitmap frame;
    private int lastX;
    private int lastY;
    private LinearLayout menu;
    private WindowManager.LayoutParams menuLp;
    private boolean moved;
    private WindowManager.LayoutParams panelLp;
    private FrameLayout panelWrap;
    private MediaProjection proj;
    private ImageReader reader;
    private boolean[] sel;
    private WindowManager.LayoutParams selLp;
    private SelView selView;
    private FrameLayout selWrap;
    private VirtualDisplay vd;
    private WindowManager wm;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private String want = "tr";
    private String panelTitle = "译文";
    private List<String> segs = new ArrayList();
    private String fullText = "";

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    public static void start(Context context) {
        Intent intent = new Intent(context, OverlayService.class);
        if (Build.VERSION.SDK_INT >= 26) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    public static void stop(Context context) {
        context.stopService(new Intent(context, OverlayService.class));
    }

    public static boolean capturing() {
        OverlayService overlayService = LIVE;
        return (overlayService == null || overlayService.reader == null || overlayService.proj == null) ? false : true;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        LIVE = this;
        this.wm = (WindowManager) getSystemService("window");
        fg(false);
        addBall();
    }

    @Override
    public void onDestroy() {
        LIVE = null;
        hideMenu();
        endSelect();
        closePanel();
        View view = this.ball;
        if (view != null) {
            try {
                this.wm.removeView(view);
            } catch (Throwable unused) {
            }
            this.ball = null;
        }
        releaseCapture();
        super.onDestroy();
    }

    @Override
    public int onStartCommand(Intent intent, int i, int i2) {
        Intent intent2;
        if (intent == null || !"app.homebound.PROJ".equals(intent.getAction())) {
            return 1;
        }
        int intExtra = intent.getIntExtra("code", 0);
        try {
            intent2 = (Intent) intent.getParcelableExtra("data");
        } catch (Throwable unused) {
            intent2 = null;
        }
        if (intExtra == -1 && intent2 != null && bindCapture(intExtra, intent2)) {
            captureAndPick(700);
            return 1;
        }
        toast("没给看屏幕，那就翻不了");
        return 1;
    }

    private Notification notif() {
        NotificationManager notificationManager = (NotificationManager) getSystemService("notification");
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel notificationChannel = new NotificationChannel("screen", "屏幕翻译", 2);
            notificationChannel.setShowBadge(false);
            notificationManager.createNotificationChannel(notificationChannel);
        }
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, "screen") : new Notification.Builder(this);
        builder.setContentTitle("屏幕翻译在待着").setContentText("点一下那个小圆，划一块就能翻").setSmallIcon(17301591).setOngoing(true);
        return builder.build();
    }

    private void fg(boolean z) {
        Notification notificationNotif = notif();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(9911, notificationNotif, z ? 1073741856 : 1073741824);
        } else if (Build.VERSION.SDK_INT >= 29) {
            startForeground(9911, notificationNotif, 32);
        } else {
            startForeground(9911, notificationNotif);
        }
    }

    private boolean bindCapture(int i, Intent intent) {
        try {
            MediaProjectionManager mediaProjectionManager = (MediaProjectionManager) getSystemService("media_projection");
            fg(true);
            MediaProjection mediaProjection = mediaProjectionManager.getMediaProjection(i, intent);
            this.proj = mediaProjection;
            if (mediaProjection == null) {
                return false;
            }
            mediaProjection.registerCallback(new MediaProjection.Callback() {
                @Override
                public void onStop() {
                    OverlayService.this.releaseCapture();
                }
            }, this.ui);
            DisplayMetrics displayMetrics = new DisplayMetrics();
            this.wm.getDefaultDisplay().getRealMetrics(displayMetrics);
            this.capW = displayMetrics.widthPixels;
            int i2 = displayMetrics.heightPixels;
            this.capH = i2;
            this.reader = ImageReader.newInstance(this.capW, i2, 1, 2);
            this.vd = this.proj.createVirtualDisplay("sayless", this.capW, this.capH, displayMetrics.densityDpi, 16, this.reader.getSurface(), null, null);
            return true;
        } catch (Throwable unused) {
            releaseCapture();
            return false;
        }
    }

    public void releaseCapture() {
        try {
            VirtualDisplay virtualDisplay = this.vd;
            if (virtualDisplay != null) {
                virtualDisplay.release();
            }
        } catch (Throwable unused) {
        }
        try {
            ImageReader imageReader = this.reader;
            if (imageReader != null) {
                imageReader.close();
            }
        } catch (Throwable unused2) {
        }
        try {
            MediaProjection mediaProjection = this.proj;
            if (mediaProjection != null) {
                mediaProjection.stop();
            }
        } catch (Throwable unused3) {
        }
        this.vd = null;
        this.reader = null;
        this.proj = null;
    }

    public Bitmap grab() {
        ImageReader source = reader;
        if (source == null) return null;
        Image image = null;
        try {
            // Discard the frame that still contains the floating controls.
            try (Image stale = source.acquireLatestImage()) { }
            long deadline = android.os.SystemClock.elapsedRealtime() + 700;
            while (android.os.SystemClock.elapsedRealtime() < deadline) {
                image = source.acquireLatestImage();
                if (image != null) break;
                Thread.sleep(40);
            }
            if (image == null) return null;
            Image.Plane plane = image.getPlanes()[0];
            int pitch = plane.getRowStride() / plane.getPixelStride();
            int h = image.getHeight();
            Bitmap padded = Bitmap.createBitmap(pitch, h, Bitmap.Config.ARGB_8888);
            padded.copyPixelsFromBuffer(plane.getBuffer());
            Bitmap visible = Bitmap.createBitmap(padded, 0, 0, image.getWidth(), h);
            if (visible != padded) padded.recycle();
            return upright(visible);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            return null;
        } catch (RuntimeException unavailable) {
            return null;
        } finally {
            if (image != null) image.close();
        }
    }

    private Bitmap upright(Bitmap bitmap) {
        int i;
        int i2;
        try {
            DisplayMetrics displayMetrics = new DisplayMetrics();
            wm.getDefaultDisplay().getRealMetrics(displayMetrics);
            i = displayMetrics.widthPixels;
            i2 = displayMetrics.heightPixels;
        } catch (Throwable unavailable) {
            return bitmap;
        }
        if (bitmap.getWidth() == i && bitmap.getHeight() == i2) {
            return bitmap;
        }
        int[] iArr = {90, 270, 180};
        for (int i3 = 0; i3 < 3; i3++) {
            int i4 = iArr[i3];
            Matrix matrix = new Matrix();
            matrix.postRotate(i4);
            Bitmap bitmapCreateBitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
            if (bitmapCreateBitmap.getWidth() == i && bitmapCreateBitmap.getHeight() == i2) {
                if (bitmapCreateBitmap != bitmap) {
                    bitmap.recycle();
                }
                return bitmapCreateBitmap;
            }
            if (bitmapCreateBitmap != bitmap) {
                bitmapCreateBitmap.recycle();
            }
        }
        return bitmap;
    }

    public int dp(float f) {
        return (int) TypedValue.applyDimension(1, f, getResources().getDisplayMetrics());
    }

    private int navH() {
        try {
            int identifier = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
            if (identifier > 0) {
                return getResources().getDimensionPixelSize(identifier);
            }
        } catch (Throwable unused) {
        }
        return dp(24.0f);
    }

    private GradientDrawable round(int i, int i2, int i3) {
        GradientDrawable gradientDrawable = new GradientDrawable();
        gradientDrawable.setShape(0);
        gradientDrawable.setColor(i);
        gradientDrawable.setCornerRadius(i3);
        if (i2 != 0) {
            gradientDrawable.setStroke(dp(1.0f), i2);
        }
        return gradientDrawable;
    }

    private void addBall() {
        this.ball = new BallView(this);
        int iDp = dp(52.0f);
        WindowManager.LayoutParams layoutParams = new WindowManager.LayoutParams(iDp, iDp, windowType(), 520, -3);
        this.ballLp = layoutParams;
        layoutParams.gravity = 8388659;
        this.ballLp.x = (getResources().getDisplayMetrics().widthPixels - iDp) - dp(8.0f);
        this.ballLp.y = (int) (getResources().getDisplayMetrics().heightPixels * 0.42f);
        this.ball.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent motionEvent) {
                int actionMasked = motionEvent.getActionMasked();
                if (actionMasked == 0) {
                    OverlayService overlayService = OverlayService.this;
                    overlayService.downX = overlayService.lastX = (int) motionEvent.getRawX();
                    OverlayService overlayService2 = OverlayService.this;
                    overlayService2.downY = overlayService2.lastY = (int) motionEvent.getRawY();
                    OverlayService.this.moved = false;
                    return true;
                }
                if (actionMasked == 1) {
                    if (!OverlayService.this.moved) {
                        OverlayService.this.toggleMenu();
                    }
                    return true;
                }
                if (actionMasked != 2) {
                    return false;
                }
                int rawX = (int) motionEvent.getRawX();
                int rawY = (int) motionEvent.getRawY();
                if (Math.abs(rawX - OverlayService.this.downX) > OverlayService.this.dp(6.0f) || Math.abs(rawY - OverlayService.this.downY) > OverlayService.this.dp(6.0f)) {
                    OverlayService.this.moved = true;
                }
                if (OverlayService.this.moved) {
                    OverlayService.this.ballLp.x += rawX - OverlayService.this.lastX;
                    OverlayService.this.ballLp.y += rawY - OverlayService.this.lastY;
                    OverlayService.this.lastX = rawX;
                    OverlayService.this.lastY = rawY;
                    try {
                        OverlayService.this.wm.updateViewLayout(OverlayService.this.ball, OverlayService.this.ballLp);
                    } catch (Throwable unused) {
                    }
                    OverlayService.this.hideMenu();
                }
                return true;
            }
        });
        try {
            this.wm.addView(this.ball, this.ballLp);
        } catch (Throwable unused) {
        }
    }

    private int windowType() {
        return Build.VERSION.SDK_INT >= 26 ? 2038 : 2002;
    }

    public void toggleMenu() {
        int iMin;
        if (this.menu != null) {
            hideMenu();
            return;
        }
        LinearLayout linearLayout = new LinearLayout(this);
        this.menu = linearLayout;
        linearLayout.setOrientation(1);
        this.menu.setBackground(round(-263177, -1842726, dp(14.0f)));
        this.menu.setPadding(dp(4.0f), dp(5.0f), dp(4.0f), dp(5.0f));
        this.menu.setElevation(dp(8.0f));
        this.menu.addView(row("翻译", "tr"));
        this.menu.addView(row("识图", "see"));
        WindowManager.LayoutParams layoutParams = new WindowManager.LayoutParams(dp(74.0f), -2, windowType(), 8, -3);
        this.menuLp = layoutParams;
        layoutParams.gravity = 8388659;
        int i = getResources().getDisplayMetrics().widthPixels;
        int i2 = getResources().getDisplayMetrics().heightPixels;
        int iDp = dp(74.0f);
        int iDp2 = dp(84.0f);
        int iDp3 = dp(52.0f);
        int i3 = iDp3 / 2;
        boolean z = this.ballLp.x + i3 > i / 2;
        WindowManager.LayoutParams layoutParams2 = this.menuLp;
        if (z) {
            iMin = Math.max(dp(6.0f), (this.ballLp.x - iDp) - dp(8.0f));
        } else {
            iMin = Math.min((i - iDp) - dp(6.0f), this.ballLp.x + iDp3 + dp(8.0f));
        }
        layoutParams2.x = iMin;
        this.menuLp.y = Math.max(dp(6.0f), Math.min((i2 - iDp2) - dp(6.0f), (this.ballLp.y + i3) - (iDp2 / 2)));
        try {
            this.wm.addView(this.menu, this.menuLp);
        } catch (Throwable unused) {
        }
    }

    private TextView row(String str, final String str2) {
        TextView textView = new TextView(this);
        textView.setText(str);
        textView.setTextColor(-15000805);
        textView.setTextSize(14.0f);
        textView.setGravity(17);
        textView.setPadding(dp(6.0f), dp(10.0f), dp(6.0f), dp(10.0f));
        textView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                OverlayService.this.hideMenu();
                OverlayService.this.beginFlow(str2);
            }
        });
        return textView;
    }

    public void hideMenu() {
        LinearLayout linearLayout = this.menu;
        if (linearLayout == null) {
            return;
        }
        try {
            this.wm.removeView(linearLayout);
        } catch (Throwable unused) {
        }
        this.menu = null;
    }

    public void beginFlow(String str) {
        this.want = str;
        this.panelTitle = "see".equals(str) ? "看到" : "译文";
        if (this.proj == null || this.reader == null) {
            askCapture();
        } else {
            captureAndPick(260);
        }
    }

    private void askCapture() {
        Intent intent = new Intent(this, CaptureActivity.class);
        intent.addFlags(268435456);
        intent.putExtra("want", this.want);
        try {
            startActivity(intent);
        } catch (Throwable unused) {
            toast("打不开那个授权窗口，去「我 → 屏幕翻译」里点一下");
        }
    }

    private void captureAndPick(int i) {
        View view = this.ball;
        if (view != null) {
            view.setVisibility(8);
        }
        this.ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                OverlayService overlayService = OverlayService.this;
                overlayService.frame = overlayService.grab();
                if (OverlayService.this.ball != null) {
                    OverlayService.this.ball.setVisibility(0);
                }
                if (OverlayService.this.frame == null) {
                    OverlayService.this.showNote("没抓到屏幕，再点一次试试");
                } else {
                    OverlayService.this.beginSelect();
                }
            }
        }, i);
    }

    public void beginSelect() {
        FrameLayout frameLayout = new FrameLayout(this);
        this.selWrap = frameLayout;
        frameLayout.setBackgroundColor(0);
        SelView selView = new SelView(this);
        this.selView = selView;
        this.selWrap.addView(selView, new FrameLayout.LayoutParams(-1, -1));
        TextView textView = new TextView(this);
        textView.setText("圈住要".concat(this.want.equals("see") ? "看的地方" : "翻的字"));
        textView.setTextColor(-1);
        textView.setTextSize(13.0f);
        textView.setGravity(17);
        textView.setBackground(round(-872415232, 0, dp(14.0f)));
        textView.setPadding(dp(14.0f), dp(7.0f), dp(14.0f), dp(7.0f));
        FrameLayout.LayoutParams layoutParams = new FrameLayout.LayoutParams(-2, -2);
        layoutParams.gravity = 49;
        layoutParams.topMargin = dp(48.0f);
        this.selWrap.addView(textView, layoutParams);
        WindowManager.LayoutParams layoutParams2 = new WindowManager.LayoutParams(-1, -1, windowType(), 776, -3);
        this.selLp = layoutParams2;
        layoutParams2.gravity = 8388659;
        this.selLp.x = 0;
        this.selLp.y = 0;
        try {
            this.wm.addView(this.selWrap, this.selLp);
        } catch (Throwable unused) {
            toast("浮层没加上，看看悬浮窗权限");
            this.selWrap = null;
        }
    }

    public void endSelect() {
        FrameLayout frameLayout = this.selWrap;
        if (frameLayout == null) {
            return;
        }
        try {
            this.wm.removeView(frameLayout);
        } catch (Throwable unused) {
        }
        this.selWrap = null;
        this.selView = null;
    }

    class SelView extends View {
        private final Paint dim;
        private boolean down;
        private final Paint edge;
        private float ex;
        private float ey;
        private float sx;
        private float sy;

        SelView(Context context) {
            super(context);
            Paint paint = new Paint();
            this.dim = paint;
            Paint paint2 = new Paint();
            this.edge = paint2;
            paint.setColor(-2013265920);
            paint2.setColor(-8400449);
            paint2.setStyle(Paint.Style.STROKE);
            paint2.setStrokeWidth(OverlayService.this.dp(1.5f));
            paint2.setAntiAlias(true);
        }

        @Override
        public boolean onTouchEvent(MotionEvent motionEvent) {
            float x = motionEvent.getX();
            float y = motionEvent.getY();
            int actionMasked = motionEvent.getActionMasked();
            if (actionMasked == 0) {
                this.down = true;
                this.ex = x;
                this.sx = x;
                this.ey = y;
                this.sy = y;
                invalidate();
                return true;
            }
            if (actionMasked != 1) {
                if (actionMasked != 2) {
                    return false;
                }
                this.ex = x;
                this.ey = y;
                invalidate();
                return true;
            }
            this.down = false;
            this.ex = x;
            this.ey = y;
            final Rect rect = rect();
            invalidate();
            OverlayService.this.ui.post(new Runnable() {
                @Override
                public void run() {
                    OverlayService.this.endSelect();
                    if (rect.width() < OverlayService.this.dp(24.0f) || rect.height() < OverlayService.this.dp(24.0f)) {
                        return;
                    }
                    OverlayService.this.onPicked(rect);
                }
            });
            return true;
        }

        private Rect rect() {
            return new Rect((int) Math.min(this.sx, this.ex), (int) Math.min(this.sy, this.ey), (int) Math.max(this.sx, this.ex), (int) Math.max(this.sy, this.ey));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (!this.down && this.sx == this.ex && this.sy == this.ey) {
                canvas.drawRect(0.0f, 0.0f, getWidth(), getHeight(), this.dim);
                return;
            }
            Rect rect = rect();
            canvas.drawRect(0.0f, 0.0f, getWidth(), rect.top, this.dim);
            canvas.drawRect(0.0f, rect.bottom, getWidth(), getHeight(), this.dim);
            canvas.drawRect(0.0f, rect.top, rect.left, rect.bottom, this.dim);
            canvas.drawRect(rect.right, rect.top, getWidth(), rect.bottom, this.dim);
            canvas.drawRect(rect, this.edge);
        }
    }

    public void onPicked(Rect rect) {
        Bitmap source = frame;
        frame = null;
        if (source == null) {
            showNote("没抓到屏幕，再点一次试试");
            return;
        }
        Bitmap crop = null;
        try {
            Rect bounds = new Rect(0, 0, source.getWidth(), source.getHeight());
            if (!bounds.intersect(rect) || bounds.isEmpty()) {
                showNote("圈太小了，再划大一点");
                return;
            }
            crop = Bitmap.createBitmap(source, bounds.left, bounds.top, bounds.width(), bounds.height());
            if (bounds.width() > 1280) {
                int h = Math.max(1, (int) (bounds.height() * 1280f / bounds.width()));
                Bitmap small = Bitmap.createScaledBitmap(crop, 1280, h, true);
                if (crop != source && crop != small) crop.recycle();
                crop = small;
            }
            showLoading();
            ask(crop);
        } catch (Throwable failure) {
            showNote("这块没取出来，再划一次");
        } finally {
            if (source != crop) source.recycle();
        }
    }

    public void closePanel() {
        FrameLayout frameLayout = this.panelWrap;
        if (frameLayout == null) {
            return;
        }
        try {
            this.wm.removeView(frameLayout);
        } catch (Throwable unused) {
        }
        this.panelWrap = null;
    }

    private LinearLayout basePanel() {
        closePanel();
        FrameLayout frameLayout = new FrameLayout(this);
        this.panelWrap = frameLayout;
        frameLayout.setBackgroundColor(855638016);
        this.panelWrap.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                OverlayService.this.closePanel();
            }
        });
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setOrientation(1);
        GradientDrawable gradientDrawable = new GradientDrawable();
        gradientDrawable.setShape(0);
        gradientDrawable.setColor(-263177);
        float fDp = dp(20.0f);
        gradientDrawable.setCornerRadii(new float[]{fDp, fDp, fDp, fDp, 0.0f, 0.0f, 0.0f, 0.0f});
        linearLayout.setBackground(gradientDrawable);
        linearLayout.setPadding(dp(18.0f), dp(14.0f), dp(18.0f), dp(12.0f) + navH());
        linearLayout.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
            }
        });
        LinearLayout linearLayout2 = new LinearLayout(this);
        linearLayout2.setOrientation(0);
        linearLayout2.setGravity(16);
        TextView textView = new TextView(this);
        textView.setText(this.panelTitle);
        textView.setTextColor(-8751250);
        textView.setTextSize(12.0f);
        textView.setLetterSpacing(0.08f);
        linearLayout2.addView(textView, new LinearLayout.LayoutParams(0, -2, 1.0f));
        TextView textView2 = new TextView(this);
        textView2.setText("收");
        textView2.setTextColor(-8751250);
        textView2.setTextSize(13.0f);
        textView2.setPadding(dp(10.0f), dp(4.0f), dp(4.0f), dp(4.0f));
        textView2.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                OverlayService.this.closePanel();
            }
        });
        linearLayout2.addView(textView2);
        linearLayout.addView(linearLayout2);
        FrameLayout.LayoutParams layoutParams = new FrameLayout.LayoutParams(-1, -2);
        layoutParams.gravity = 80;
        this.panelWrap.addView(linearLayout, layoutParams);
        WindowManager.LayoutParams layoutParams2 = new WindowManager.LayoutParams(-1, -1, windowType(), 264, -3);
        this.panelLp = layoutParams2;
        layoutParams2.gravity = 8388659;
        try {
            this.wm.addView(this.panelWrap, this.panelLp);
        } catch (Throwable unused) {
        }
        this.panelWrap.setTag(linearLayout);
        return linearLayout;
    }

    public void showNote(String str) {
        LinearLayout linearLayoutBasePanel = basePanel();
        TextView textView = new TextView(this);
        textView.setText(str);
        textView.setTextColor(-8751250);
        textView.setTextSize(14.0f);
        textView.setLineSpacing(dp(5.0f), 1.0f);
        textView.setPadding(0, dp(12.0f), 0, dp(10.0f));
        linearLayoutBasePanel.addView(textView);
    }

    private void showLoading() {
        LinearLayout linearLayoutBasePanel = basePanel();
        TextView textView = new TextView(this);
        textView.setText(this.want.equals("see") ? "看着…" : "翻着…");
        textView.setTextColor(-8751250);
        textView.setTextSize(14.0f);
        textView.setPadding(0, dp(14.0f), 0, dp(16.0f));
        linearLayoutBasePanel.addView(textView);
    }

    public void showResult(String str) {
        this.fullText = str;
        LinearLayout linearLayoutBasePanel = basePanel();
        ScrollView scrollView = new ScrollView(this);
        scrollView.setVerticalScrollBarEnabled(false);
        TextView textView = new TextView(this);
        this.bodyView = textView;
        textView.setTextSize(16.0f);
        this.bodyView.setTextColor(-15000805);
        this.bodyView.setLineSpacing(dp(7.0f), 1.0f);
        this.bodyView.setHighlightColor(0);
        this.bodyView.setTextIsSelectable(false);
        scrollView.addView(this.bodyView);
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(-1, 0, 1.0f);
        layoutParams.topMargin = dp(10.0f);
        linearLayoutBasePanel.addView(scrollView, layoutParams);
        FrameLayout.LayoutParams layoutParams2 = (FrameLayout.LayoutParams) linearLayoutBasePanel.getLayoutParams();
        layoutParams2.height = (int) (getResources().getDisplayMetrics().heightPixels * 0.42f);
        linearLayoutBasePanel.setLayoutParams(layoutParams2);
        List<String> listSplitSentences = splitSentences(str);
        this.segs = listSplitSentences;
        this.sel = new boolean[listSplitSentences.size()];
        paintSegments();
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setOrientation(0);
        linearLayout.setGravity(16);
        linearLayout.setPadding(0, dp(10.0f), 0, 2);
        TextView textView2 = new TextView(this);
        textView2.setText("点句子可以挑，再点一下取消");
        textView2.setTextColor(-5725030);
        textView2.setTextSize(11.0f);
        linearLayout.addView(textView2, new LinearLayout.LayoutParams(0, -2, 1.0f));
        TextView textView3 = new TextView(this);
        this.copyBtn = textView3;
        textView3.setText("复制全部");
        this.copyBtn.setTextColor(-1);
        this.copyBtn.setTextSize(13.0f);
        this.copyBtn.setGravity(17);
        this.copyBtn.setPadding(dp(16.0f), dp(9.0f), dp(16.0f), dp(9.0f));
        this.copyBtn.setBackground(round(-15765924, 0, dp(18.0f)));
        this.copyBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                OverlayService.this.copy();
            }
        });
        linearLayout.addView(this.copyBtn);
        linearLayoutBasePanel.addView(linearLayout);
    }

    public void paintSegments() {
        if (this.bodyView == null) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        ArrayList arrayList = new ArrayList();
        for (int i = 0; i < this.segs.size(); i++) {
            int length = sb.length();
            sb.append(this.segs.get(i));
            arrayList.add(new int[]{length, sb.length(), i});
            sb.append('\n');
        }
        SpannableString spannableString = new SpannableString(sb.toString());
        for (int i2 = 0; i2 < arrayList.size(); i2++) {
            int[] iArr = (int[]) arrayList.get(i2);
            final int i3 = iArr[2];
            spannableString.setSpan(new ClickableSpan() {
                @Override
                public void onClick(View view) {
                    OverlayService.this.sel[i3] = !OverlayService.this.sel[i3];
                    OverlayService.this.paintSegments();
                }

                @Override
                public void updateDrawState(TextPaint textPaint) {
                    textPaint.setUnderlineText(false);
                    textPaint.setColor(OverlayService.this.sel[i3] ? -15765924 : -15000805);
                }
            }, iArr[0], iArr[1], 33);
            if (this.sel[i3]) {
                spannableString.setSpan(new BackgroundColorSpan(-1772562), iArr[0], iArr[1], 33);
            }
        }
        this.bodyView.setText(spannableString);
        this.bodyView.setMovementMethod(LinkMovementMethod.getInstance());
        updateCopyLabel();
    }

    private void updateCopyLabel() {
        if (this.copyBtn == null) {
            return;
        }
        int i = 0;
        int i2 = 0;
        while (true) {
            boolean[] zArr = this.sel;
            if (i >= zArr.length) {
                break;
            }
            if (zArr[i]) {
                i2++;
            }
            i++;
        }
        if (i2 == 0) {
            this.copyBtn.setText("复制全部");
            return;
        }
        if (i2 == this.segs.size()) {
            this.copyBtn.setText("复制全部");
            return;
        }
        this.copyBtn.setText("复制这 " + i2 + " 句");
    }

    public void copy() {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        for (int i2 = 0; i2 < this.segs.size(); i2++) {
            if (this.sel[i2]) {
                sb.append(this.segs.get(i2));
                i++;
            }
        }
        ((ClipboardManager) getSystemService("clipboard")).setPrimaryClip(ClipData.newPlainText(this.panelTitle, i > 0 ? sb.toString() : this.fullText));
        toast("复制了");
        closePanel();
    }

    private static List<String> splitSentences(String text) {
        List<String> sentences = new ArrayList<>();
        StringBuilder part = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            part.append(c);
            boolean fullStop = c == '.' && (i + 1 == text.length() || !Character.isDigit(text.charAt(i+1)));
            if (fullStop || "。！？；\n!?;".indexOf(c) >= 0) {
                String sentence = part.toString().trim();
                if (!sentence.isEmpty()) sentences.add(sentence);
                part.setLength(0);
            }
        }
        String last = part.toString().trim();
        if (!last.isEmpty()) sentences.add(last);
        if (sentences.isEmpty()) sentences.add(text.trim());
        return sentences;
    }

    private void ask(final Bitmap bitmap) {
        final boolean describe = "see".equals(want);
        new Thread(() -> {
            HttpURLConnection connection = null;
            try {
                SharedPreferences prefs = getSharedPreferences("homebound", MODE_PRIVATE);
                JSONObject config;
                try { config = new JSONObject(prefs.getString("homebound.cfg", "{}")); }
                catch (Exception invalid) { config = new JSONObject(); }
                String base = cut(config.optString("base", ""));
                String key = config.optString("key", "");
                String model = prefs.getString("homebound.screenModel", "").trim();
                if (model.isEmpty()) model = config.optString("model", "").trim();
                if (base.isEmpty() || key.isEmpty()) {
                    ui.post(() -> showNote("还没配地址和钥匙，先在 App 里填上。"));
                    return;
                }
                ByteArrayOutputStream data = new ByteArrayOutputStream();
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, data);
                String image = "data:image/jpeg;base64," + Base64.encodeToString(data.toByteArray(), Base64.NO_WRAP);
                String prompt = describe ? "这是手机屏幕上的一小块。用两三句普通话说明白图里是什么、有什么值得注意的。别客套，别说“这是一张图片”。" : "把图里的文字翻译成中文；原文若是中文，就译成英文。只输出译文，一句一行，不要解释、不要加引号、不要复述原文。看不清的字不要猜。";
                JSONArray content = new JSONArray()
                    .put(new JSONObject().put("type", "text").put("text", prompt))
                    .put(new JSONObject().put("type", "image_url").put("image_url", new JSONObject().put("url", image)));
                JSONArray messages = new JSONArray().put(new JSONObject().put("role", "user").put("content", content));
                JSONObject body = new JSONObject().put("model", model).put("messages", messages)
                    .put("temperature", 0.2).put("max_tokens", 900);
                connection = (HttpURLConnection) new URL(base + "/chat/completions").openConnection();
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(50000);
                connection.setRequestMethod("POST");
                connection.setRequestProperty("Content-Type","application/json");
                connection.setRequestProperty("Authorization","Bearer " + key);
                connection.setDoOutput(true);
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(body.toString().getBytes("UTF-8"));
                }
                int status = connection.getResponseCode();
                if (status >= 400) {
                    String note = status == 400 || status == 404 || status == 415 || status == 422
                        ? "这个模型好像不认图。去「模型与钥匙」换个能看图的模型。"
                        : "这条线没应（" + status + "）";
                    ui.post(() -> showNote(note));
                    return;
                }
                String response;
                try (InputStream in = connection.getInputStream()) { response = readAll(in); }
                String answer = new JSONObject(response).getJSONArray("choices").getJSONObject(0)
                    .getJSONObject("message").get("content").toString().trim();
                if (answer.isEmpty()) ui.post(() -> showNote("它没给出东西，再划一次试试"));
                else ui.post(() -> showResult(answer));
            } catch (Throwable unavailable) {
                ui.post(() -> showNote("没连上，或者等太久"));
            } finally {
                if (connection != null) connection.disconnect();
                bitmap.recycle();
            }
        }, "SayLess-screen").start();
    }

    public static String cut(String str) {
        if (str == null) {
            return "";
        }
        String strTrim = str.trim();
        while (strTrim.endsWith("/")) {
            strTrim = strTrim.substring(0, strTrim.length() - 1);
        }
        return strTrim.endsWith("/chat/completions") ? strTrim.substring(0, strTrim.length() - 17) : strTrim;
    }

    public static String readAll(InputStream inputStream) throws Exception {
        if (inputStream == null) {
            return "";
        }
        BufferedReader bufferedReader = new BufferedReader(new InputStreamReader(inputStream, "UTF-8"));
        StringBuilder sb = new StringBuilder();
        while (true) {
            String line = bufferedReader.readLine();
            if (line == null) {
                bufferedReader.close();
                return sb.toString();
            }
            sb.append(line);
        }
    }

    private void toast(String str) {
        Toast.makeText(this, str, 0).show();
    }

    class BallView extends View {
        private final Paint edge;
        private final Paint fill;
        private final Path path;
        private final Paint wave;

        BallView(Context context) {
            super(context);
            Paint paint = new Paint(1);
            this.fill = paint;
            Paint paint2 = new Paint(1);
            this.edge = paint2;
            Paint paint3 = new Paint(1);
            this.wave = paint3;
            this.path = new Path();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(-134480905);
            paint2.setStyle(Paint.Style.STROKE);
            paint2.setStrokeWidth(OverlayService.this.dp(1.0f));
            paint2.setColor(-2303536);
            paint3.setStyle(Paint.Style.STROKE);
            paint3.setColor(-11629988);
            paint3.setStrokeCap(Paint.Cap.ROUND);
            paint3.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float width = getWidth();
            float height = getHeight();
            float fMin = Math.min(width, height) / 2.0f;
            float f = width / 2.0f;
            float f2 = height / 2.0f;
            canvas.drawCircle(f, f2, fMin - OverlayService.this.dp(0.5f), this.fill);
            canvas.drawCircle(f, f2, fMin - OverlayService.this.dp(0.5f), this.edge);
            float fMin2 = Math.min(width, height) / 52.0f;
            this.wave.setStrokeWidth(6.4f * fMin2);
            this.path.reset();
            float f3 = fMin2 * 28.5f;
            this.path.moveTo(9.5f * fMin2, f3);
            float f4 = fMin2 * 19.5f;
            float f5 = 24.0f * fMin2;
            this.path.cubicTo(fMin2 * 14.0f, fMin2 * 19.0f, f4, f4, f5, fMin2 * 26.0f);
            this.path.cubicTo(f3, fMin2 * 32.5f, fMin2 * 33.0f, fMin2 * 32.0f, fMin2 * 37.5f, f5);
            float f6 = 20.3f * fMin2;
            this.path.quadTo(40.0f * fMin2, f6, fMin2 * 43.0f, f6);
            canvas.drawPath(this.path, this.wave);
        }
    }
}
