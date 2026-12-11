package com.haligali.messenger.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.core.content.ContextCompat;

import com.haligali.messenger.R;

public class WaveformView extends View {

    public interface OnSeekListener { void onSeek(float fraction); }

    private float[] samples = new float[0];
    private float progress = 0f;
    private final Paint played = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint unplayed = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int playedColor = 0xFFFFFFFF;
    private int unplayedColor = 0x80FFFFFF;
    private OnSeekListener seekListener;
    private boolean playingAnim = false;
    private float animPhase = 0f;
    private ValueAnimator waveAnimator;


    public WaveformView(Context c) { super(c); init(); }
    public WaveformView(Context c, AttributeSet a) { super(c, a); init(); }
    public WaveformView(Context c, AttributeSet a, int d) { super(c, a, d); init(); }

    private void init() {
        played.setColor(playedColor);
        unplayed.setColor(unplayedColor);
        played.setStrokeCap(Paint.Cap.ROUND);
        unplayed.setStrokeCap(Paint.Cap.ROUND);
        track.setStyle(Paint.Style.FILL);
        glow.setStyle(Paint.Style.FILL);
    }

    public void setColors(int playedColor, int unplayedColor) {
        this.playedColor = playedColor;
        this.unplayedColor = unplayedColor;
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
            try {
                float v = Float.parseFloat(parts[i].trim());
                if (v < 0f) v = 0f;
                if (v > 100f) v = 100f;
                out[i] = v / 100f;
            } catch (Throwable t) { out[i] = 0.15f; }
        }
        return out;
    }

    public void setProgress(float p) {
        if (p < 0f) p = 0f;
        if (p > 1f) p = 1f;
        progress = p;
        invalidate();
    }

    /** Traveling-wave animation of the bars while a voice message plays.
     *  Static again as soon as playback stops/pauses (user requirement). */
    public void setPlayingAnim(boolean on) {
        if (on == playingAnim) return;
        playingAnim = on;
        if (on) {
            if (waveAnimator == null) {
                waveAnimator = ValueAnimator.ofFloat(0f, 1f);
                waveAnimator.setDuration(1400L);
                waveAnimator.setRepeatCount(ValueAnimator.INFINITE);
                waveAnimator.setRepeatMode(ValueAnimator.RESTART);
                waveAnimator.addUpdateListener(a -> {
                    animPhase = (float) a.getAnimatedValue() * (float) (2.0 * Math.PI);
                    invalidate();
                });
            }
            if (!waveAnimator.isStarted()) waveAnimator.start();
        } else {
            if (waveAnimator != null) waveAnimator.cancel();
            invalidate();
        }
    }

    @Override protected void onDetachedFromWindow() {
        playingAnim = false;
        if (waveAnimator != null) waveAnimator.cancel();
        super.onDetachedFromWindow();
    }

    public void setOnSeekListener(OnSeekListener l) { seekListener = l; }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float inset = dp(6);
        float usableW = w - 2 * inset;
        if (usableW <= 0) return;

        float[] s = samples;
        if (s == null || s.length == 0) {
            s = new float[32];
            for (int i = 0; i < s.length; i++) s[i] = 0.2f + (i % 5) * 0.08f;
        }
        int n = s.length;

        // Soft track pill behind the capsules.
        float pillH = Math.min(h, dp(22));
        float pillTop = (h - pillH) / 2f;
        float pillBottom = pillTop + pillH;
        track.setColor((unplayedColor & 0x00FFFFFF) | (46 << 24));
        canvas.drawRoundRect(inset, pillTop, w - inset, pillBottom, pillH / 2f, pillH / 2f, track);

        // Thick capsules fitted into the usable width.
        float barW = dp(3.5f);
        float gap = dp(2);
        if (n > 1) {
            gap = (usableW - n * barW) / (n - 1);
            if (gap < dp(1.5f)) {
                gap = dp(1.5f);
                barW = Math.max(dp(2), (usableW - gap * (n - 1)) / n);
            }
        }
        float radius = barW / 2f;
        played.setStrokeWidth(barW);
        unplayed.setStrokeWidth(barW);

        int c1 = ContextCompat.getColor(getContext(), R.color.hg_primary);
        int c2 = ContextCompat.getColor(getContext(), R.color.hg_accent);
        played.setShader(new LinearGradient(inset, 0, inset + usableW, 0, c1, c2, Shader.TileMode.CLAMP));

        float frac = progress * n;
        int fullPlayed = (int) Math.floor(frac);
        float fracPart = frac - fullPlayed;
        float cx = inset + barW / 2f;
        float maxBarH = Math.max(dp(4), pillH - dp(8));
        for (int i = 0; i < n; i++) {
            float amp = Math.max(0.12f, s[i]);
            float barH = Math.max(dp(4), amp * maxBarH);
            if (playingAnim) {
                float wave = 0.5f + 0.5f * (float) Math.sin(animPhase - i * 0.5f);
                barH = Math.max(dp(4), barH * (0.72f + 0.28f * wave));
            }
            float top = (h - barH) / 2f;
            float bottom = top + barH;
            Paint p;
            if (i < fullPlayed) {
                p = played; played.setAlpha(255);
            } else if (i == fullPlayed && fracPart > 0f && progress < 1f) {
                p = played; played.setAlpha(Math.max(20, Math.round(255 * fracPart)));
            } else {
                p = unplayed; played.setAlpha(255);
            }
            canvas.drawLine(cx, top + radius, cx, bottom - radius, p);
            cx += barW + gap;
            if (cx > inset + usableW) break;
        }
        played.setAlpha(255);
        played.setShader(null);

        // Glowing playhead.
        float px = inset + progress * usableW;
        glow.setColor((c2 & 0x00FFFFFF) | (70 << 24));
        canvas.drawCircle(px, h / 2f, dp(7), glow);
        glow.setColor(0xFFFFFFFF);
        canvas.drawCircle(px, h / 2f, dp(2.8f), glow);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (seekListener == null) return super.onTouchEvent(e);
        if (e.getAction() == MotionEvent.ACTION_DOWN
                || e.getAction() == MotionEvent.ACTION_MOVE
                || e.getAction() == MotionEvent.ACTION_UP) {
            float inset = dp(6);
            float usableW = Math.max(1f, getWidth() - 2 * inset);
            float f = (e.getX() - inset) / usableW;
            if (f < 0f) f = 0f;
            if (f > 1f) f = 1f;
            if (e.getAction() == MotionEvent.ACTION_UP) seekListener.onSeek(f);
            return true;
        }
        return super.onTouchEvent(e);
    }
}
