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
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.haligali.messenger.R;
import com.haligali.messenger.XmppManager;
import com.haligali.messenger.data.ChatStore;
import com.haligali.messenger.data.ShopSampleData;
import com.haligali.messenger.model.Conversation;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class ChatsActivity extends AppCompatActivity implements XmppManager.XmppListener, ChatStore.StoreListener {

    private ListView list;
    private TextView empty, me;
    private ConversationAdapter adapter;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private final SimpleDateFormat dayFmt = new SimpleDateFormat("d MMM", Locale.getDefault());
    private final SimpleDateFormat shortDateFmt = new SimpleDateFormat("dd.MM.yy", Locale.getDefault());
    private String searchQuery = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        com.haligali.messenger.data.ChatStore.init(this);
        setContentView(R.layout.activity_chats);

        list = findViewById(R.id.list);
        empty = findViewById(R.id.empty);
        me = findViewById(R.id.me);

        adapter = new ConversationAdapter(this);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            Conversation c = adapter.getItem(position);
            if (c == null) return;
            Intent i = new Intent(this, chatActivityClass());
            i.putExtra(ChatActivity.EXTRA_PEER, c.peer);
            i.putExtra(ChatActivity.EXTRA_TITLE, c.title);
            startActivity(i);
        });

        findViewById(R.id.newChat).setOnClickListener(this::showNewChatMenu);

        com.haligali.messenger.data.ChatStore.setOwnLocal(XmppManager.get(this).ownBareJid() != null ? XmppManager.get(this).ownBareJid().split("@")[0] : null);
        android.widget.EditText searchBox = findViewById(R.id.search);
        if (searchBox != null) {
            searchBox.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    searchQuery = s == null ? "" : s.toString().trim().toLowerCase(Locale.getDefault());
                    refresh();
                }
                @Override public void afterTextChanged(android.text.Editable s) {}
            });
        }

        // bottom navigation "island" (shared)
        BottomIsland.attach(this, BottomIsland.TAB_CHATS);

        // demo shop contact always available
        String shopJid = ShopSampleData.DEMO_SHOP_JID;
        ChatStore.ensureThread(shopJid, ShopSampleData.DEMO_SHOP_NAME, com.haligali.messenger.model.ChatType.SHOP);
    }

    private void openDemoShop() {
        Intent i = new Intent(this, chatActivityClass());
        i.putExtra(ChatActivity.EXTRA_PEER, ShopSampleData.DEMO_SHOP_JID);
        i.putExtra(ChatActivity.EXTRA_TITLE, ShopSampleData.DEMO_SHOP_NAME);
        startActivity(i);
    }

    private void showNewChatMenu(android.view.View anchor) {
        android.view.View menu = getLayoutInflater().inflate(R.layout.new_chat_menu, null, false);
        final android.widget.PopupWindow popup = new android.widget.PopupWindow(
                menu, android.widget.PopupWindow.LayoutParams.WRAP_CONTENT,
                android.widget.PopupWindow.LayoutParams.WRAP_CONTENT, false);
        popup.setOutsideTouchable(true);
        popup.setFocusable(true);
        popup.setElevation(12f);
        popup.showAsDropDown(anchor, 0, 8);
        menu.findViewById(R.id.actionNewChat).setOnClickListener(v -> {
            popup.dismiss();
            showNewChatDialog();
        });
        menu.findViewById(R.id.actionNewGroup).setOnClickListener(v -> {
            popup.dismiss();
            Toast.makeText(this, R.string.new_group_soon, Toast.LENGTH_SHORT).show();
        });
        menu.findViewById(R.id.actionNewChannel).setOnClickListener(v -> {
            popup.dismiss();
            Toast.makeText(this, R.string.new_channel_soon, Toast.LENGTH_SHORT).show();
        });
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
                    String own = XmppManager.get(this).ownBareJid();
                    if (own != null && jid.equalsIgnoreCase(own)) {
                        Toast.makeText(this, R.string.err_self_chat, Toast.LENGTH_SHORT).show();
                        return;
                    }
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
        try { XmppManager.get(this).ensureConnected(); } catch (Throwable ignored) {}
        XmppManager.get(this).addListener(this);
        ChatStore.add(this);
        XmppManager x = XmppManager.get(this);
        com.haligali.messenger.data.ChatStore.setOwnLocal(x.ownBareJid() != null ? x.ownBareJid().split("@")[0] : null);
        me.setText(getString(R.string.my_jid, XmppManager.displayName(x.ownBareJid())));
        refresh();
        BottomIsland.updateBadges(this);
    }

    @Override protected void onPause() {
        super.onPause();
        XmppManager.get(this).removeListener(this);
        ChatStore.remove(this);
    }

    @Override public void onStoreChanged() { ui.post(this::refresh); }

    private void refresh() {
        List<Conversation> convs = ChatStore.conversations();
        BottomIsland.updateBadges(this);
        adapter.clear();
        java.util.ArrayList<Conversation> filtered = new java.util.ArrayList<>();
        String q = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.getDefault());
        for (Conversation c : convs) {
            if (q.isEmpty()) { filtered.add(c); continue; }
            String hay = ((c.title==null?"":c.title) + " " + (c.peer==null?"":c.peer)).toLowerCase(Locale.getDefault());
            if (hay.contains(q)) filtered.add(c);
        }
        if (!q.isEmpty()) {
            boolean exists = false;
            for (Conversation c : filtered) { if (c.peer != null && c.peer.toLowerCase(Locale.getDefault()).contains(q)) { exists = true; break; } }
            if (!exists && q.matches("[a-z0-9._-]{3,}")) {
                String jid = q.contains("@") ? q : (q + "@" + com.haligali.messenger.XmppDefaults.XMPP_DOMAIN);
                filtered.add(0, new Conversation(jid, q, getString(R.string.search_found_user), 0, false, false));
            }
        }
        adapter.addAll(filtered);
        adapter.notifyDataSetChanged();
        empty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    // ---- XmppListener ----
    @Override public void onConnected(String ownBareJid) { ui.post(() -> { me.setText(getString(R.string.my_jid, XmppManager.displayName(ownBareJid))); }); }
    @Override public void onDisconnected(String reason) {}
    @Override public void onMessage(com.haligali.messenger.model.Msg msg) { ui.post(this::refresh); }
    @Override public void onKeyUpdate(String peer) { ui.post(this::refresh); }
    @Override public void onError(String message) { ui.post(() -> Toast.makeText(this, message, Toast.LENGTH_SHORT).show()); }

    private String formatListTime(long ts) {
        if (ts <= 0) return "";
        Calendar now = Calendar.getInstance();
        Calendar then = Calendar.getInstance();
        then.setTimeInMillis(ts);
        if (now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
                && now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)) {
            return timeFmt.format(new Date(ts));
        }
        Calendar yesterday = Calendar.getInstance();
        yesterday.add(Calendar.DAY_OF_YEAR, -1);
        if (yesterday.get(Calendar.YEAR) == then.get(Calendar.YEAR)
                && yesterday.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)) {
            return getString(R.string.yesterday);
        }
        if (now.get(Calendar.YEAR) == then.get(Calendar.YEAR)) {
            return dayFmt.format(new Date(ts));
        }
        return shortDateFmt.format(new Date(ts));
    }

    // ---- adapter ----
    class ConversationAdapter extends ArrayAdapter<Conversation> {
        ConversationAdapter(Context ctx) { super(ctx, 0); }

        @Override public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) convertView = LayoutInflater.from(getContext()).inflate(R.layout.item_chat, parent, false);
            Conversation c = getItem(position);
            TextView avatar = convertView.findViewById(R.id.avatar);
            ImageView avatarPhoto = convertView.findViewById(R.id.avatarPhoto);
            TextView title = convertView.findViewById(R.id.title);
            TextView preview = convertView.findViewById(R.id.preview);
            TextView time = convertView.findViewById(R.id.time);
            ImageView lock = convertView.findViewById(R.id.lock);
            TextView tag = convertView.findViewById(R.id.tag);
            TextView unreadBadge = convertView.findViewById(R.id.unreadBadge);
            TextView mentionBadge = convertView.findViewById(R.id.mentionBadge);
            View statusDot = convertView.findViewById(R.id.statusDot);

            String letter = c.isShop ? "🛍" : (c.title.isEmpty() ? "?" : XmppManager.displayName(c.title).substring(0, 1).toUpperCase(Locale.getDefault()));
            avatar.setText(letter);
            android.graphics.Bitmap av = c.isShop ? null
                    : com.haligali.messenger.util.AvatarStore.load(getContext(), c.peer);
            if (av != null) {
                avatarPhoto.setImageBitmap(av);
                avatarPhoto.setVisibility(View.VISIBLE);
                avatar.setVisibility(View.GONE);
            } else {
                avatarPhoto.setVisibility(View.GONE);
                avatar.setVisibility(View.VISIBLE);
            }
            String titleText = XmppManager.displayName(c.title.isEmpty()?c.peer:c.title);
            String previewText = c.lastMessage == null ? "" : c.lastMessage.replace('\n', ' ');
            String timeText = formatListTime(c.lastTimestamp);
            title.setText(titleText);
            preview.setText(previewText);
            time.setText(timeText);
            lock.setVisibility(c.encrypted ? View.VISIBLE : View.GONE);
            applyTag(tag, c.type);
            if (statusDot != null) {
                String st = com.haligali.messenger.data.ChatStore.getStatus(c.peer);
                int dot = com.haligali.messenger.data.ChatStore.STATUS_ONLINE.equals(st) ? R.drawable.status_online
                        : com.haligali.messenger.data.ChatStore.STATUS_AWAY.equals(st) ? R.drawable.status_away
                        : R.drawable.status_offline;
                statusDot.setBackgroundResource(dot);
            }

            int unread = com.haligali.messenger.data.ChatStore.unreadCount(c.peer);
            boolean mention = com.haligali.messenger.data.ChatStore.hasMention(c.peer);
            if (unread > 0) {
                unreadBadge.setVisibility(View.VISIBLE);
                unreadBadge.setText(unread > 99 ? "99+" : String.valueOf(unread));
            } else {
                unreadBadge.setVisibility(View.GONE);
            }
            mentionBadge.setVisibility(mention && unread > 0 ? View.VISIBLE : View.GONE);

            StringBuilder cd = new StringBuilder(titleText);
            if (!previewText.isEmpty()) cd.append(", ").append(previewText);
            if (!timeText.isEmpty()) cd.append(", ").append(timeText);
            if (unread > 0) cd.append(", ").append(getString(R.string.unread_count, unread));
            if (c.encrypted) cd.append(", ").append(getString(R.string.encrypted_lock));
            convertView.setContentDescription(cd.toString());
            return convertView;
        }

        private void applyTag(TextView tag, com.haligali.messenger.model.ChatType type) {
            if (tag == null) return;
            com.haligali.messenger.model.ChatType t = type != null ? type : com.haligali.messenger.model.ChatType.DIRECT;
            if (t == com.haligali.messenger.model.ChatType.DIRECT) {
                tag.setVisibility(View.GONE);
                return;
            }
            String label;
            int bg;
            switch (t) {
                case SHOP:    label = getString(R.string.tag_shop);    bg = R.drawable.tag_shop;    break;
                case GROUP:   label = getString(R.string.tag_group);   bg = R.drawable.tag_group;   break;
                case CHANNEL: label = getString(R.string.tag_channel); bg = R.drawable.tag_channel; break;
                default:      tag.setVisibility(View.GONE); return;
            }
            tag.setText(label);
            tag.setTextColor(getResources().getColor(R.color.white, null));
            tag.setBackgroundResource(bg);
            tag.setVisibility(View.VISIBLE);
        }
    }

    private Class<? extends AppCompatActivity> chatActivityClass() {
        // We use ChatKit for the conversation screen.
        return ChatKitChatActivity.class;
    }
}
