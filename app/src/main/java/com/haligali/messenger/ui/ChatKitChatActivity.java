package com.haligali.messenger.ui;

import android.os.Bundle;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.activity.result.ActivityResultLauncher;
import android.net.Uri;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import androidx.appcompat.app.AppCompatActivity;

import com.haligali.messenger.R;
import com.haligali.messenger.XmppManager;
import com.haligali.messenger.data.ChatStore;
import com.haligali.messenger.model.Msg;
import com.stfalcon.chatkit.commons.ImageLoader;
import com.stfalcon.chatkit.messages.MessagesList;
import com.stfalcon.chatkit.messages.MessagesListAdapter;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Chat screen implemented with <b>ChatKit</b> (stfalcon-studio) instead of our
 * own bubbles. Same data ({@link ChatStore}) + same XMPP + OMEMO underneath;
 * only the UI layer differs. Used by the `chatkit` Gradle flavor.
 */
public class ChatKitChatActivity extends AppCompatActivity implements XmppManager.XmppListener, ChatStore.StoreListener {

    public static final String EXTRA_PEER = "peer";
    public static final String EXTRA_TITLE = "title";

    private String peer;
    private XmppManager xmpp;
    private MessagesListAdapter<ChatKitMessage> adapter;
    private EditText input;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private final ActivityResultLauncher<String> pickImage =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> { if (uri != null) onImagePicked(uri); });

    private ChatKitUser self;
    private ChatKitUser other;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        com.haligali.messenger.data.ChatStore.init(this);
        setContentView(R.layout.chatkit_activity_chat);
        com.haligali.messenger.util.IconPack.applyToActivity(this);

        peer = getIntent().getStringExtra(EXTRA_PEER);
        String title = getIntent().getStringExtra(EXTRA_TITLE);
        if (title == null || title.isEmpty()) title = peer;
        ((TextView) findViewById(R.id.title)).setText(XmppManager.displayName(title));
        View statusDot = findViewById(R.id.statusDot);
        if (statusDot != null) {
            String st = com.haligali.messenger.data.ChatStore.getStatus(peer);
            statusDot.setBackgroundResource(com.haligali.messenger.data.ChatStore.STATUS_ONLINE.equals(st)?R.drawable.status_online:com.haligali.messenger.data.ChatStore.STATUS_AWAY.equals(st)?R.drawable.status_away:R.drawable.status_offline);
        }
        findViewById(R.id.back).setOnClickListener(v -> finish());

        xmpp = XmppManager.get(this);
        String selfId = xmpp.ownBareJid();
        self = new ChatKitUser(selfId, XmppManager.displayName(selfId), null);
        other = new ChatKitUser(peer, XmppManager.displayName(peer), null);

        MessagesList messagesList = findViewById(R.id.messagesList);
        ImageLoader imageLoader = new ImageLoader() {
            @Override public void loadImage(ImageView imageView, String url, Object payload) {
                if (url == null) return;
                try {
                    float d = getResources().getDisplayMetrics().density;
                    int pad = (int) (3 * d);
                    imageView.setAdjustViewBounds(true);
                    imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    imageView.setPadding(0, 0, 0, 0);
                    imageView.setBackground(null);
                    imageView.setMaxWidth((int) (280 * d));
                    imageView.setMaxHeight((int) (420 * d));
                    imageView.setMinimumWidth((int) (160 * d));
                    imageView.setClipToOutline(true);
                    imageView.setImageURI(Uri.parse(url));
                    android.view.ViewGroup.LayoutParams lp = imageView.getLayoutParams();
                    if (lp != null) { lp.width = android.view.ViewGroup.LayoutParams.WRAP_CONTENT; lp.height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT; imageView.setLayoutParams(lp); }
                } catch (Throwable ignored) {}
            }
        };
        adapter = new MessagesListAdapter<>(selfId, imageLoader);
        messagesList.setAdapter(adapter);

        input = findViewById(R.id.input);
        ImageButton sendBtn = findViewById(R.id.send);
        ImageButton attachBtn = findViewById(R.id.attach);
        ImageButton emojiBtn = findViewById(R.id.emoji);

        // Toggle send/mic icon based on text (empty = mic/voice, text = send)
        updateSendIcon(sendBtn);
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { updateSendIcon(sendBtn); }
            @Override public void afterTextChanged(Editable s) {}
        });

        sendBtn.setOnClickListener(v -> {
            String text = input.getText().toString().trim();
            if (!text.isEmpty()) {
                send();
            } else {
                // voice message (demo) / toggle
                Toast.makeText(this, R.string.voice_demo, Toast.LENGTH_SHORT).show();
            }
        });
        // quick tap on send icon when it shows send also works as send; long/quick toggle feel:
        // when empty it's mic; when user types it becomes send automatically.

        if (attachBtn != null) attachBtn.setOnClickListener(v -> showAttachMenu());
        if (emojiBtn != null) emojiBtn.setOnClickListener(v -> showEmojiPicker());

        ChatStore.ensureThread(peer, title);
    }

    private void send() {
        String text = input.getText().toString().trim();
        if (text.isEmpty()) return;
        input.setText("");
        final String msgText = text;
        new Thread(() -> {
            boolean ok = xmpp.sendMessage(peer, msgText);
            if (!ok) {
                ui.post(() -> {
                    if (input.getText().toString().trim().isEmpty()) input.setText(msgText);
                    Toast.makeText(this, "Не отправлено: нет соединения", Toast.LENGTH_SHORT).show();
                });
            }
        }).start();
    }

    private void updateSendIcon(ImageButton btn) {
        if (btn == null || input == null) return;
        boolean hasText = !input.getText().toString().trim().isEmpty();
        btn.setImageResource(hasText ? R.drawable.ic_send : R.drawable.ic_mic);
        btn.setContentDescription(getString(hasText ? R.string.send : R.string.voice_message));
    }

    private void showAttachMenu() {
        String[] items = new String[]{getString(R.string.attach_photo), getString(R.string.attach_document), getString(R.string.attach_video_file)};
        new AlertDialog.Builder(this)
                .setTitle(R.string.attach)
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        pickImage.launch("image/*");
                    } else {
                        String label = items[which];
                        Toast.makeText(this, label + " (демо)", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void onImagePicked(Uri uri) {
        try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Throwable ignored) {}
        Msg m = new Msg(peer, true, "", false);
        m.imageUri = uri.toString();
        ChatStore.addMessage(m);
        Toast.makeText(this, R.string.photo_sent_demo, Toast.LENGTH_SHORT).show();
        refresh();
    }

    private void showEmojiPicker() {
        String[] emojis = new String[]{"😀","😂","😍","👍","🔥","🎉","😮","😢","🙏","❤️"};
        new AlertDialog.Builder(this)
                .setTitle(R.string.emoji)
                .setItems(emojis, (d, which) -> {
                    int start = Math.max(input.getSelectionStart(), 0);
                    int end = Math.max(input.getSelectionEnd(), 0);
                    input.getText().replace(Math.min(start, end), Math.max(start, end), emojis[which]);
                })
                .show();
    }

    @Override protected void onResume() {
        super.onResume();
        try { XmppManager.get(this).ensureConnected(); } catch (Throwable ignored) {}
        try { XmppManager.get(this).requestMamSync(); } catch (Throwable ignored) {}
        ChatStore.setOwnLocal(xmpp.ownBareJid() != null ? xmpp.ownBareJid().split("@")[0] : null);
        ChatStore.setActivePeer(peer);
        ChatStore.markRead(peer);
        xmpp.addListener(this);
        ChatStore.add(this);
        refresh();
    }

    @Override protected void onPause() {
        super.onPause();
        ChatStore.clearActivePeer(peer);
        xmpp.removeListener(this);
        ChatStore.remove(this);
    }

    private void refresh() {
        List<Msg> msgs = ChatStore.messagesFor(peer);
        List<ChatKitMessage> list = new ArrayList<>();
        for (Msg m : msgs) {
            ChatKitUser user = m.outgoing ? self : other;
            list.add(new ChatKitMessage(m.id, m.text, user, new Date(m.timestamp), m.imageUri,
                    m.outgoing ? m.status : -1));
        }
        adapter.clear();
        adapter.addToEnd(list, true);
    }

    @Override public void onStoreChanged() { ui.post(this::refresh); }
    @Override public void onConnected(String ownBareJid) {}
    @Override public void onDisconnected(String reason) {}
    @Override public void onMessage(Msg msg) { if (peer.equals(msg.peer)) ui.post(this::refresh); }
    @Override public void onKeyUpdate(String p) { ui.post(this::refresh); }
    @Override public void onError(String message) {
        if (message != null && !message.isEmpty()) ui.post(() -> Toast.makeText(this, message, Toast.LENGTH_SHORT).show());
    }
}
