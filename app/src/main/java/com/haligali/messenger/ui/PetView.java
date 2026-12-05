package com.haligali.messenger.ui;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import com.haligali.messenger.pet.PetBus;
import com.haligali.messenger.pet.PetConfig;
import com.haligali.messenger.pet.PetNotifier;
import com.haligali.messenger.pet.PetRules;
import com.haligali.messenger.pet.PetState;
import com.haligali.messenger.pet.PetStore;

import java.util.Calendar;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * A tiny companion drawn as vector shapes and anchored as the LAST child of islandRoot.
 * It lives entirely above the island bar, so menu touch zones and badges are untouched.
 */
public final class PetView extends View implements PetBus.Listener {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private Activity activity;
    private PetState state;
    private PetRules.Status status = PetRules.Status.FED;
    private boolean registered;
    private String reaction = "";
    private long reactionUntil;
    private float wiggle;
    private float lift;
    private ObjectAnimator animator;

    private final Runnable idle = new Runnable() {
        @Override public void run() {
            if (!isAttachedToWindow() || getVisibility() != VISIBLE) return;
            if (status == PetRules.Status.SLEEPING) { postDelayed(this, 6000); return; }
            playAnim(1f, 3f, 1400);
            postDelayed(this, 4800);
        }
    };

    public PetView(Context c, AttributeSet a) { super(c, a); init(); }
    public PetView(Context c, AttributeSet a, int def) { super(c, a, def); init(); }

    private void init() {
        setFocusable(true);
        setClickable(true);
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(2.4f);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        paint.setTextAlign(Paint.Align.CENTER);
        setOnClickListener(v -> {
            if (activity != null && PetStore.isEnabled(getContext())) PetCardDialog.show(activity);
        });
    }

    /** Called from BottomIsland.attach — no changes to the island menu code are needed. */
    public void bind(Activity a) {
        activity = a;
        if (!PetStore.featureOn() || !PetStore.isEnabled(getContext())) {
            setVisibility(GONE);
            unregister();
            return;
        }
        setVisibility(VISIBLE);
        if (!registered) { PetBus.register(this); registered = true; }
        refresh();
        ui.removeCallbacks(idle);
        ui.postDelayed(idle, 1200);
    }

    public void unbind() {
        unregister();
        activity = null;
        ui.removeCallbacks(idle);
        cancelAnim();
    }

    private void unregister() {
        if (registered) { PetBus.unregister(this); registered = false; }
    }

    @Override protected void onDetachedFromWindow() {
        unregister();
        ui.removeCallbacks(idle);
        cancelAnim();
        super.onDetachedFromWindow();
    }

    @Override public void onSettingsChanged() { ui.post(this::refresh); }

    @Override public void onReaction(PetBus.Reaction r) {
        ui.post(() -> {
            switch (r) {
                case INCOMING: react("❤"); break;
                case OUTGOING: react("👋"); break;
                case DND: refresh(); react("💤"); break;
                case CARE: refresh(); react("✨"); break;
            }
        });
    }

    private void react(String emoji) {
        reaction = emoji;
        reactionUntil = System.currentTimeMillis() + PetConfig.REACTION_MS;
        state = PetStore.load(getContext());
        PetRules.onIncoming(state); // tiny mood bonus, no chat content
        PetStore.save(getContext(), state);
        refresh();
        playAnim(5f, -5f, 700);
        ui.postDelayed(this::clearReaction, PetConfig.REACTION_MS);
    }

    private void clearReaction() {
        reaction = "";
        reactionUntil = 0;
        refresh();
    }

    private void refresh() {
        if (!PetStore.featureOn() || !PetStore.isEnabled(getContext())) { setVisibility(GONE); return; }
        setVisibility(VISIBLE);
        state = PetStore.load(getContext());
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        status = PetRules.status(state, System.currentTimeMillis(), hour, PetNotifier.dnd(getContext()));
        setContentDescription(contentText());
        invalidate();
    }

    private String contentText() {
        if (state == null) return getContext().getString(com.haligali.messenger.R.string.pet_a11y_none);
        boolean ru = Locale.getDefault().getLanguage().startsWith("ru");
        String kind = state.kind.displayName(ru);
        String st = statusName(ru);
        return getContext().getString(com.haligali.messenger.R.string.pet_a11y_state,
                state.name, kind, st, state.hunger, state.mood, state.energy);
    }

    private String statusName(boolean ru) {
        switch (status) {
            case HAPPY: return ru ? "счастлив" : "happy";
            case HUNGRY: return ru ? "голодный" : "hungry";
            case SAD: return ru ? "грустный" : "sad";
            case SLEEPING: return ru ? "спит" : "sleeping";
            default: return ru ? "сытый" : "content";
        }
    }

    private boolean motionAllowed() { return ValueAnimator.areAnimatorsEnabled(); }

    private void playAnim(float to, float back, int duration) {
        cancelAnim();
        if (!motionAllowed()) return;
        animator = ObjectAnimator.ofFloat(this, "wiggle", 0f, to, back, 0f);
        animator.setDuration(duration);
        animator.start();
    }

    private void cancelAnim() { if (animator != null) { animator.cancel(); animator = null; } }

    public void setWiggle(float v) { wiggle = v; invalidate(); }
    public void setLift(float v) { lift = v; invalidate(); }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (state == null) return;
        float scale = Math.min(getWidth(), getHeight()) / 40f;
        c.save();
        c.translate(getWidth() / 2f, getHeight() - 14f + lift * scale);
        c.scale(scale, scale);
        c.rotate(wiggle);
        drawPet(c);
        c.restore();
        drawBubble(c, scale);
    }

    private void drawPet(Canvas c) {
        switch (state.kind) {
            case SPARK: drawDragon(c); break;
            case PUFFY: drawPuffy(c); break;
            default: drawCat(c); break;
        }
        drawFace(c);
        drawAccessory(c);
    }

    // --- characters: flat vector shapes, distinct silhouettes -------------------------------

    private void drawCat(Canvas c) {
        fill(c, 0xFF3DD6C4);
        path.reset();
        path.moveTo(-14, -6); path.lineTo(-11, -14); path.lineTo(-5, -8); path.close(); c.drawPath(path, paint);
        path.reset();
        path.moveTo(14, -6); path.lineTo(11, -14); path.lineTo(5, -8); path.close(); c.drawPath(path, paint);
        rect.set(-14, -10, 14, 14);
        c.drawRoundRect(rect, 11, 11, paint);
        fill(c, 0xFFFF9AC7);
        c.drawCircle(-8, 6, 3, paint);
        c.drawCircle(8, 6, 3, paint);
    }

    private void drawDragon(Canvas c) {
        fill(c, 0xFFFF9A3C);
        path.reset();
        path.moveTo(-9, -10); path.lineTo(-13, -19); path.lineTo(-3, -12); path.close(); c.drawPath(path, paint);
        path.reset();
        path.moveTo(9, -10); path.lineTo(13, -19); path.lineTo(3, -12); path.close(); c.drawPath(path, paint);
        fill(c, 0xFFFF5540);
        rect.set(-13, -10, 13, 14);
        c.drawRoundRect(rect, 10, 10, paint);
        fill(c, 0xFFFFD05A);
        path.reset();
        path.moveTo(-13, 0); path.lineTo(-19, -6); path.lineTo(-16, 6); path.close(); c.drawPath(path, paint);
        path.reset();
        path.moveTo(13, 0); path.lineTo(19, -6); path.lineTo(16, 6); path.close(); c.drawPath(path, paint);
    }

    private void drawPuffy(Canvas c) {
        fill(c, 0xFFB7F34D);
        rect.set(-11, -4, 11, 14);
        c.drawRoundRect(rect, 9, 9, paint);
        fill(c, 0xFF8B5CF6);
        c.drawArc(-15, -19, 15, 5, 180, 180, true, paint);
        fill(c, 0xFFF1E7FF);
        c.drawCircle(-7, -2, 2.2f, paint);
        c.drawCircle(2, -4, 1.7f, paint);
    }

    private void drawFace(Canvas c) {
        boolean sleeping = status == PetRules.Status.SLEEPING;
        boolean smile = status == PetRules.Status.HAPPY || status == PetRules.Status.FED;
        if (sleeping) {
            stroke.setColor(Color.rgb(30, 36, 52));
            c.drawArc(-8, -2, -1, 4, 200, 140, true, stroke);
            c.drawArc(1, -2, 8, 4, 200, 140, true, stroke);
        } else {
            fill(c, 0xFF20263A);
            c.drawCircle(-6, 0, 2.6f, paint);
            c.drawCircle(6, 0, 2.6f, paint);
            fill(c, 0xFFFFFFFF);
            c.drawCircle(-5.2f, -0.8f, 0.9f, paint);
            c.drawCircle(6.8f, -0.8f, 0.9f, paint);
        }
        stroke.setColor(Color.rgb(32, 38, 58));
        if (smile) c.drawArc(-5, 3, 5, 9, 10, 160, true, stroke);
        else if (status == PetRules.Status.SAD || status == PetRules.Status.HUNGRY)
            c.drawArc(-5, 7, 5, 9, 200, 140, true, stroke);
        else c.drawLine(-2, 7, 2, 7, stroke);
    }

    private void drawAccessory(Canvas c) {
        if (state.accessory <= 0) return;
        if (state.accessory == 1) {
            fill(c, 0xFFFF5E92);
            path.reset();
            path.moveTo(-12, -12); path.lineTo(-18, -16); path.lineTo(-17, -7); path.close(); c.drawPath(path, paint);
            path.reset();
            path.moveTo(-12, -12); path.lineTo(-7, -18); path.lineTo(-6, -8); path.close(); c.drawPath(path, paint);
            c.drawCircle(-12, -12, 2, paint);
        } else if (state.accessory == 2) {
            fill(c, 0xFFFFCF40);
            path.reset();
            path.moveTo(-10, -12); path.lineTo(-10, -19); path.lineTo(-5, -15); path.lineTo(0, -21);
            path.lineTo(5, -15); path.lineTo(10, -19); path.lineTo(10, -12); path.close(); c.drawPath(path, paint);
        } else {
            stroke.setColor(Color.rgb(255, 94, 146));
            stroke.setStrokeWidth(4f);
            c.drawLine(-11, 11, 11, 11, stroke);
            stroke.setStrokeWidth(2.4f);
        }
    }

    private void drawBubble(Canvas c, float scale) {
        String emoji = "";
        if (reactionUntil > System.currentTimeMillis() && !reaction.isEmpty()) emoji = reaction;
        else if (PetRules.needsAttention(status) && status != PetRules.Status.SAD)
            emoji = PetRules.requestEmoji(status);
        if (emoji.isEmpty()) return;
        float w = 18f * scale;
        float h = 14f * scale;
        float left = getWidth() / 2f - w / 2f + 8f * scale;
        float top = -13f * scale;
        fill(c, 0xFF20263A);
        rect.set(left, top, left + w, top + h);
        c.drawRoundRect(rect, 5 * scale, 5 * scale, paint);
        paint.setColor(Color.WHITE);
        paint.setTextSize(11f * scale);
        c.drawText(emoji, left + w / 2f, top + h * 0.78f, paint);
    }

    private void fill(Canvas ignored, int color) { paint.setStyle(Paint.Style.FILL); paint.setColor(color); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN && !motionAllowed()) invalidate();
        return super.onTouchEvent(e);
    }
}
