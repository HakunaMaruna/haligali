package com.haligali.messenger.ui;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.ImageView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import com.haligali.messenger.R;
import com.haligali.messenger.util.ThemePrefs;

/**
 * Home / welcome screen.
 *
 * <ul>
 *   <li>Lightweight animation (single-view property animators, no frames/video/
 *       GIF, no continuous CPU work beyond a slow rotate + pulse on one small
 *       logo + alpha on one halo) — does not "load the phone".</li>
 *   <li>Two buttons: <b>Вход</b> and <b>Регистрация</b>.</li>
 *   <li>Runtime dark theme toggle, named <b>Noir</b>.</li>
 * </ul>
 */
public class HomeActivity extends AppCompatActivity {

    private AnimatorSet animation;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);

        findViewById(R.id.btnLogin).setOnClickListener(v -> startActivity(new Intent(this, LoginActivity.class)));
        findViewById(R.id.btnRegister).setOnClickListener(v -> startActivity(new Intent(this, RegisterActivity.class)));

        SwitchCompat noir = findViewById(R.id.noirSwitch);
        noir.setChecked(ThemePrefs.isNoir(this));
        noir.setOnCheckedChangeListener((buttonView, isChecked) -> {
            ThemePrefs.setNoir(this, isChecked); // "Noir"
            recreate(); // re-apply theme
        });

        startLightweightAnimation();
    }

    private void startLightweightAnimation() {
        ImageView logo = findViewById(R.id.logo);
        View halo = findViewById(R.id.halo);

        ObjectAnimator rotate = ObjectAnimator.ofFloat(logo, "rotation", 0f, 360f);
        rotate.setDuration(9000);
        rotate.setRepeatCount(ValueAnimator.INFINITE);
        rotate.setInterpolator(new LinearInterpolator());

        ObjectAnimator pulseX = ObjectAnimator.ofFloat(logo, "scaleX", 1f, 1.06f, 1f);
        ObjectAnimator pulseY = ObjectAnimator.ofFloat(logo, "scaleY", 1f, 1.06f, 1f);
        pulseX.setDuration(1800); pulseY.setDuration(1800);
        pulseX.setRepeatCount(ValueAnimator.INFINITE); pulseY.setRepeatCount(ValueAnimator.INFINITE);

        ObjectAnimator haloAlpha = ObjectAnimator.ofFloat(halo, "alpha", 0.18f, 0.45f, 0.18f);
        haloAlpha.setDuration(1800);
        haloAlpha.setRepeatCount(ValueAnimator.INFINITE);

        ObjectAnimator haloScaleX = ObjectAnimator.ofFloat(halo, "scaleX", 1f, 1.18f, 1f);
        ObjectAnimator haloScaleY = ObjectAnimator.ofFloat(halo, "scaleY", 1f, 1.18f, 1f);
        haloScaleX.setDuration(1800); haloScaleY.setDuration(1800);
        haloScaleX.setRepeatCount(ValueAnimator.INFINITE); haloScaleY.setRepeatCount(ValueAnimator.INFINITE);

        animation = new AnimatorSet();
        animation.playTogether(rotate, pulseX, pulseY, haloAlpha, haloScaleX, haloScaleY);
        animation.start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (animation != null) animation.pause(); // don't burn CPU in background
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (animation != null) animation.resume();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (animation != null) { animation.cancel(); animation = null; }
    }
}
