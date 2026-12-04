package com.haligali.messenger.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import com.haligali.messenger.R;
import com.haligali.messenger.XmppManager;
import com.haligali.messenger.util.ThemePrefs;

public class SettingsActivity extends AppCompatActivity {

    private ImageView myPhoto;
    private final ActivityResultLauncher<String> pickImage =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> { if (uri != null) onPhotoPicked(uri); });

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        XmppManager x = XmppManager.get(this);
        ((TextView) findViewById(R.id.me)).setText(getString(R.string.my_jid, XmppManager.displayName(x.ownBareJid())));

        myPhoto = findViewById(R.id.myPhoto);
        loadMyPhoto();

        SwitchCompat noir = findViewById(R.id.noirSwitch);
        noir.setChecked(ThemePrefs.isNoir(this));
        noir.setOnCheckedChangeListener((b, checked) -> { ThemePrefs.setNoir(this, checked); recreate(); });

        findViewById(R.id.pickPhoto).setOnClickListener(v -> pickImage.launch("image/*"));
        findViewById(R.id.back).setOnClickListener(v -> finish());
        BottomIsland.attach(this, BottomIsland.TAB_SETTINGS);
    }

    private void onPhotoPicked(Uri uri) {
        try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Throwable ignored) {}
        getSharedPreferences("profile", MODE_PRIVATE).edit().putString("photo_uri", uri.toString()).apply();
        loadMyPhoto();
        Toast.makeText(this, "Фото профиля сохранено", Toast.LENGTH_SHORT).show();
    }

    private void loadMyPhoto() {
        String uri = getSharedPreferences("profile", MODE_PRIVATE).getString("photo_uri", null);
        if (uri != null && myPhoto != null) {
            try { myPhoto.setImageURI(Uri.parse(uri)); myPhoto.setClipToOutline(true); } catch (Throwable ignored) {}
        }
    }

    @Override protected void onResume() {
        super.onResume();
        BottomIsland.updateBadges(this);
    }
}
