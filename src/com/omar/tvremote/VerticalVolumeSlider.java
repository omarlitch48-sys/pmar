package com.omar.tvremote;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;

public class VerticalVolumeSlider extends View {

    public interface OnVolumeStepListener {
        void onStep(int delta);
    }

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private final RectF pillRect = new RectF();
    private final Path speakerPath = new Path();

    private final float cornerRadius;
    private final float stepPx;
    private final float tapSlopPx;

    private float level = 35f; // 0..100 visual level
    private float lastY = 0f;
    private float downY = 0f;
    private float dragAccum = 0f;
    private boolean moved = false;
    private long lastEmitMs = 0L;

    private OnVolumeStepListener listener;

    public VerticalVolumeSlider(Context context) {
        super(context);
        this.cornerRadius = dp(26f);
        this.stepPx = dp(14f);
        this.tapSlopPx = dp(8f);

        trackPaint.setColor(Color.parseColor("#0E1525"));
        trackPaint.setStyle(Paint.Style.FILL);

        strokePaint.setColor(Color.parseColor("#2B3A55"));
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(dp(1.2f));

        fillPaint.setStyle(Paint.Style.FILL);

        iconPaint.setStyle(Paint.Style.FILL_AND_STROKE);
        iconPaint.setStrokeWidth(dp(1.5f));
        iconPaint.setStrokeCap(Paint.Cap.ROUND);
        iconPaint.setStrokeJoin(Paint.Join.ROUND);

        setClickable(true);
    }

    public void setOnVolumeStepListener(OnVolumeStepListener listener) {
        this.listener = listener;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float pad = dp(1f);
        pillRect.set(pad, pad, w - pad, h - pad);
        clipPath.reset();
        clipPath.addRoundRect(pillRect, cornerRadius, cornerRadius, Path.Direction.CW);

        fillPaint.setShader(new LinearGradient(
                0, h, 0, 0,
                Color.parseColor("#38BDF8"),
                Color.parseColor("#F8FAFC"),
                Shader.TileMode.CLAMP
        ));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        // Track background
        canvas.drawRoundRect(pillRect, cornerRadius, cornerRadius, trackPaint);

        // Filled bar clipped to rounded pill
        canvas.save();
        canvas.clipPath(clipPath);
        float fillHeight = (level / 100f) * h;
        float top = h - fillHeight;
        canvas.drawRect(0, top, w, h, fillPaint);

        // Subtle highlight line at top of fill
        Paint capLine = new Paint(Paint.ANTI_ALIAS_FLAG);
        capLine.setColor(Color.argb(90, 255, 255, 255));
        capLine.setStrokeWidth(dp(2f));
        if (level > 4f && level < 98f) {
            canvas.drawLine(dp(12f), top + dp(1f), w - dp(12f), top + dp(1f), capLine);
        }

        // Speaker icon near the bottom
        boolean overFill = fillHeight > dp(34f);
        int iconColor = overFill ? Color.parseColor("#0B0F17") : Color.parseColor("#E2E8F0");
        drawSpeakerIcon(canvas, w / 2f, h - dp(24f), iconColor);

        canvas.restore();

        // Subtle outer border
        canvas.drawRoundRect(pillRect, cornerRadius, cornerRadius, strokePaint);
    }

    private void drawSpeakerIcon(Canvas canvas, float cx, float cy, int color) {
        iconPaint.setColor(color);
        float s = dp(1f);

        speakerPath.reset();
        // Speaker body + cone
        speakerPath.moveTo(cx - 8f * s, cy - 3.5f * s);
        speakerPath.lineTo(cx - 4.5f * s, cy - 3.5f * s);
        speakerPath.lineTo(cx - 0.5f * s, cy - 7.5f * s);
        speakerPath.lineTo(cx - 0.5f * s, cy + 7.5f * s);
        speakerPath.lineTo(cx - 4.5f * s, cy + 3.5f * s);
        speakerPath.lineTo(cx - 8f * s, cy + 3.5f * s);
        speakerPath.close();
        iconPaint.setStyle(Paint.Style.FILL);
        canvas.drawPath(speakerPath, iconPaint);

        // Sound waves
        iconPaint.setStyle(Paint.Style.STROKE);
        RectF wave1 = new RectF(cx - 2f * s, cy - 4.5f * s, cx + 4.5f * s, cy + 4.5f * s);
        canvas.drawArc(wave1, -48f, 96f, false, iconPaint);

        if (level > 35f) {
            RectF wave2 = new RectF(cx - 1.5f * s, cy - 7.5f * s, cx + 8f * s, cy + 7.5f * s);
            canvas.drawArc(wave2, -48f, 96f, false, iconPaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        float y = event.getY();

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                downY = y;
                lastY = y;
                dragAccum = 0f;
                moved = false;
                return true;

            case MotionEvent.ACTION_MOVE: {
                float dy = lastY - y; // upward drag is positive
                lastY = y;

                if (Math.abs(y - downY) > tapSlopPx) {
                    moved = true;
                }

                // Smooth visual fill update proportional to pill height
                float h = Math.max(1f, getHeight());
                level = clamp(level + (dy / h) * 100f, 0f, 100f);
                invalidate();

                dragAccum += dy;
                long now = android.os.SystemClock.uptimeMillis();
                if (Math.abs(dragAccum) >= stepPx && (now - lastEmitMs) >= 70L) {
                    int delta = dragAccum > 0 ? 1 : -1;
                    dragAccum -= delta * stepPx;
                    // Avoid runaway queued backlog on very fast flicks
                    if (Math.abs(dragAccum) > stepPx * 2f) {
                        dragAccum = 0f;
                    }
                    lastEmitMs = now;
                    if (listener != null) {
                        listener.onStep(delta);
                    }
                }
                return true;
            }

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                if (!moved && action == MotionEvent.ACTION_UP) {
                    int delta = y < (getHeight() / 2f) ? 1 : -1;
                    level = clamp(level + delta * 6f, 0f, 100f);
                    invalidate();
                    if (listener != null) {
                        listener.onStep(delta);
                    }
                }
                performClick();
                return true;

            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private float clamp(float val, float min, float max) {
        return Math.max(min, Math.min(max, val));
    }

    private float dp(float value) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }
}
