package com.haligali.messenger.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.provider.Settings;
import android.util.AttributeSet;
import android.view.View;

/** Reusable transparent full-chat scenario renderer. Never intercepts touch. */
public class ScenarioStickerView extends View {
    private static final long DURATION_MS = 5200L;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private ValueAnimator animator;
    private float renderedProgress;
    private long generation;
    private boolean scratching;

    public ScenarioStickerView(Context context) { this(context, null); }
    public ScenarioStickerView(Context context, AttributeSet attrs) { this(context, attrs, 0); }
    public ScenarioStickerView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setContentDescription("🐱 Анимированный стикер");
    }

    /** Plays a supported scenario once. Repeated ids are filtered by the caller. */
    public void play(String scenarioId) {
        if (!ScenarioSticker.CAT_SCENARIO_ID.equals(scenarioId)) return;
        cancel();
        final long token = ++generation;
        setVisibility(VISIBLE);
        renderedProgress = 0f;
        invalidate();

        boolean reduceMotion;
        try {
            reduceMotion = Settings.Global.getFloat(getContext().getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (Throwable ignored) { reduceMotion = false; }

        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(reduceMotion ? 700L : DURATION_MS);
        if (reduceMotion) {
            animator.addUpdateListener(a -> {
                renderedProgress = ScenarioStickerTimeline.CROSS_END + 0.1f;
                invalidate();
            });
        } else {
            animator.addUpdateListener(a -> {
                renderedProgress = (float) a.getAnimatedValue();
                invalidate();
            });
        }
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) { finish(token); }
            @Override public void onAnimationCancel(android.animation.Animator a) { }
        });
        animator.start();
    }

    /** Convenience entry point used by future renderers. */
    public void play(ScenarioSticker sticker) {
        ScenarioStickerRegistry.Scenario scenario = ScenarioStickerRegistry.scenarioFor(sticker);
        if (scenario == null) { showFallback(); return; }
        playScenario(scenario.id);
    }

    private void playScenario(String scenarioId) { play(scenarioId); }

    /** Unknown scenario fallback: retain ordinary fallback text; no raw payload rendering. */
    public void showFallback() { cancel(); setVisibility(GONE); }

    public void cancel() {
        generation++;
        if (animator != null) {
            try { animator.cancel(); } catch (Throwable ignored) {}
            animator = null;
        }
        renderedProgress = 0f;
        scratching = false;
        setVisibility(GONE);
    }

    private void finish(long token) {
        if (token != generation) return;
        animator = null;
        renderedProgress = 0f;
        scratching = false;
        setVisibility(GONE);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (getVisibility() != VISIBLE) return;
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) return;

        float p = renderedProgress;
        PhaseFrame frame = PhaseFrame.at(p, width, height, dp(72));
        scratching = ScenarioStickerTimeline.phaseAt(p) == ScenarioStickerTimeline.Phase.SCRATCH;
        drawCat(canvas, frame.x, frame.y, frame.size, frame.legPhase, frame.pawReach, p);
    }

    private void drawCat(Canvas c, float x, float y, float size, float walk, float pawReach, float progress) {
        float s = size;
        float bodyTop = y + s * 0.38f;
        float headCx = x + s * 0.32f;
        float headCy = y + s * 0.30f;
        float headR = s * 0.23f;

        Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        shadow.setColor(0x22000000);
        c.drawOval(new RectF(x + s * .10f, y + s * .91f, x + s * .78f, y + s * .98f), shadow);

        paint.setColor(0xFFF8F3E8); // warm cream, transparent everywhere else
        paint.setStyle(Paint.Style.FILL);

        // Tail, body, head, ears.
        paint.setStrokeWidth(s * .10f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(0xFFE7DCC8);
        paint.setStyle(Paint.Style.STROKE);
        path.reset();
        path.moveTo(x + s * .78f, bodyTop + s * .34f);
        path.cubicTo(x + s * .96f, bodyTop + s * .28f, x + s * .96f + (float) Math.sin(progress * 30) * s * .03f,
                bodyTop + s * .08f, x + s * .88f, bodyTop - s * .02f);
        c.drawPath(path, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFF8F3E8);
        c.drawRoundRect(new RectF(x + s * .12f, bodyTop, x + s * .80f, bodyTop + s * .46f), s * .20f, s * .20f, paint);
        c.drawCircle(headCx, headCy, headR, paint);
        drawTriangle(c, headCx - headR * .80f, headCy - headR * .55f, headCx - headR * .48f, headCy - headR * 1.22f,
                headCx - headR * .12f, headCy - headR * .68f, paint);
        drawTriangle(c, headCx + headR * .12f, headCy - headR * .68f, headCx + headR * .48f, headCy - headR * 1.22f,
                headCx + headR * .80f, headCy - headR * .55f, paint);
        paint.setColor(0xFFE3C8A8);
        drawTriangle(c, headCx - headR * .68f, headCy - headR * .62f, headCx - headR * .46f, headCy - headR * .94f,
                headCx - headR * .25f, headCy - headR * .66f, paint);
        paint.setColor(0xFFF8F3E8);

        // Legs. Small alternating steps while crossing; settled during scratching.
        boolean scratch = ScenarioStickerTimeline.phaseAt(progress) == ScenarioStickerTimeline.Phase.SCRATCH;
        for (int i = 0; i < 4; i++) {
            float lx = x + s * (i < 2 ? .22f : .62f) + (i % 2 == 0 ? 0 : s * .09f);
            float lift = scratch ? 0f : Math.max(0f, (float) Math.sin(walk + i * Math.PI / 2)) * s * .035f;
            c.drawRoundRect(new RectF(lx, bodyTop + s * .32f - lift, lx + s * .09f, y + s * .91f - lift * .3f),
                    s * .04f, s * .04f, paint);
        }

        // Face.
        paint.setColor(0xFF4B3B35);
        float eyeY = headCy - headR * .08f;
        c.drawCircle(headCx - headR * .38f, eyeY, s * .018f, paint);
        c.drawCircle(headCx + headR * .38f, eyeY, s * .018f, paint);
        paint.setColor(0xFFE7A7A8);
        drawTriangle(c, headCx - s * .025f, headCy + headR * .22f, headCx + s * .025f, headCy + headR * .22f,
                headCx, headCy + headR * .34f, paint);
        paint.setColor(0xFF4B3B35);
        paint.setStrokeWidth(s * .012f);
        paint.setStyle(Paint.Style.STROKE);
        c.drawLine(headCx - s * .03f, headCy + headR * .38f, headCx, headCy + headR * .31f, paint);
        c.drawLine(headCx, headCy + headR * .31f, headCx + s * .03f, headCy + headR * .38f, paint);
        // Whiskers.
        float wx = headCx + headR * .12f;
        float wy = headCy + headR * .30f;
        c.drawLine(wx, wy, wx + s * .18f, wy - s * .04f, paint);
        c.drawLine(wx, wy, wx + s * .17f, wy + s * .04f, paint);

        // Right forepaw reaches the right inside edge, then scratches in short strokes.
        if (pawReach > 0f) {
            float pawStartX = x + s * .72f;
            float pawY = bodyTop + s * .25f;
            float insideRight = getWidth() - dp(12) - pawStartX;
            float pawX = pawStartX + pawReach * Math.max(0f, insideRight - s * .12f);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(s * .07f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(0xFFF8F3E8);
            c.drawLine(x + s * .68f, pawY, pawX, pawY + (float) Math.sin(progress * 80) * s * .025f, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFF8F3E8);
            c.drawCircle(pawX, pawY + (float) Math.sin(progress * 80) * s * .025f, s * .04f, paint);
            // Scratch traces on the inside edge (drawn above chat, still touch-through).
            paint.setColor(0x66FFFFFF);
            paint.setStrokeWidth(s * .012f);
            float scratchX = getWidth() - dp(7);
            float scratchY = pawY;
            float offset = ((float) Math.sin(progress * 80) * s * .025f);
            c.drawLine(scratchX, scratchY - s * .07f + offset, scratchX, scratchY - s * .02f + offset, paint);
            c.drawLine(scratchX, scratchY + s * .02f + offset, scratchX, scratchY + s * .07f + offset, paint);
        }
    }

    private void drawTriangle(Canvas c, float x1, float y1, float x2, float y2, float x3, float y3, Paint p) {
        path.reset();
        path.moveTo(x1, y1); path.lineTo(x2, y2); path.lineTo(x3, y3); path.close();
        c.drawPath(path, p);
    }

    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density); }

    private static final class PhaseFrame {
        float x, y, size, legPhase, pawReach;

        static PhaseFrame at(float progress, int width, int height, int sizePx) {
            PhaseFrame f = new PhaseFrame();
            f.size = Math.min(sizePx, Math.max(32f, Math.min(width, height) * .18f));
            f.x = ScenarioStickerTimeline.catX(progress, width, f.size);
            f.y = Math.max(8f, height * .58f - f.size * .5f);
            // Keep scratching paw target inside safe horizontal insets.
            if (ScenarioStickerTimeline.phaseAt(progress) == ScenarioStickerTimeline.Phase.SCRATCH) {
                f.x = Math.max(4f, Math.min(width - f.size - 12f, f.x));
                f.x = Math.min(f.x, width - f.size - 12f);
            }
            f.legPhase = progress * 46f;
            f.pawReach = ScenarioStickerTimeline.pawReach(progress);
            return f;
        }
    }
}
