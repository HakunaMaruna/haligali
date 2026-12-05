package com.haligali.messenger.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import com.haligali.messenger.R;
import com.haligali.messenger.XmppManager;
import com.haligali.messenger.pet.PetStore;
import com.haligali.messenger.util.DiagLog;
import com.haligali.messenger.util.ThemePrefs;

public class SettingsActivity extends AppCompatActivity {

    private ImageView myPhoto;
    private TextView logsInfo;
    private final ActivityResultLauncher<String> pickImage =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> { if (uri != null) onPhotoPicked(uri); });

    private final ActivityResultLauncher<String> saveLog =
            registerForActivityResult(new ActivityResultContracts.CreateDocument(), uri -> {
                if (uri == null) return;
                try (java.io.OutputStream os = getContentResolver().openOutputStream(uri)) {
                    if (os == null) throw new IllegalStateException("stream");
                    os.write(DiagLog.readTail(500000).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    os.flush();
                    Toast.makeText(this, R.string.logs_saved, Toast.LENGTH_SHORT).show();
                } catch (Throwable t) {
                    Toast.makeText(this, getString(R.string.logs_save_failed, String.valueOf(t)), Toast.LENGTH_LONG).show();
                }
            });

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

        View petRow = findViewById(R.id.petRow);
        if (PetStore.featureOn()) {
            petRow.setVisibility(View.VISIBLE);
            petRow.setOnClickListener(v -> startActivity(new Intent(this, PetSettingsActivity.class)));
        }

        logsInfo = findViewById(R.id.logsInfo);
        findViewById(R.id.logsRow).setOnClickListener(v -> showLogsDialog());

        findViewById(R.id.pickPhoto).setOnClickListener(v -> pickImage.launch("image/*"));
        findViewById(R.id.back).setOnClickListener(v -> finish());
        BottomIsland.attach(this, BottomIsland.TAB_SETTINGS);
    }

    private void showLogsDialog() {
        String[] items = new String[]{getString(R.string.logs_menu_send), getString(R.string.logs_menu_save), getString(R.string.logs_menu_clear)};
        new AlertDialog.Builder(this)
                .setTitle(R.string.settings_logs)
                .setItems(items, (d, which) -> {
                    if (which == 0) shareLogs();
                    else if (which == 1) saveLog.launch("haligali-log.txt");
                    else confirmClearLogs();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void shareLogs() {
        String body = DiagLog.readTail(150000);
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "HaliGali logs");
        send.putExtra(Intent.EXTRA_TEXT, body);
        startActivity(Intent.createChooser(send, getString(R.string.logs_menu_send)));
    }

    private void confirmClearLogs() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.logs_clear_title)
                .setPositiveButton(R.string.clear, (d, w) -> {
                    DiagLog.clear();
                    updateLogsInfo();
                    Toast.makeText(this, R.string.logs_cleared, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void updateLogsInfo() {
        if (logsInfo == null) return;
        long kb = Math.max(1L, DiagLog.size() / 1024L);
        boolean online = XmppManager.get(this).isConnected();
        logsInfo.setText(getString(R.string.logs_info, String.valueOf(kb),
                getString(online ? R.string.logs_connected : R.string.logs_disconnected)));
    }

    private void onPhotoPicked(Uri uri) {
        try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Throwable ignored) {}
        getSharedPreferences("profile", MODE_PRIVATE).edit().putString("photo_uri", uri.toString()).apply();
        loadMyPhoto();
        Toast.makeText(this, R.string.photo_saved, Toast.LENGTH_SHORT).show();
    }

    private void loadMyPhoto() {
        String uri = getSharedPreferences("profile", MODE_PRIVATE).getString("photo_uri", null);
        if (uri != null && myPhoto != null) {
            try { myPhoto.setImageURI(Uri.parse(uri)); myPhoto.setClipToOutline(true); } catch (Throwable ignored) {}
        }
    }

    @Override protected void onResume() {
        super.onResume();
        updateLogsInfo();
        BottomIsland.updateBadges(this);
    }
}
