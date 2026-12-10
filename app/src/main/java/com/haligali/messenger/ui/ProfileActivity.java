package com.haligali.messenger.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.haligali.messenger.R;
import com.haligali.messenger.XmppManager;
import com.haligali.messenger.data.ChatStore;
import com.haligali.messenger.util.AvatarStore;
import com.haligali.messenger.util.BackupManager;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class ProfileActivity extends AppCompatActivity {
    public static final String EXTRA_JID = "jid";
    public static final String EXTRA_TITLE = "title";

    private ActivityResultLauncher<String> createBackupLauncher;
    private ActivityResultLauncher<String[]> openBackupLauncher;
    private char[] pendingBackupPassword;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profile);
        findViewById(R.id.back).setOnClickListener(v -> finish());

        createBackupLauncher = registerForActivityResult(new ActivityResultContracts.CreateDocument("application/octet-stream"), uri -> {
            char[] pwd = pendingBackupPassword;
            pendingBackupPassword = null;
            if (uri == null || pwd == null) {
                if (pwd != null) java.util.Arrays.fill(pwd, '\0');
                return;
            }
            runBackupCreate(uri, pwd);
        });
        openBackupLauncher = registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
            if (uri == null) return;
            promptPasswordForRestore(uri);
        });

        String jid = getIntent().getStringExtra(EXTRA_JID);
        String title = getIntent().getStringExtra(EXTRA_TITLE);
        if (title == null || title.isEmpty()) title = XmppManager.displayName(jid);
        if (jid == null) jid = "";

        ((TextView) findViewById(R.id.name)).setText(title);
        ((TextView) findViewById(R.id.jid)).setText(XmppManager.displayName(jid));

        String own = XmppManager.get(this).ownBareJid();
        boolean self = bare(own).equalsIgnoreCase(bare(jid));

        TextView avatar = findViewById(R.id.avatar);
        ImageView photo = findViewById(R.id.avatarPhoto);
        String letter = title.isEmpty() ? "?" : title.substring(0, 1).toUpperCase();
        avatar.setText(letter);
        // Your own profile shows the photo you picked in Settings, not a contact cache entry.
        android.graphics.Bitmap bmp = self
                ? com.haligali.messenger.util.ProfilePhoto.load(this)
                : AvatarStore.load(this, jid);
        if (bmp != null) {
            photo.setImageBitmap(bmp);
            photo.setVisibility(android.view.View.VISIBLE);
            avatar.setVisibility(android.view.View.GONE);
        }

        TextView status = findViewById(R.id.status);
        String st = ChatStore.getStatus(jid);
        status.setText(statusLabel(st));

        // OMEMO fingerprint (informational)
        try {
            String fp = XmppManager.get(this).omemoFingerprint();
            if (fp != null && !fp.isEmpty()) {
                android.view.View card = findViewById(R.id.fingerprintCard);
                TextView f = findViewById(R.id.fingerprint);
                TextView copy = findViewById(R.id.fingerprintCopy);
                if (card != null) card.setVisibility(android.view.View.VISIBLE);
                String formatted = formatFingerprint(fp);
                f.setText(formatted);
                final String raw = fp;
                if (copy != null) copy.setOnClickListener(v -> {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("fingerprint", raw));
                    android.widget.Toast.makeText(this, R.string.fingerprint_copied, android.widget.Toast.LENGTH_SHORT).show();
                });
            }
        } catch (Throwable ignored) {}

        String finalJid = jid;
        String finalTitle = title;
        View addFriend = findViewById(R.id.addFriend);
        if (addFriend != null) {
            boolean friend = !self && com.haligali.messenger.util.FriendsStore.isFriend(this, jid);
            boolean requested = !self && com.haligali.messenger.util.FriendsStore.hasOutgoing(this, jid);
            if (self || friend) {
                addFriend.setVisibility(View.GONE);
            } else if (requested) {
                // Already asked: keep the state visible instead of offering a duplicate.
                addFriend.setVisibility(View.VISIBLE);
                addFriend.setEnabled(false);
                ((TextView) addFriend).setText(R.string.friend_request_pending);
            } else {
                addFriend.setVisibility(View.VISIBLE);
                addFriend.setEnabled(true);
                ((TextView) addFriend).setText(R.string.add_friend);
                addFriend.setOnClickListener(v -> {
                    v.setEnabled(false);
                    if (com.haligali.messenger.util.FriendsStore.hasIncoming(this, finalJid)) {
                        // The other side already asked: adding back accepts the request.
                        XmppManager.get(this).acceptFriend(finalJid);
                        ((TextView) v).setText(R.string.friend_accepted);
                        android.widget.Toast.makeText(this, R.string.friend_accepted, android.widget.Toast.LENGTH_SHORT).show();
                        return;
                    }
                    XmppManager.get(this).requestFriend(finalJid);
                    ((TextView) v).setText(R.string.friend_request_pending);
                    android.widget.Toast.makeText(this, R.string.friend_request_sent, android.widget.Toast.LENGTH_SHORT).show();
                });
            }
        }
        View openChat = findViewById(R.id.openChat);
        if (self) {
            // A chat with yourself makes no sense; the profile tab is a read-only card for now.
            openChat.setVisibility(View.GONE);
            wireBackupUi();
        } else {
            openChat.setOnClickListener(v -> {
                android.content.Intent i = new android.content.Intent(this, ChatKitChatActivity.class);
                i.putExtra(ChatActivity.EXTRA_PEER, finalJid);
                i.putExtra(ChatActivity.EXTRA_TITLE, finalTitle);
                startActivity(i);
                finish();
            });
        }
    }

    private void wireBackupUi() {
        View card = findViewById(R.id.backupCard);
        if (card == null) return;
        card.setVisibility(View.VISIBLE);
        View help = findViewById(R.id.backupHelp);
        if (help != null) help.setOnClickListener(v -> showBackupHelp());
        View create = findViewById(R.id.backupCreate);
        if (create != null) create.setOnClickListener(v -> promptPasswordForCreate());
        View restore = findViewById(R.id.backupRestore);
        if (restore != null) restore.setOnClickListener(v -> openBackupLauncher.launch(new String[]{"application/octet-stream", "*/*"}));
    }

    private void showBackupHelp() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.backup_help_title)
                .setMessage(R.string.backup_help_text)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private void promptPasswordForCreate() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        box.setPadding(pad, dp(8), pad, 0);
        final EditText p1 = new EditText(this);
        p1.setHint(R.string.backup_password_hint);
        p1.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final EditText p2 = new EditText(this);
        p2.setHint(R.string.backup_password_confirm);
        p2.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(p1);
        box.addView(p2);
        new AlertDialog.Builder(this)
                .setTitle(R.string.backup_password_title)
                .setView(box)
                .setNegativeButton(R.string.backup_cancel, null)
                .setPositiveButton(R.string.backup_create, (d, w) -> {
                    String a = p1.getText() == null ? "" : p1.getText().toString();
                    String b = p2.getText() == null ? "" : p2.getText().toString();
                    if (a.length() < 8) {
                        Toast.makeText(this, R.string.backup_password_short, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!a.equals(b)) {
                        Toast.makeText(this, R.string.backup_password_mismatch, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    pendingBackupPassword = a.toCharArray();
                    String name = "haligali-backup-" + new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(new Date()) + ".hgbak";
                    createBackupLauncher.launch(name);
                })
                .show();
    }

    private void promptPasswordForRestore(Uri uri) {
        final EditText input = new EditText(this);
        input.setHint(R.string.backup_password_hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        int pad = dp(16);
        LinearLayout box = new LinearLayout(this);
        box.setPadding(pad, dp(8), pad, 0);
        box.addView(input, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle(R.string.backup_restore)
                .setView(box)
                .setNegativeButton(R.string.backup_cancel, null)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String p = input.getText() == null ? "" : input.getText().toString();
                    if (p.length() < 8) {
                        Toast.makeText(this, R.string.backup_password_short, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    confirmRestore(uri, p.toCharArray());
                })
                .show();
    }

    private void confirmRestore(Uri uri, char[] password) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.backup_restore_confirm_title)
                .setMessage(R.string.backup_restore_confirm)
                .setNegativeButton(R.string.backup_cancel, (d, w) -> java.util.Arrays.fill(password, '\0'))
                .setPositiveButton(R.string.backup_restore, (d, w) -> runBackupRestore(uri, password))
                .show();
    }

    private void runBackupCreate(Uri uri, char[] password) {
        Toast.makeText(this, R.string.backup_creating, Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                byte[] data = BackupManager.createBackup(getApplicationContext(), password);
                try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                    if (os == null) throw new IllegalStateException("Cannot open output");
                    os.write(data);
                    os.flush();
                }
                java.util.Arrays.fill(password, '\0');
                runOnUiThread(() -> Toast.makeText(this, R.string.backup_created, Toast.LENGTH_LONG).show());
            } catch (Throwable t) {
                java.util.Arrays.fill(password, '\0');
                runOnUiThread(() -> showError(t));
            }
        }, "backup-create").start();
    }

    private void runBackupRestore(Uri uri, char[] password) {
        Toast.makeText(this, R.string.backup_restoring, Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                byte[] data;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new IllegalStateException("Cannot open input");
                    data = readAll(in);
                }
                BackupManager.restoreBackup(getApplicationContext(), data, password);
                java.util.Arrays.fill(password, '\0');
                runOnUiThread(() -> {
                    Toast.makeText(this, R.string.backup_restored, Toast.LENGTH_LONG).show();
                    BackupManager.restartApp(this);
                });
            } catch (Throwable t) {
                java.util.Arrays.fill(password, '\0');
                runOnUiThread(() -> showError(t));
            }
        }, "backup-restore").start();
    }

    private void showError(Throwable t) {
        String msg = t instanceof com.haligali.messenger.util.BackupFormat.InvalidBackupException
                ? getString(R.string.backup_password_wrong)
                : getString(R.string.backup_error);
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) >= 0) bos.write(buf, 0, n);
        return bos.toByteArray();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static String bare(String jid) {
        if (jid == null) return "";
        int slash = jid.indexOf('/');
        return slash >= 0 ? jid.substring(0, slash) : jid;
    }

    private String statusLabel(String st) {
        if (ChatStore.STATUS_ONLINE.equals(st)) return "в сети";
        if (ChatStore.STATUS_AWAY.equals(st)) return "отошёл";
        return "не в сети";
    }

    private static String formatFingerprint(String fp) {
        if (fp == null) return "";
        String clean = fp.replaceAll("\\s+", "").replace(":", "");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < clean.length(); i++) {
            if (i > 0 && i % 4 == 0) sb.append(' ');
            if (i > 0 && i % 32 == 0) sb.append("\n");
            sb.append(clean.charAt(i));
        }
        return sb.toString().trim();
    }
}
