package com.haligali.messenger.ui;

import android.content.ContentResolver;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.widget.EditText;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.haligali.messenger.R;
import com.haligali.messenger.data.ChatStore;
import com.haligali.messenger.data.ShopSampleData;
import com.haligali.messenger.model.Conversation;

import java.util.ArrayList;
import java.util.List;

/**
 * Share-sheet entry point: picks a conversation and opens it with shared
 * text or attachments already prepared. Keeps the regular chat rendering.
 */
public class ShareActivity extends AppCompatActivity {

    private AlertDialog dialog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try { ChatStore.init(this); } catch (Throwable ignored) {}

        Intent incoming = getIntent();
        if (incoming == null) { finish(); return; }
        showPicker(incoming);
    }

    @Override
    protected void onDestroy() {
        if (dialog != null) { try { dialog.dismiss(); } catch (Throwable ignored) {} }
        super.onDestroy();
    }

    private void showPicker(Intent incoming) {
        Payload payload = Payload.from(this, incoming);
        if (payload.isEmpty()) { finish(); return; }

        List<Conversation> conversations;
        try { conversations = ChatStore.conversations(); } catch (Throwable t) { conversations = new ArrayList<>(); }
        if (conversations == null) conversations = new ArrayList<>();

        // Demo shop is always available in the app; keep it usable from share too.
        try {
            boolean hasDemo = false;
            for (Conversation c : conversations) {
                if (c != null && ShopSampleData.DEMO_SHOP_JID.equalsIgnoreCase(c.peer)) { hasDemo = true; break; }
            }
            if (!hasDemo) {
                ChatStore.ensureThread(ShopSampleData.DEMO_SHOP_JID, ShopSampleData.DEMO_SHOP_NAME,
                        com.haligali.messenger.model.ChatType.SHOP);
                conversations = ChatStore.conversations();
                if (conversations == null) conversations = new ArrayList<>();
            }
        } catch (Throwable ignored) {}

        if (conversations.isEmpty()) { promptNewChat(payload); return; }

        String[] labels = new String[conversations.size()];
        for (int i = 0; i < conversations.size(); i++) {
            Conversation c = conversations.get(i);
            String title = c == null ? null : c.title;
            String peer = c == null ? null : c.peer;
            if (TextUtils.isEmpty(title)) title = peer;
            if (TextUtils.isEmpty(peer)) peer = title;
            labels[i] = TextUtils.isEmpty(peer) ? getString(R.string.chats_title)
                    : title + "\n" + peer;
        }

        final List<Conversation> finalConversations = conversations;
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(getString(R.string.app_name) + " · куда отправить?");
        builder.setItems(labels, (d, which) -> {
            Conversation c = which >= 0 && which < finalConversations.size() ? finalConversations.get(which) : null;
            if (c == null || TextUtils.isEmpty(c.peer)) { finish(); return; }
            startChat(c.peer, c.title, payload);
        });
        builder.setNegativeButton(android.R.string.cancel, (d, w) -> finish());
        builder.setOnCancelListener(d -> finish());
        dialog = builder.create();
        dialog.show();
    }

    private void promptNewChat(Payload payload) {
        final EditText input = new EditText(this);
        input.setHint("alice@localhost");
        input.setSingleLine(true);
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Новый чат");
        builder.setView(input);
        builder.setPositiveButton(android.R.string.ok, (d, w) -> {
            String peer = input.getText() == null ? "" : input.getText().toString().trim();
            if (peer.isEmpty()) { finish(); return; }
            startChat(peer, peer, payload);
        });
        builder.setNegativeButton(android.R.string.cancel, (d, w) -> finish());
        builder.setOnCancelListener(d -> finish());
        dialog = builder.create();
        dialog.show();
    }

    private void startChat(String peer, String title, Payload payload) {
        Intent i = new Intent(this, ChatKitChatActivity.class);
        i.putExtra(ChatKitChatActivity.EXTRA_PEER, peer);
        if (!TextUtils.isEmpty(title)) i.putExtra(ChatKitChatActivity.EXTRA_TITLE, title);
        if (!TextUtils.isEmpty(payload.text)) i.putExtra(ChatKitChatActivity.EXTRA_SHARE_TEXT, payload.text);
        if (!payload.streams.isEmpty()) i.putStringArrayListExtra(ChatKitChatActivity.EXTRA_SHARE_STREAMS, payload.streams);
        if (!TextUtils.isEmpty(payload.type)) i.putExtra(ChatKitChatActivity.EXTRA_SHARE_TYPE, payload.type);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(i);
        finish();
    }

    private void grantRead(Uri uri) {
        if (uri == null) return;
        try {
            ContentResolver resolver = getContentResolver();
            if (ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
                // Shared content grants are usually per-intent; try to keep read access for send retries.
                grantUriPermission(getPackageName(), uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            }
        } catch (Throwable ignored) {}
    }

    private static final class Payload {
        String text = "";
        String type = "";
        final ArrayList<String> streams = new ArrayList<>();

        boolean isEmpty() { return (text == null || text.trim().isEmpty()) && streams.isEmpty(); }

        static Payload from(ShareActivity activity, Intent intent) {
            Payload p = new Payload();
            String action = intent.getAction();
            p.type = intent.getType() == null ? "" : intent.getType();
            CharSequence shared = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (shared == null) shared = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT);
            if (shared != null) p.text = shared.toString();
            if (p.text.trim().isEmpty() && intent.getCharSequenceExtra(Intent.EXTRA_HTML_TEXT) != null) {
                p.text = intent.getCharSequenceExtra(Intent.EXTRA_HTML_TEXT).toString();
            }

            if (Intent.ACTION_SEND.equals(action)) {
                Uri uri = extraStream(intent);
                addStream(activity, p, uri);
            } else if (Intent.ACTION_SEND_MULTIPLE.equals(action)) {
                ArrayList<Uri> uris = extraStreams(intent);
                if (uris != null) {
                    int n = Math.min(10, uris.size());
                    for (int i = 0; i < n; i++) addStream(activity, p, uris.get(i));
                }
            }
            return p;
        }

        @SuppressWarnings("deprecation")
        private static Uri extraStream(Intent intent) {
            try { return intent.getParcelableExtra(Intent.EXTRA_STREAM); } catch (Throwable t) { return null; }
        }

        @SuppressWarnings({"deprecation", "unchecked"})
        private static ArrayList<Uri> extraStreams(Intent intent) {
            try { return intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM); } catch (Throwable t) { return null; }
        }

        private static void addStream(ShareActivity activity, Payload p, Uri uri) {
            if (uri == null) return;
            String s = uri.toString();
            if (s.isEmpty()) return;
            p.streams.add(s);
            activity.grantRead(uri);
        }
    }
}
