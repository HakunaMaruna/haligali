package com.haligali.messenger.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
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
                    Toast.makeText(this, "Логи сохранены", Toast.LENGTH_SHORT).show();
                } catch (Throwable t) {
                    Toast.makeText(this, "Не удалось сохранить: " + t, Toast.LENGTH_LONG).show();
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

        logsInfo = findViewById(R.id.logsInfo);
        findViewById(R.id.logsRow).setOnClickListener(v -> showLogsDialog());

        findViewById(R.id.pickPhoto).setOnClickListener(v -> pickImage.launch("image/*"));
        findViewById(R.id.back).setOnClickListener(v -> finish());
        BottomIsland.attach(this, BottomIsland.TAB_SETTINGS);
    }

    private void showLogsDialog() {
        String[] items = new String[]{"Отправить логи", "Сохранить в файл", "Очистить логи"};
        new AlertDialog.Builder(this)
                .setTitle("Логи приложения")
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
        startActivity(Intent.createChooser(send, "Отправить логи"));
    }

    private void confirmClearLogs() {
        new AlertDialog.Builder(this)
                .setTitle("Очистить логи?")
                .setPositiveButton("Очистить", (d, w) -> {
                    DiagLog.clear();
                    updateLogsInfo();
                    Toast.makeText(this, "Логи очищены", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void updateLogsInfo() {
        if (logsInfo == null) return;
        long kb = Math.max(1L, DiagLog.size() / 1024L);
        boolean online = XmppManager.get(this).isConnected();
        logsInfo.setText(kb + " КБ · " + (online ? "подключено" : "нет соединения")
                + " · нажмите, чтобы отправить");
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
        updateLogsInfo();
        BottomIsland.updateBadges(this);
    }
}
