package com.haligali.messenger.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/** A small gradient heart used as the "liked" marker under a message. */
public class HeartView extends View {
    private final Path heart = new Path();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public HeartView(Context c) { this(c, null); }

    public HeartView(Context c, AttributeSet attrs) {
        super(c, attrs);
        buildPath();
    }

    private void buildPath() {
        heart.reset();
        heart.moveTo(0.5f, 0.94f);
        heart.cubicTo(-0.18f, 0.56f, 0.06f, 0.02f, 0.5f, 0.28f);
        heart.cubicTo(0.94f, 0.02f, 1.18f, 0.56f, 0.5f, 0.94f);
        heart.close();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        if (w > 0 && h > 0) {
            paint.setShader(new LinearGradient(0, 0, w, h,
                    0xFFFF8FBF, 0xFFFF2D64, Shader.TileMode.CLAMP));
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;
        int save = canvas.save();
        canvas.scale(w, h);
        canvas.drawPath(heart, paint);
        canvas.restoreToCount(save);
    }
}
