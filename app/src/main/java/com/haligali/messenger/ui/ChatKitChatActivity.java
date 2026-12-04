package com.haligali.messenger.ui;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.haligali.messenger.R;
import com.haligali.messenger.XmppManager;
import com.haligali.messenger.data.ChatStore;
import com.haligali.messenger.model.Msg;
import com.stfalcon.chatkit.commons.ImageLoader;
import com.stfalcon.chatkit.messages.MessageHolders;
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

    private ChatKitUser self;
    private ChatKitUser other;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.chatkit_activity_chat);

        peer = getIntent().getStringExtra(EXTRA_PEER);
        String title = getIntent().getStringExtra(EXTRA_TITLE);
        if (title == null || title.isEmpty()) title = peer;
        ((TextView) findViewById(R.id.title)).setText(XmppManager.displayName(title));
        TextView introName = findViewById(R.id.introName);
        if (introName != null) introName.setText(XmppManager.displayName(title));
        findViewById(R.id.back).setOnClickListener(v -> finish());

        xmpp = XmppManager.get(this);
        String selfId = xmpp.ownBareJid();
        self = new ChatKitUser(selfId, XmppManager.displayName(selfId), null);
        other = new ChatKitUser(peer, XmppManager.displayName(peer), null);

        MessagesList messagesList = findViewById(R.id.messagesList);
        // ChatKit MessageHolders + shared no-op ImageLoader (letter avatars; no remote images).
        ImageLoader imageLoader = AppImageLoader.INSTANCE;
        MessageHolders holders = new MessageHolders();
        adapter = new MessagesListAdapter<>(selfId, holders, imageLoader);
        messagesList.setAdapter(adapter);

        input = findViewById(R.id.input);
        findViewById(R.id.send).setOnClickListener(v -> send());

        ChatStore.ensureThread(peer, title);
    }

    private void send() {
        String text = input.getText().toString().trim();
        if (text.isEmpty()) return;
        xmpp.sendMessage(peer, text);
        input.setText("");
    }

    @Override protected void onResume() {
        super.onResume();
        xmpp.addListener(this);
        ChatStore.add(this);
        refresh();
    }

    @Override protected void onPause() {
        super.onPause();
        xmpp.removeListener(this);
        ChatStore.remove(this);
    }

    private void refresh() {
        List<Msg> msgs = ChatStore.messagesFor(peer);
        List<ChatKitMessage> list = new ArrayList<>();
        for (Msg m : msgs) {
            ChatKitUser user = m.outgoing ? self : other;
            list.add(new ChatKitMessage(m.id, m.text, user, new Date(m.timestamp)));
        }
        adapter.clear();
        adapter.addToEnd(list, true);
    }

    @Override public void onStoreChanged() { ui.post(this::refresh); }
    @Override public void onConnected(String ownBareJid) {}
    @Override public void onDisconnected(String reason) {}
    @Override public void onMessage(Msg msg) { if (peer.equals(msg.peer)) ui.post(this::refresh); }
    @Override public void onKeyUpdate(String p) { ui.post(this::refresh); }
    @Override public void onError(String message) {}
}
