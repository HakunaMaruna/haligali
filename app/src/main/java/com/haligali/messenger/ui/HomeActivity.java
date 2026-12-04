package com.haligali.messenger.ui;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import com.haligali.messenger.R;
import com.haligali.messenger.util.ThemePrefs;

/**
 * Home / welcome screen, short name <b>HG</b>.
 *
 * <ul>
 *   <li><b>HG logo</b> + lightweight <b>"emitting" animation</b>: shields,
 *       locks, keys, code, encryption, money, sparks pop out of the logo
 *       (see {@link EmitterView}). One custom view + one animator; no
 *       GIF/frames; pauses in background; not CPU-heavy.</li>
 *   <li>Two buttons: <b>Вход</b> + <b>Регистрация</b>.</li>
 *   <li>Runtime dark theme toggle, named <b>Noir</b>.</li>
 * </ul>
 */
public class HomeActivity extends AppCompatActivity {

    private EmitterView emitter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);

        findViewById(R.id.btnLogin).setOnClickListener(v -> startActivity(new Intent(this, LoginActivity.class)));
        findViewById(R.id.btnRegister).setOnClickListener(v -> startActivity(new Intent(this, RegisterActivity.class)));

        SwitchCompat noir = findViewById(R.id.noirSwitch);
        noir.setChecked(ThemePrefs.isNoir(this));
        noir.setOnCheckedChangeListener((buttonView, isChecked) -> {
            ThemePrefs.setNoir(this, isChecked);
            recreate();
        });

        emitter = findViewById(R.id.emitter);
        // accent + text colors honor Noir
        int accent = getColor(R.color.messenger_blue);
        int text = getColor(R.color.text_primary);
        emitter.setColors(accent, text);
        emitter.start();
    }

    @Override protected void onPause() { super.onPause(); if (emitter != null) emitter.pause(); }

    @Override protected void onResume() { super.onResume(); if (emitter != null) emitter.resume(); }

    @Override protected void onDestroy() { super.onDestroy(); if (emitter != null) { emitter.stop(); emitter = null; } }
}
