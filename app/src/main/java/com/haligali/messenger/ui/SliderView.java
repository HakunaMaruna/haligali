package com.haligali.messenger.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/** Thin seek slider for the voice player (mockup): dark track, light
 *  filled part, round white thumb. Drag updates the thumb locally;
 *  the seek listener fires on release, mirroring WaveformView. */
public class SliderView extends View {
    public interface OnSeekListener { void onSeek(float fraction); }

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float progress = 0f;
    private boolean touching = false;
    private OnSeekListener seekListener;

    public SliderView(Context ctx) { super(ctx); init(); }
    public SliderView(Context ctx, AttributeSet attrs) { super(ctx, attrs); init(); }
    public SliderView(Context ctx, AttributeSet attrs, int defStyle) { super(ctx, attrs, defStyle); init(); }

    private void init() {
        trackPaint.setStyle(Paint.Style.FILL);
        trackPaint.setColor(0xFF3A3E4D);
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(0xFFB9C8F2);
        thumbPaint.setStyle(Paint.Style.FILL);
        thumbPaint.setColor(0xFFFFFFFF);
    }

    public void setOnSeekListener(OnSeekListener l) { seekListener = l; }

    public void setProgress(float p) {
        if (p < 0f) p = 0f;
        if (p > 1f) p = 1f;
        progress = p;
        if (!touching) invalidate();
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    private float fractionAt(float x) {
        float inset = dp(4f);
        float usable = Math.max(1f, getWidth() - 2 * inset);
        float f = (x - inset) / usable;
        if (f < 0f) f = 0f;
        if (f > 1f) f = 1f;
        return f;
    }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float inset = dp(4f);
        float y = h / 2f;
        float trackH = dp(3f);
        float usable = w - 2 * inset;
        canvas.drawRoundRect(inset, y - trackH / 2f, w - inset, y + trackH / 2f,
                trackH / 2f, trackH / 2f, trackPaint);
        float px = inset + progress * usable;
        if (usable > 0 && px > inset) {
            canvas.drawRoundRect(inset, y - trackH / 2f, px, y + trackH / 2f,
                    trackH / 2f, trackH / 2f, fillPaint);
        }
        canvas.drawCircle(px, y, touching ? dp(5f) : dp(3.5f), thumbPaint);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float f = fractionAt(e.getX());
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                touching = true;
                progress = f;
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (touching) {
                    progress = f;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                touching = false;
                progress = f;
                invalidate();
                if (seekListener != null) seekListener.onSeek(f);
                return true;
            case MotionEvent.ACTION_CANCEL:
                touching = false;
                invalidate();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }
}
