package com.haligali.messenger.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Lightweight "popping out of the logo" emitter.
 *
 * <p>Shields, locks, keys, code, encryption, money, sparks … pop out of the
 * center (where the HG logo sits), scale up, drift outward, fall a little,
 * and fade — like they're being emitted by the logo. Concept name inside the
 * app: «Из лого выпадают щиты, код, шифры, деньги…».
 *
 * <p>Performance: ONE custom view + ONE {@link ValueAnimator}; no GIF/frames;
 * no allocation inside {@link #onDraw}; fixed small particle cap; no work in
 * background; {@link #pause()}/{@link #resume()}/{@link #stop()}. NOT a
 * full-screen particle storm. (Visual/CPU not profiled on a device.)
 */
public class EmitterView extends View {

    private static final String[] TOKENS = {
            "🛡", "🔒", "🔐", "🔑", "</>", "0x", "₿", "💸", "$", "🔐", "HG", "✦", "📦", "✉️"
    };
    // We keep it tasteful: weight toward security/messaging/shop.
    private static final int MAX_PARTICLES = 12;
    private static final long FRAME_MS = 16;

    private static final class Particle {
        String token;
        float x, y, vx, vy;
        float size;
        float alpha;
        float rot;
        float vrot;
        long lifeMs;
        long maxLifeMs;
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Particle> particles = new ArrayList<>(MAX_PARTICLES);
    private final Random rnd = new Random();

    private ValueAnimator animator;
    private long lastTimeNanos;
    private float centerX, centerY;
    private int accentColor = 0xFF0ABF9C;
    private int textColor = 0xFFFFFFFF;

    public EmitterView(Context context) { this(context, null); }

    public EmitterView(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextAlign(Paint.Align.CENTER);
        setWillNotDraw(false);
    }

    public void setColors(int accent, int text) { this.accentColor = accent; this.textColor = text; invalidate(); }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        centerX = w / 2f;
        centerY = h / 2f;
        if (particles.isEmpty()) {
            for (int i = 0; i < MAX_PARTICLES; i++) {
                Particle p = new Particle();
                spawn(p, true);
                p.lifeMs = (long) (rnd.nextFloat() * p.maxLifeMs); // stagger
                particles.add(p);
            }
        }
    }

    private void spawn(Particle p, boolean initial) {
        p.token = TOKENS[rnd.nextInt(TOKENS.length)];
        // start AT the center (logo) and pop outward
        p.x = centerX + (rnd.nextFloat() - 0.5f) * dp(6);
        p.y = centerY + (rnd.nextFloat() - 0.5f) * dp(6);
        float angle = rnd.nextFloat() * (float) (Math.PI * 2);
        float speed = dp(18 + rnd.nextFloat() * 26);
        p.vx = (float) Math.cos(angle) * speed;
        p.vy = (float) Math.sin(angle) * speed - dp(6); // slight upward bias
        p.size = dp(14 + rnd.nextFloat() * 10);
        p.alpha = 0f;
        p.rot = rnd.nextFloat() * 30 - 15;
        p.vrot = rnd.nextFloat() * 60 - 30;
        p.maxLifeMs = 1400 + (long) (rnd.nextFloat() * 1400);
        p.lifeMs = 0;
    }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int n = particles.size();
        for (int i = 0; i < n; i++) {
            Particle p = particles.get(i);
            float t = p.maxLifeMs > 0 ? (float) p.lifeMs / (float) p.maxLifeMs : 1f;
            // fade in quickly, fade out; pop scale up then settle
            float a = t < 0.15f ? (t / 0.15f) : (1f - ((t - 0.15f) / 0.85f));
            if (a < 0f) a = 0f;
            int base = p.token.equals("₿") || p.token.equals("$") || p.token.equals("💸") ? accentColor : textColor;
            paint.setColor(base);
            paint.setAlpha((int) (a * 235f));
            paint.setTextSize(p.size * (0.6f + 0.4f * Math.min(1f, t * 4f)));
            canvas.save();
            canvas.translate(p.x, p.y);
            canvas.rotate(p.rot);
            canvas.drawText(p.token, 0f, 0f, paint);
            canvas.restore();
        }
    }

    /** Start emission. */
    public void start() {
        if (animator != null) { animator.cancel(); animator = null; }
        lastTimeNanos = 0;
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(FRAME_MS);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.addUpdateListener(animation -> {
            long now = System.nanoTime();
            float dt = lastTimeNanos == 0 ? FRAME_MS / 1000f : (now - lastTimeNanos) / 1_000_000_000f;
            lastTimeNanos = now;
            if (dt > 0.05f) dt = 0.05f;
            update(dt);
            invalidate();
        });
        animator.start();
    }

    private void update(float dt) {
        float ms = dt * 1000f;
        int n = particles.size();
        for (int i = 0; i < n; i++) {
            Particle p = particles.get(i);
            p.lifeMs += (long) ms;
            float sec = ms / 1000f;
            p.x += p.vx * sec;
            p.y += p.vy * sec;
            p.vy += dp(40) * sec; // gentle "falling" gravity
            p.rot += p.vrot * sec;
            if (p.lifeMs >= p.maxLifeMs) spawn(p, false);
        }
    }

    public void pause() { if (animator != null) animator.pause(); }

    public void resume() { if (animator != null) { lastTimeNanos = 0; animator.resume(); } }

    public void stop() {
        if (animator != null) { animator.cancel(); animator = null; }
        particles.clear();
    }
}
