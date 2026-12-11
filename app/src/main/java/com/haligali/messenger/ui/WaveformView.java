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
    private boolean touching = false;
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);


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
        dot.setStyle(Paint.Style.FILL);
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
                waveAnimator.setDuration(2800L);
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

    private boolean playerMode = false;

    /** Message-player look (drawn mockup): dot-matrix envelope wave +
     *  progress slider, no capsule bars. Only message bubbles set this;
     *  the recording preview keeps the bar look. */
    public void setPlayerMode(boolean on) {
        playerMode = on;
        invalidate();
    }

    private static float ampAt(float[] s, float fx) {
        if (s == null || s.length == 0) return 0.15f;
        if (s.length == 1) return s[0];
        float pos = Math.max(0f, Math.min(1f, fx)) * (s.length - 1);
        int i = (int) Math.floor(pos);
        if (i >= s.length - 1) return s[s.length - 1];
        float t = pos - i;
        return s[i] * (1f - t) + s[i + 1] * t;
    }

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

        if (playerMode) {
            // Player look (mockup): dot-matrix envelope wave over a thin
            // progress slider, no capsule bars. Brightness follows the
            // sample amplitude along a traveling sine; while paused
            // animPhase is frozen so the wave stands still.
            float px = inset + progress * usableW;
            float sliderY = h - dp(6);
            float dotsH = Math.max(dp(10), h - dp(14));
            float cy = dotsH / 2f;
            float spacing = dp(4.2f);
            float dotR = Math.max(dp(0.9f), spacing * 0.32f);
            for (float y = spacing * 0.5f; y < dotsH; y += spacing) {
                for (float x = inset + spacing * 0.5f; x < w - inset; x += spacing) {
                    float fx = (x - inset) / usableW;
                    float amp = Math.max(0.12f, ampAt(s, fx));
                    float curveY = cy + amp * 0.36f * dotsH
                            * (float) Math.sin(4.0 * Math.PI * fx - animPhase);
                    float sigma = dp(2.5f) + amp * dp(5f);
                    float d = y - curveY;
                    float g = (float) Math.exp(-(d * d) / (2f * sigma * sigma));
                    float edge = Math.min(fx, 1f - fx) / 0.15f;
                    if (edge > 1f) edge = 1f;
                    if (edge < 0f) edge = 0f;
                    float a = (0.20f + 0.80f * g) * (0.55f + 0.45f * edge);
                    int base = (fx <= progress) ? playedColor : unplayedColor;
                    dot.setColor((base & 0x00FFFFFF) | (Math.round(255f * a) << 24));
                    canvas.drawCircle(x, y, dotR, dot);
                }
            }
            // Thumb rides the wave at the play position.
            float ampP = Math.max(0.12f, ampAt(s, progress));
            float thumbY = cy + ampP * 0.36f * dotsH
                    * (float) Math.sin(4.0 * Math.PI * progress - animPhase);
            if (playingAnim || touching) {
                glow.setColor((playedColor & 0x00FFFFFF) | (90 << 24));
                canvas.drawCircle(px, thumbY, dp(9f), glow);
            }
            glow.setColor(0xFFFFFFFF);
            canvas.drawCircle(px, thumbY, touching ? dp(5f) : dp(3.4f), glow);
            // Thin progress slider underneath the wave.
            float trackH = dp(2.5f);
            track.setColor((unplayedColor & 0x00FFFFFF) | (110 << 24));
            canvas.drawRoundRect(inset, sliderY - trackH / 2f, w - inset,
                    sliderY + trackH / 2f, trackH / 2f, trackH / 2f, track);
            track.setColor(playedColor);
            if (px > inset + trackH) {
                canvas.drawRoundRect(inset, sliderY - trackH / 2f, px,
                        sliderY + trackH / 2f, trackH / 2f, trackH / 2f, track);
            }
            glow.setColor(0xFFFFFFFF);
            canvas.drawCircle(px, sliderY, touching ? dp(4.5f) : dp(3.5f), glow);
            return;
        }

        // Soft track pill behind the capsules.
        float pillH = Math.min(h, dp(40));
        float pillTop = (h - pillH) / 2f;
        float pillBottom = pillTop + pillH;
        track.setColor((unplayedColor & 0x00FFFFFF) | (46 << 24));
        canvas.drawRoundRect(inset, pillTop, w - inset, pillBottom, pillH / 2f, pillH / 2f, track);

        int c1 = ContextCompat.getColor(getContext(), R.color.hg_primary);
        int c2 = ContextCompat.getColor(getContext(), R.color.hg_accent);

        // Capsule bars only while paused/idle; during playback the
        // dot-matrix sine below replaces them (video look).
        if (!playingAnim) {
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
        played.setShader(new LinearGradient(inset, 0, inset + usableW, 0, c1, c2, Shader.TileMode.CLAMP));

        float frac = progress * n;
        int fullPlayed = (int) Math.floor(frac);
        float fracPart = frac - fullPlayed;
        float cx = inset + barW / 2f;
        float maxBarH = Math.max(dp(4), pillH - dp(8));
        for (int i = 0; i < n; i++) {
            float amp = Math.max(0.12f, s[i]);
            float barH = Math.max(dp(4), amp * maxBarH);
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
        }

        float px = inset + progress * usableW;

        // Dot-matrix traveling sine (video-style) while playing: the bright
        // dots ride a two-period sine whose crest travels to the right;
        // the rest of the grid stays dim and the edges fade out.
        if (playingAnim) {
            float spacing = dp(4.5f);
            float dotR = Math.max(dp(0.8f), spacing * 0.30f);
            float sigma = dp(6f);
            float twoSigmaSq = 2f * sigma * sigma;
            for (float y = spacing * 0.5f; y < h; y += spacing) {
                for (float x = inset + spacing * 0.5f; x < w - inset; x += spacing) {
                    float fx = (x - inset) / usableW;
                    float curveY = h / 2f + 0.30f * h
                            * (float) Math.sin(4.0 * Math.PI * fx - animPhase);
                    float d = y - curveY;
                    float g = (float) Math.exp(-(d * d) / twoSigmaSq);
                    float edge = Math.min(fx, 1f - fx) / 0.15f;
                    if (edge > 1f) edge = 1f;
                    if (edge < 0f) edge = 0f;
                    float a = (0.16f + 0.84f * g) * (0.25f + 0.75f * edge);
                    int base = (fx <= progress) ? playedColor : unplayedColor;
                    dot.setColor((base & 0x00FFFFFF) | (Math.round(255f * a) << 24));
                    canvas.drawCircle(x, y, dotR, dot);
                }
            }
        }

        // Playhead thumb rides the sine curve while the wave runs and
        // grows under the finger while scrubbing.
        float playY = h / 2f;
        if (playingAnim) {
            playY += 0.30f * h * (float) Math.sin(4.0 * Math.PI * progress - animPhase);
        }
        float coreR = touching ? dp(5f) : (playingAnim ? dp(4f) : dp(2.8f));
        float glowR = touching ? dp(11f) : (playingAnim ? dp(9f) : dp(7f));
        glow.setColor((c2 & 0x00FFFFFF) | ((playingAnim ? 90 : 70) << 24));
        canvas.drawCircle(px, playY, glowR, glow);
        glow.setColor(0xFFFFFFFF);
        canvas.drawCircle(px, playY, coreR, glow);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (seekListener == null) return super.onTouchEvent(e);
        int act = e.getAction();
        if (act == MotionEvent.ACTION_DOWN
                || act == MotionEvent.ACTION_MOVE
                || act == MotionEvent.ACTION_UP
                || act == MotionEvent.ACTION_CANCEL) {
            touching = act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_MOVE;
            invalidate();
            if (act != MotionEvent.ACTION_CANCEL) {
                float inset = dp(6);
                float usableW = Math.max(1f, getWidth() - 2 * inset);
                float f = (e.getX() - inset) / usableW;
                if (f < 0f) f = 0f;
                if (f > 1f) f = 1f;
                if (act == MotionEvent.ACTION_UP) seekListener.onSeek(f);
            }
            return true;
        }
        return super.onTouchEvent(e);
    }
}
