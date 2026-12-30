package com.yu.pocket;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/** Render and interact with the current shared desktop. All methods run on the UI thread. */
public final class DeskView extends View {
    public interface Sink {
        void pointer(String kind, int x, int y, int delta);
    }

    private static final int IDLE = 0, PRESS = 1, DRAG = 2, MOVE = 3,
            MULTI = 4, WAIT_FOR_UP = 5;
    private static final int DECIDING = 0, SCROLL = 1, PAN = 2, PINCH = 3;
    private static final float MAX_ZOOM = 12f;
    private static final int AQUA = 0xff53e4ce;

    private final Paint imagePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path arrow = new Path();
    private final float dp, slop, doubleTapSlop;
    private Sink sink;
    private Bitmap image;
    private int screenW, screenH;
    private boolean interactive, pad, cursorVisible, leftHeld;
    private float zoom = 1f, scale, cursorX, cursorY;
    private long rippleUntil;
    private float rippleX, rippleY;

    private int state, primary, secondary, twoFingerMode;
    private float startX, startY, lastX, lastY, initialSpan, lastSpan, wheel;
    private float prevTapX, prevTapY;
    private long prevTapTime = -1;
    private boolean validPress, secondTap, useRight;

    public DeskView(Context context) {
        super(context);
        dp = getResources().getDisplayMetrics().density;
        ViewConfiguration cfg = ViewConfiguration.get(context);
        slop = Math.max(1, cfg.getScaledTouchSlop());
        doubleTapSlop = Math.min(cfg.getScaledDoubleTapSlop(), 14f * dp);
        setBackgroundColor(0xff091621);
        setContentDescription("电脑桌面。轻点左键，长按右键，双指缩放");
        setClickable(true);
        arrow.moveTo(0, 0);
        arrow.lineTo(1.7f, 19.5f);
        arrow.lineTo(6.6f, 14.4f);
        arrow.lineTo(10.3f, 22.6f);
        arrow.lineTo(14.3f, 20.7f);
        arrow.lineTo(10.4f, 12.7f);
        arrow.lineTo(17.6f, 12.1f);
        arrow.close();
        ink.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setSink(Sink next) {
        if (sink != next) {
            cancelInput();
            sink = next;
        }
    }

    public void setInteractive(boolean enable) {
        if (enable == interactive) return;
        cancelInput();
        interactive = enable;
        invalidate();
    }

    /** The caller owns the bitmap. Only the newest reference is retained. */
    public void frame(Bitmap next, int width, int height) {
        if (next == null || next.isRecycled() || width < 1 || height < 1) return;
        if (width != screenW || height != screenH) {
            // Release using the old coordinates before changing the coordinate system.
            cancelInput();
            screenW = width;
            screenH = height;
            cursorX = (width - 1) * .5f;
            cursorY = (height - 1) * .5f;
            cursorVisible = false;
            resetViewport();
        }
        image = next;
        invalidate();
    }

    public void clear() {
        cancelInput();
        interactive = false;
        image = null;
        screenW = screenH = 0;
        cursorVisible = false;
        resetViewport();
        invalidate();
    }

    private boolean hasFrame() {
        return image != null && !image.isRecycled() && scale > 0;
    }

    private boolean canSend() {
        return interactive && sink != null && hasFrame();
    }

    public void fit() {
        cancelInput();
        resetViewport();
        invalidate();
    }

    private void resetViewport() {
        zoom = 1;
        if (screenW < 1 || screenH < 1 || getWidth() < 1 || getHeight() < 1) {
            scale = 0;
            rect.setEmpty();
        } else {
            place(0, 0, 1);
        }
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        fit();
    }

    public void toggleMode() {
        cancelInput();
        pad = !pad;
        if (pad && hasFrame()) ensureCursorVisible();
        invalidate();
    }

    public boolean touchpad() { return pad; }

    public void zoomBy(float factor) {
        if (!hasFrame() || !Float.isFinite(factor) || factor <= 0) return;
        cancelInput();
        float cx = getWidth() * .5f, cy = getHeight() * .5f;
        transform(cx, cy, cx, cy, factor);
    }

    private static float clamp(float x, float lo, float hi) {
        return Math.max(lo, Math.min(hi, x));
    }

    private static float axis(float offset, float size, int viewport) {
        return size <= viewport ? (viewport - size) * .5f : clamp(offset, viewport - size, 0);
    }

    private void place(float x, float y, float z) {
        zoom = z;
        scale = Math.min((float) getWidth() / screenW, (float) getHeight() / screenH) * z;
        float w = screenW * scale, h = screenH * scale;
        x = axis(x, w, getWidth());
        y = axis(y, h, getHeight());
        rect.set(x, y, x + w, y + h);
    }

    private void transform(float fromX, float fromY, float toX, float toY, float factor) {
        float z = clamp(zoom * factor, 1, MAX_ZOOM);
        float ratio = z / zoom;
        place(toX - (fromX - rect.left) * ratio, toY - (fromY - rect.top) * ratio, z);
        invalidate();
    }

    private float screenX() { return rect.left + (cursorX + .5f) * scale; }
    private float screenY() { return rect.top + (cursorY + .5f) * scale; }

    private void setAbsolute(float x, float y) {
        cursorX = clamp((x - rect.left) / scale - .5f, 0, screenW - 1);
        cursorY = clamp((y - rect.top) / scale - .5f, 0, screenH - 1);
        cursorVisible = true;
        invalidate();
    }

    private void ensureCursorVisible() {
        if (screenX() < 0 || screenX() >= getWidth() || screenY() < 0 || screenY() >= getHeight()) {
            setAbsolute(getWidth() * .5f, getHeight() * .5f);
        }
    }

    private void moveRelative(float dx, float dy) {
        cursorX = clamp(cursorX + dx / scale, 0, screenW - 1);
        cursorY = clamp(cursorY + dy / scale, 0, screenH - 1);
        cursorVisible = true;
        // Follow a trackpad cursor near the viewport boundary when magnified.
        float mx = Math.min(22 * dp, getWidth() * .15f);
        float my = Math.min(22 * dp, getHeight() * .15f);
        float x = screenX(), y = screenY();
        place(rect.left + clamp(x, mx, getWidth() - mx) - x,
                rect.top + clamp(y, my, getHeight() - my) - y, zoom);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!hasFrame()) return;
        canvas.drawBitmap(image, null, rect, imagePaint);
        if (!interactive || (!cursorVisible && !pad)) return;
        long remaining = rippleUntil - SystemClock.uptimeMillis();
        if (remaining > 0) {
            float t = remaining / 300f;
            float x = rect.left + (rippleX + .5f) * scale;
            float y = rect.top + (rippleY + .5f) * scale;
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeWidth(2.5f * dp);
            ink.setColor(AQUA);
            ink.setAlpha((int) (245 * t));
            canvas.drawCircle(x, y, (9 + 21 * (1 - t)) * dp, ink);
            postInvalidateOnAnimation();
        }
        float x = screenX(), y = screenY();
        if (x < 0 || y < 0 || x >= getWidth() || y >= getHeight()) return;
        int save = canvas.save();
        canvas.translate(x, y);
        canvas.scale(x > getWidth() - dp * 21 ? -dp : dp, y > getHeight() - dp * 26 ? -dp : dp);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(2.6f);
        ink.setColor(0xf0091621);
        canvas.drawPath(arrow, ink);
        ink.setStyle(Paint.Style.FILL);
        ink.setColor(leftHeld ? AQUA : 0xffffffff);
        canvas.drawPath(arrow, ink);
        ink.setColor(leftHeld ? 0xff091621 : AQUA);
        canvas.drawCircle(5.5f, 10.1f, 2.2f, ink);
        canvas.restoreToCount(save);
    }

    private void send(String kind, int delta) {
        if (canSend()) sink.pointer(kind, Math.round(cursorX), Math.round(cursorY), delta);
    }

    private void release() {
        if (!leftHeld) return;
        leftHeld = false;
        // Always balance a dispatched down, even if a frame was dropped or resized.
        if (sink != null) sink.pointer("up", Math.round(cursorX), Math.round(cursorY), 0);
        invalidate();
    }

    private void pulse() {
        cursorVisible = true;
        rippleX = cursorX;
        rippleY = cursorY;
        rippleUntil = SystemClock.uptimeMillis() + 300;
        invalidate();
    }

    public void click(boolean right) {
        if (!canSend() || leftHeld) return;
        ensureCursorVisible();
        pulse();
        send(right ? "right" : "left", 0);
    }

    @Override public boolean performClick() {
        boolean handled = super.performClick();
        if (!canSend()) return handled;
        click(false);
        return true;
    }

    public void cancelInput() {
        removeCallbacks(longPress);
        state = IDLE;
        prevTapTime = -1;
        rippleUntil = 0;
        wheel = 0;
        release();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused) cancelInput();
    }

    @Override protected void onDetachedFromWindow() {
        cancelInput();
        super.onDetachedFromWindow();
    }

    private final Runnable longPress = new Runnable() {
        @Override public void run() {
            if (state != PRESS || !validPress || !canSend()) return;
            state = WAIT_FOR_UP;
            if (!pad) setAbsolute(startX, startY);
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            click(true);
        }
    };

    private void begin(MotionEvent e) {
        removeCallbacks(longPress);
        release();
        primary = e.getPointerId(0);
        startX = lastX = e.getX();
        startY = lastY = e.getY();
        state = PRESS;
        useRight = (e.getButtonState() & (MotionEvent.BUTTON_SECONDARY
                | MotionEvent.BUTTON_STYLUS_PRIMARY)) != 0;
        validPress = canSend() && (pad || rect.contains(startX, startY));
        float dx = startX - prevTapX, dy = startY - prevTapY;
        secondTap = prevTapTime >= 0 && e.getEventTime() - prevTapTime <= ViewConfiguration.getDoubleTapTimeout()
                && dx * dx + dy * dy <= doubleTapSlop * doubleTapSlop;
        prevTapTime = -1;
        if (!validPress) return;
        if (pad) ensureCursorVisible();
        postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
    }

    private void moveOne(float x, float y) {
        if (!validPress || !canSend() || (x == lastX && y == lastY)) return;
        if (state == PRESS) {
            float dx = x - startX, dy = y - startY;
            if (dx * dx + dy * dy < slop * slop) return;
            removeCallbacks(longPress);
            if (useRight) {
                state = WAIT_FOR_UP;
                return;
            }
            if (!pad || secondTap) {
                if (!pad) setAbsolute(startX, startY);
                state = DRAG;
                leftHeld = true;
                send("down", 0);
            } else {
                state = MOVE;
            }
        }
        if (state != DRAG && state != MOVE) return;
        if (pad) moveRelative(x - lastX, y - lastY);
        else setAbsolute(x, y);
        lastX = x;
        lastY = y;
        send("move", 0);
    }

    private void finishOne(MotionEvent e) {
        removeCallbacks(longPress);
        if (state == PRESS && validPress && canSend()) {
            // Reuse the first pixel for a double tap despite touch sensor jitter.
            if (!pad && !secondTap) setAbsolute(startX, startY);
            if (useRight) click(true);
            else {
                if (!secondTap) {
                    prevTapTime = e.getEventTime();
                    prevTapX = startX;
                    prevTapY = startY;
                }
                performClick();
            }
        }
        release();
        state = IDLE;
    }

    private float span(MotionEvent e, int i, int j) {
        float dx = e.getX(i) - e.getX(j), dy = e.getY(i) - e.getY(j);
        return Math.max(dp * 10, (float) Math.sqrt(dx * dx + dy * dy));
    }

    private void beginTwo(MotionEvent e) {
        removeCallbacks(longPress);
        release();
        prevTapTime = -1;
        primary = e.getPointerId(0);
        secondary = e.getPointerId(1);
        startX = lastX = (e.getX(0) + e.getX(1)) * .5f;
        startY = lastY = (e.getY(0) + e.getY(1)) * .5f;
        initialSpan = lastSpan = span(e, 0, 1);
        state = MULTI;
        wheel = 0;
        twoFingerMode = DECIDING;
    }

    private void moveTwo(MotionEvent e) {
        int i = e.findPointerIndex(primary), j = e.findPointerIndex(secondary);
        if (i < 0 || j < 0) {
            cancelInput();
            return;
        }
        float x = (e.getX(i) + e.getX(j)) * .5f;
        float y = (e.getY(i) + e.getY(j)) * .5f;
        float gap = span(e, i, j);
        float pinchSlop = Math.max(slop, initialSpan * .04f);
        if (twoFingerMode != PINCH && Math.abs(gap - initialSpan) > pinchSlop) {
            twoFingerMode = PINCH;
        } else if (twoFingerMode == DECIDING) {
            if (Math.abs(x - startX) < slop && Math.abs(y - startY) < slop) return;
            if (zoom > 1) twoFingerMode = PAN;
            else {
                twoFingerMode = SCROLL;
                if (canSend() && !pad && rect.contains(startX, startY)) setAbsolute(startX, startY);
            }
        }
        if (twoFingerMode == SCROLL) {
            if (canSend() && (pad || rect.contains(startX, startY))) {
                wheel += (y - lastY) / (24 * dp);
                int steps = (int) wheel;
                if (steps != 0) {
                    send("scroll", Math.max(-8, Math.min(8, steps)) * 120);
                    wheel -= steps;
                }
            }
        } else {
            transform(lastX, lastY, x, y, twoFingerMode == PINCH ? gap / lastSpan : 1);
        }
        lastX = x;
        lastY = y;
        lastSpan = gap;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!hasFrame()) {
            cancelInput();
            return false;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            begin(event);
            return true;
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            cancelInput();
            return true;
        }
        if (state == IDLE) return true;
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            if (event.getPointerCount() == 2 && state != WAIT_FOR_UP) beginTwo(event);
            else {
                cancelInput();
                state = WAIT_FOR_UP;
            }
        } else if (action == MotionEvent.ACTION_POINTER_UP) {
            // The final finger of a pinch must never turn into a click.
            cancelInput();
            state = WAIT_FOR_UP;
            if (pad) ensureCursorVisible();
        } else if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
            if (state == MULTI) moveTwo(event);
            else if (state != WAIT_FOR_UP) {
                int i = event.findPointerIndex(primary);
                if (i < 0) cancelInput();
                else moveOne(event.getX(i), event.getY(i));
            }
            if (action == MotionEvent.ACTION_UP) finishOne(event);
        }
        return true;
    }
}
