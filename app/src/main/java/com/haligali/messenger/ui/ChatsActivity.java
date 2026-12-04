package com.haligali.messenger.ui;

import androidx.appcompat.app.AppCompatActivity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import com.stfalcon.chatkit.dialogs.DialogsList;
import com.stfalcon.chatkit.dialogs.DialogsListAdapter;
import com.stfalcon.chatkit.commons.models.IUser;
import android.widget.TextView;
import android.widget.Toast;

import com.haligali.messenger.R;
import com.haligali.messenger.XmppManager;
import com.haligali.messenger.data.ChatStore;
import com.haligali.messenger.data.ShopSampleData;
import com.haligali.messenger.model.Conversation;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ChatsActivity extends AppCompatActivity implements XmppManager.XmppListener, ChatStore.StoreListener {

    private DialogsList list;
    private TextView empty, me;
    private DialogsListAdapter<ChatKitDialog> adapter;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_chats);

        list = findViewById(R.id.list);
        empty = findViewById(R.id.empty);
        me = findViewById(R.id.me);

        adapter = new DialogsListAdapter<>(AppImageLoader.INSTANCE);
        list.setAdapter(adapter);
        adapter.setOnDialogClickListener((dialog) -> {
            if (dialog == null) return;
            Intent i = new Intent(this, chatActivityClass());
            i.putExtra(ChatActivity.EXTRA_PEER, dialog.getId());
            i.putExtra(ChatActivity.EXTRA_TITLE, dialog.getDialogName());
            startActivity(i);
        });

        findViewById(R.id.newChat).setOnClickListener(v -> showNewChatDialog());
        findViewById(R.id.openShop).setOnClickListener(v -> openDemoShop());

        // demo shop contact always available
        String shopJid = ShopSampleData.DEMO_SHOP_JID;
        ChatStore.ensureThread(shopJid, ShopSampleData.DEMO_SHOP_NAME);
    }

    private void openDemoShop() {
        Intent i = new Intent(this, chatActivityClass());
        i.putExtra(ChatActivity.EXTRA_PEER, ShopSampleData.DEMO_SHOP_JID);
        i.putExtra(ChatActivity.EXTRA_TITLE, ShopSampleData.DEMO_SHOP_NAME);
        startActivity(i);
    }

    private void showNewChatDialog() {
        final EditText input = new EditText(this);
        input.setHint(R.string.new_chat_hint);
        input.setSingleLine(true);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        input.setPadding(pad, pad, pad, pad);
        new AlertDialog.Builder(this)
                .setTitle(R.string.new_chat)
                .setView(input)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String raw = input.getText().toString().trim();
                    if (raw.isEmpty()) return;
                    String jid = XmppManager.get(this).normalizeJid(raw);
                    String title = XmppManager.displayName(jid);
                    ChatStore.ensureThread(jid, title);
                    Intent i = new Intent(this, chatActivityClass());
                    i.putExtra(ChatActivity.EXTRA_PEER, jid);
                    i.putExtra(ChatActivity.EXTRA_TITLE, title);
                    startActivity(i);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Override protected void onResume() {
        super.onResume();
        XmppManager.get(this).addListener(this);
        ChatStore.add(this);
        XmppManager x = XmppManager.get(this);
        me.setText(getString(R.string.my_jid, XmppManager.displayName(x.ownBareJid())));
        refresh();
    }

    @Override protected void onPause() {
        super.onPause();
        XmppManager.get(this).removeListener(this);
        ChatStore.remove(this);
    }

    @Override public void onStoreChanged() { ui.post(this::refresh); }

    private void refresh() {
        List<Conversation> convs = ChatStore.conversations();
        List<ChatKitDialog> dialogs = new ArrayList<>();
        for (Conversation c : convs) {
            String name = XmppManager.displayName(c.title.isEmpty() ? c.peer : c.title);
            ChatKitUser peer = new ChatKitUser(c.peer, name, null);
            ChatKitMessage last = c.lastMessage == null || c.lastMessage.isEmpty()
                    ? null
                    : new ChatKitMessage(c.peer + "-last", c.lastMessage, peer, new java.util.Date(c.lastTimestamp));
            dialogs.add(new ChatKitDialog(c.peer, name, null, c.isShop, 0, last, peer));
        }
        adapter.setItems(dialogs);
        adapter.sortByLastMessageDate();
        empty.setVisibility(dialogs.isEmpty() ? View.VISIBLE : View.GONE);
    }

    // ---- XmppListener ----
    @Override public void onConnected(String ownBareJid) { ui.post(() -> { me.setText(getString(R.string.my_jid, XmppManager.displayName(ownBareJid))); }); }
    @Override public void onDisconnected(String reason) {}
    @Override public void onMessage(com.haligali.messenger.model.Msg msg) { ui.post(this::refresh); }
    @Override public void onKeyUpdate(String peer) { ui.post(this::refresh); }
    @Override public void onError(String message) { ui.post(() -> Toast.makeText(this, message, Toast.LENGTH_SHORT).show()); }

    private Class<? extends AppCompatActivity> chatActivityClass() {
        // We use ChatKit for the conversation screen.
        return ChatKitChatActivity.class;
    }
}
