package com.haligali.messenger.ui;

import android.os.Bundle;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.haligali.messenger.R;
import com.haligali.messenger.XmppManager;
import com.haligali.messenger.data.ChatStore;
import com.haligali.messenger.util.AvatarStore;

public class ProfileActivity extends AppCompatActivity {
    public static final String EXTRA_JID = "jid";
    public static final String EXTRA_TITLE = "title";

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profile);
        findViewById(R.id.back).setOnClickListener(v -> finish());

        String jid = getIntent().getStringExtra(EXTRA_JID);
        String title = getIntent().getStringExtra(EXTRA_TITLE);
        if (title == null || title.isEmpty()) title = XmppManager.displayName(jid);
        if (jid == null) jid = "";

        ((TextView) findViewById(R.id.name)).setText(title);
        ((TextView) findViewById(R.id.jid)).setText(XmppManager.displayName(jid));

        TextView avatar = findViewById(R.id.avatar);
        ImageView photo = findViewById(R.id.avatarPhoto);
        String letter = title.isEmpty() ? "?" : title.substring(0, 1).toUpperCase();
        avatar.setText(letter);
        android.graphics.Bitmap bmp = AvatarStore.load(this, jid);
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
                TextView f = findViewById(R.id.fingerprint);
                f.setVisibility(android.view.View.VISIBLE);
                f.setText("OMEMO fingerprint (ваш):\n" + fp);
            }
        } catch (Throwable ignored) {}

        String finalJid = jid;
        String finalTitle = title;
        findViewById(R.id.openChat).setOnClickListener(v -> {
            android.content.Intent i = new android.content.Intent(this, ChatKitChatActivity.class);
            i.putExtra(ChatActivity.EXTRA_PEER, finalJid);
            i.putExtra(ChatActivity.EXTRA_TITLE, finalTitle);
            startActivity(i);
            finish();
        });
    }

    private String statusLabel(String st) {
        if (ChatStore.STATUS_ONLINE.equals(st)) return "в сети";
        if (ChatStore.STATUS_AWAY.equals(st)) return "отошёл";
        return "не в сети";
    }
}
