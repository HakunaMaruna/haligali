package com.haligali.messenger.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/** Simple bar waveform with progress and seek-by-tap. */
public class WaveformView extends View {
    public interface OnSeekListener { void onSeek(float fraction); }

    private float[] samples = new float[0];
    private float progress = 0f; // 0..1
    private final Paint played = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint unplayed = new Paint(Paint.ANTI_ALIAS_FLAG);
    private OnSeekListener seekListener;

    public WaveformView(Context c) { super(c); init(); }
    public WaveformView(Context c, AttributeSet a) { super(c, a); init(); }
    public WaveformView(Context c, AttributeSet a, int s) { super(c, a, s); init(); }

    private void init() {
        played.setColor(0xFFFFFFFF);
        unplayed.setColor(0x80FFFFFF);
        played.setStrokeCap(Paint.Cap.ROUND);
        unplayed.setStrokeCap(Paint.Cap.ROUND);
    }

    public void setColors(int playedColor, int unplayedColor) {
        played.setColor(playedColor);
        unplayed.setColor(unplayedColor);
        invalidate();
    }

    public void setSamples(float[] s) {
        samples = s == null ? new float[0] : s;
        invalidate();
    }

    public static float[] parse(String csv) {
        if (csv == null || csv.isEmpty()) return new float[0];
        String[] parts = csv.split(",");
        float[] out = new float[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try { out[i] = Math.max(0f, Math.min(100f, Float.parseFloat(parts[i].trim()))) / 100f; }
            catch (Throwable t) { out[i] = 0.15f; }
        }
        return out;
    }

    public void setProgress(float p) {
        progress = Math.max(0f, Math.min(1f, p));
        invalidate();
    }

    public void setOnSeekListener(OnSeekListener l) { seekListener = l; }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;
        float[] s = samples;
        if (s.length == 0) {
            s = new float[32];
            for (int i = 0; i < s.length; i++) s[i] = 0.2f + (i % 5) * 0.08f;
        }
        int n = s.length;
        float gap = dp(2);
        float barW = Math.max(dp(2), (w - gap * (n - 1)) / n);
        float radius = barW / 2f;
        played.setStrokeWidth(barW);
        unplayed.setStrokeWidth(barW);
        float cx = barW / 2f;
        int playedBars = (int) (progress * n);
        for (int i = 0; i < n; i++) {
            float amp = Math.max(0.12f, s[i]);
            float barH = Math.max(dp(4), amp * (h - dp(4)));
            float top = (h - barH) / 2f;
            float bottom = top + barH;
            Paint p = i < playedBars ? played : unplayed;
            canvas.drawLine(cx, top + radius, cx, bottom - radius, p);
            cx += barW + gap;
            if (cx > w) break;
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (seekListener == null) return super.onTouchEvent(e);
        if (e.getAction() == MotionEvent.ACTION_DOWN || e.getAction() == MotionEvent.ACTION_MOVE || e.getAction() == MotionEvent.ACTION_UP) {
            float f = e.getX() / Math.max(1f, getWidth());
            if (e.getAction() == MotionEvent.ACTION_UP) seekListener.onSeek(Math.max(0f, Math.min(1f, f)));
            return true;
        }
        return super.onTouchEvent(e);
    }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }
}
