package com.haligali.messenger.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.haligali.messenger.R;
import com.haligali.messenger.util.WallpaperStore;

public class WallpaperSettingsActivity extends AppCompatActivity {
    public static final String EXTRA_PEER = "peer";

    private String peer;
    private ImageView previewImage;
    private FrameLayout previewFrame;
    private final ActivityResultLauncher<String> pickImage =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri == null) return;
                boolean ok = WallpaperStore.setCustom(this, peer, uri);
                Toast.makeText(this, ok ? "Обои сохранены" : "Не удалось сохранить обои", Toast.LENGTH_SHORT).show();
                refreshPreview();
            });

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_wallpaper_settings);
        peer = getIntent().getStringExtra(EXTRA_PEER);

        TextView title = findViewById(R.id.title);
        if (title != null) title.setText(peer == null ? "Обои чатов" : "Обои чата");

        View back = findViewById(R.id.back);
        if (back != null) back.setOnClickListener(v -> finish());

        previewFrame = findViewById(R.id.previewFrame);
        previewImage = findViewById(R.id.previewImage);

        GridLayout grid = findViewById(R.id.presetGrid);
        String[] labels = WallpaperStore.presetLabels();
        for (int i = 0; i < WallpaperStore.PRESET_COUNT; i++) {
            final int preset = i;
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setPadding(dp(6), dp(6), dp(6), dp(6));
            View swatch = new View(this);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(92), dp(118));
            swatch.setLayoutParams(slp);
            swatch.setBackground(WallpaperStore.presetDrawable(this, preset));
            TextView label = new TextView(this);
            label.setText(labels[i]);
            label.setTextSize(12f);
            label.setTextColor(getColor(R.color.text_secondary));
            label.setGravity(android.view.Gravity.CENTER);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(92), LinearLayout.LayoutParams.WRAP_CONTENT);
            llp.topMargin = dp(4);
            label.setLayoutParams(llp);
            tile.addView(swatch);
            tile.addView(label);
            tile.setOnClickListener(v -> {
                WallpaperStore.setPreset(this, peer, preset);
                refreshPreview();
            });
            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = GridLayout.LayoutParams.WRAP_CONTENT;
            glp.height = GridLayout.LayoutParams.WRAP_CONTENT;
            tile.setLayoutParams(glp);
            if (grid != null) grid.addView(tile);
        }

        View pick = findViewById(R.id.pickWallpaper);
        if (pick != null) pick.setOnClickListener(v -> pickImage.launch("image/*"));
        View reset = findViewById(R.id.resetWallpaper);
        if (reset != null) reset.setOnClickListener(v -> {
            WallpaperStore.reset(this, peer);
            Toast.makeText(this, "Сброшено", Toast.LENGTH_SHORT).show();
            refreshPreview();
        });

        refreshPreview();
    }

    private void refreshPreview() {
        if (previewFrame == null) return;
        WallpaperStore.apply(this, peer, previewFrame, previewImage);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
