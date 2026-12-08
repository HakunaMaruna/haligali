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
 *   <li><b>Hydra brand banner</b> with a slow neon light running around the
 *       emblem (see {@link HydraBrandView}). One custom view + one animator;
 *       no GIF/frames; pauses in background; not CPU-heavy.</li>
 *   <li>Two buttons: <b>Вход</b> + <b>Регистрация</b>.</li>
 *   <li>Runtime dark theme toggle, named <b>Noir</b>.</li>
 * </ul>
 */
public class HomeActivity extends AppCompatActivity {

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
    }
}
