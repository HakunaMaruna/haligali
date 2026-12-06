package com.haligali.messenger.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import java.util.Random;

/**
 * A short "hearts fly up" burst drawn over the chat. Added to the root view on
 * a double tap, it animates ~16 hearts away from the tap point and removes
 * itself when done.
 */
public class HeartBurstView extends View {
    private static final int[] COLORS = new int[]{
            0xFFFF2D64, 0xFFFF5C8A, 0xFFFF8FBF, 0xFFB44BFF, 0xFFFF4D4D, 0xFFFFA94D
    };
    private final Particle[] particles = new Particle[16];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path unitHeart = new Path();
    private final ValueAnimator animator;
    private long startMs;

    private static final class Particle {
        float sx, sy, vx, vy, size, rotate, spin;
        int color;
        boolean bubble;
    }

    public HeartBurstView(Context ctx, float cx, float cy) {
        super(ctx);
        buildPath();
        paint.setStyle(Paint.Style.FILL);
        Random rnd = new Random();
        for (int i = 0; i < particles.length; i++) {
            Particle p = new Particle();
            p.sx = cx;
            p.sy = cy;
            p.vx = (rnd.nextFloat() - 0.5f) * 420f;
            p.vy = -(rnd.nextFloat() * 520f + 260f);
            p.size = dp(ctx, 12 + rnd.nextFloat() * 18);
            p.rotate = rnd.nextFloat() * 360f;
            p.spin = (rnd.nextFloat() - 0.5f) * 320f;
            p.color = COLORS[rnd.nextInt(COLORS.length)];
            p.bubble = rnd.nextInt(6) == 0;
            particles[i] = p;
        }
        startMs = System.currentTimeMillis();
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(1100);
        animator.setInterpolator(new DecelerateInterpolator(1.4f));
        animator.addUpdateListener(a -> invalidate());
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animation a) {
                try {
                    if (getParent() instanceof android.view.ViewGroup)
                        ((android.view.ViewGroup) getParent()).removeView(HeartBurstView.this);
                } catch (Throwable ignored) {}
            }
        });
    }

    private static float dp(Context c, float v) {
        return v * c.getResources().getDisplayMetrics().density;
    }

    private void buildPath() {
        unitHeart.reset();
        unitHeart.moveTo(0.5f, 0.94f);
        unitHeart.cubicTo(-0.18f, 0.56f, 0.06f, 0.02f, 0.5f, 0.28f);
        unitHeart.cubicTo(0.94f, 0.02f, 1.18f, 0.56f, 0.5f, 0.94f);
        unitHeart.close();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        startMs = System.currentTimeMillis();
        animator.start();
    }

    @Override protected void onDetachedFromWindow() {
        try { animator.cancel(); } catch (Throwable ignored) {}
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        float t = Math.min(1f, (System.currentTimeMillis() - startMs) / 1100f);
        float eased = 1f - (float) Math.pow(1f - t, 2.2);
        for (Particle p : particles) {
            float x = p.sx + p.vx * eased;
            float y = p.sy + p.vy * eased + 240f * eased * eased;
            float alpha = Math.max(0f, 1f - t * 1.15f);
            float pop = t < 0.12f ? (t / 0.12f) : 1f;
            float scale = p.size * pop * (1f - 0.15f * t);
            if (scale <= 0f) continue;
            int save = canvas.save();
            canvas.translate(x, y);
            canvas.rotate(p.rotate + p.spin * eased);
            paint.setAlpha((int) (255 * alpha));
            if (p.bubble) {
                paint.setShader(null);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(scale * 0.18f);
                paint.setColor(p.color);
                canvas.drawCircle(0, 0, scale * 0.32f, paint);
                paint.setStyle(Paint.Style.FILL);
            } else {
                paint.setShader(new LinearGradient(-scale / 2, -scale / 2, scale / 2, scale / 2,
                        p.color, 0xFFFF8FBF, Shader.TileMode.CLAMP));
                canvas.scale(scale, scale);
                canvas.drawPath(unitHeart, paint);
            }
            canvas.restoreToCount(save);
        }
        if (t < 1f) postInvalidateOnAnimation();
    }
}
