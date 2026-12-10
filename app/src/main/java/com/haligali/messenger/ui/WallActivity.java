package com.haligali.messenger.ui;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.haligali.messenger.R;
import com.haligali.messenger.XmppManager;
import com.haligali.messenger.data.ChatStore;
import com.haligali.messenger.model.Conversation;
import com.haligali.messenger.model.Msg;
import com.haligali.messenger.util.Article;
import com.haligali.messenger.util.WallPrefs;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * <b>Стена</b> — one reading feed with posts from every channel the user follows.
 *
 * It reuses the chat message adapter and its article card, so a post looks the
 * same on the wall and inside its channel. There is no composer: the wall is a
 * reading screen. Tapping a post opens the channel on that exact post.
 */
public class WallActivity extends AppCompatActivity implements XmppManager.XmppListener {

    private static final int MAX_POSTS = 300;

    private RecyclerView list;
    private View empty;
    private MessageAdapter adapter;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ChatStore.init(this);
        setContentView(R.layout.activity_wall);

        list = findViewById(R.id.wallList);
        empty = findViewById(R.id.wallEmpty);
        LinearLayoutManager lm = new LinearLayoutManager(this);
        lm.setStackFromEnd(!WallPrefs.newestFirst(this));
        list.setLayoutManager(lm);
        list.setItemAnimator(null);

        adapter = new MessageAdapter();
        adapter.setWallMode(true);
        adapter.setOpenListener(this::openPost);
        list.setAdapter(adapter);

        findViewById(R.id.back).setOnClickListener(v -> finish());
        View gear = findViewById(R.id.wallSettings);
        if (gear != null) gear.setOnClickListener(v -> showSettings());
        View catalog = findViewById(R.id.wallOpenCatalog);
        if (catalog != null) catalog.setOnClickListener(v ->
                startActivity(new Intent(this, ChannelCatalogActivity.class)));
        View catalogLink = findViewById(R.id.wallCatalogLink);
        if (catalogLink != null) catalogLink.setOnClickListener(v ->
                startActivity(new Intent(this, ChannelCatalogActivity.class)));
        if (catalogLink != null) catalogLink.setVisibility(View.VISIBLE);

        // The shared bottom island stays on screen while the wall scrolls.
        BottomIsland.attach(this, BottomIsland.TAB_WALL);
    }

    @Override protected void onStart() {
        super.onStart();
        try { XmppManager.get(this).addListener(this); } catch (Throwable ignored) {}
    }

    @Override protected void onStop() {
        try { XmppManager.get(this).removeListener(this); } catch (Throwable ignored) {}
        super.onStop();
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
        BottomIsland.updateBadges(this);
    }

    // Live updates: a new channel post lands on the wall without reopening it.
    @Override public void onConnected(String ownBareJid) {}
    @Override public void onDisconnected(String reason) {}
    @Override public void onKeyUpdate(String peer) {}
    @Override public void onError(String message) {}
    @Override public void onMessage(Msg msg) {
        if (msg == null || msg.peer == null) return;
        if (!ChatStore.isChannel(msg.peer)) return;
        runOnUiThread(this::refresh);
    }

    // ------------------------------------------------------------ feed

    private void refresh() {
        if (adapter == null) return;
        Set<String> hidden = WallPrefs.hiddenChannels(this);
        boolean onlyArticles = WallPrefs.onlyArticles(this);
        boolean newestFirst = WallPrefs.newestFirst(this);

        List<Msg> posts = new ArrayList<>();
        for (Conversation c : ChatStore.conversations()) {
            if (c == null || c.peer == null) continue;
            if (!ChatStore.isChannel(c.peer)) continue;
            if (hidden.contains(c.peer)) continue;
            List<Msg> msgs = ChatStore.messagesFor(c.peer);
            if (msgs == null) continue;
            for (Msg m : msgs) {
                if (m == null || m.deletedForAll) continue;
                if (onlyArticles && !Article.isArticle(m.text)) continue;
                posts.add(m);
            }
        }
        if (newestFirst) {
            posts.sort((a, b) -> Long.compare(b.timestamp, a.timestamp));
        } else {
            posts.sort((a, b) -> Long.compare(a.timestamp, b.timestamp));
        }
        if (posts.size() > MAX_POSTS) posts = new ArrayList<>(posts.subList(0, MAX_POSTS));

        adapter.setItems(posts);
        boolean noPosts = posts.isEmpty();
        empty.setVisibility(noPosts ? View.VISIBLE : View.GONE);
        list.setVisibility(noPosts ? View.GONE : View.VISIBLE);
    }

    /** Open the channel itself and jump to this post. */
    private void openPost(Msg m) {
        if (m == null || m.peer == null) return;
        Intent i = new Intent(this, ChatKitChatActivity.class);
        i.putExtra(ChatKitChatActivity.EXTRA_PEER, m.peer);
        i.putExtra(ChatKitChatActivity.EXTRA_TITLE, XmppManager.displayName(m.peer));
        if (m.id != null) i.putExtra(ChatKitChatActivity.EXTRA_FOCUS_ID, m.id);
        startActivity(i);
    }

    // ------------------------------------------------------------ settings

    private interface Toggle { void onChange(boolean checked); }

    private void showSettings() {
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.island_bg);
        int pad = dp(16);
        root.setPadding(pad, pad, pad, dp(8));

        TextView title = new TextView(this);
        title.setText(R.string.wall_settings_title);
        title.setTextSize(18f);
        title.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        title.setTypeface(null, Typeface.BOLD);
        root.addView(title);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, dp(8), 0, 0);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(body, new ScrollView.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        int maxHeight = getResources().getDisplayMetrics().heightPixels / 2;
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, maxHeight));

        addSwitch(body, R.string.wall_only_articles, WallPrefs.onlyArticles(this),
                on -> WallPrefs.setOnlyArticles(this, on));
        addSwitch(body, R.string.wall_newest_first, WallPrefs.newestFirst(this),
                on -> WallPrefs.setNewestFirst(this, on));

        TextView section = new TextView(this);
        section.setText(R.string.wall_channels_section);
        section.setTextSize(12f);
        section.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        section.setPadding(0, dp(14), 0, dp(2));
        body.addView(section);

        Set<String> hidden = WallPrefs.hiddenChannels(this);
        for (Conversation c : ChatStore.conversations()) {
            if (c == null || c.peer == null || !ChatStore.isChannel(c.peer)) continue;
            String name = c.title;
            if (name == null || name.trim().isEmpty()) name = XmppManager.displayName(c.peer);
            addChannelRow(body, name, !hidden.contains(c.peer),
                    on -> WallPrefs.setHidden(this, c.peer, !on));
        }

        TextView close = new TextView(this);
        close.setText(R.string.wall_settings_close);
        close.setTextSize(14f);
        close.setTypeface(null, Typeface.BOLD);
        close.setTextColor(ContextCompat.getColor(this, R.color.hg_primary_text));
        close.setPadding(0, dp(12), 0, dp(8));
        close.setGravity(android.view.Gravity.END);
        close.setOnClickListener(v -> {
            dlg.dismiss();
            recreate();
        });
        root.addView(close);

        dlg.setContentView(root);
        Window win = dlg.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams attrs = win.getAttributes();
            attrs.dimAmount = 0.55f;
            attrs.width = WindowManager.LayoutParams.MATCH_PARENT;
            win.setAttributes(attrs);
        }
        dlg.setOnDismissListener(d -> refresh());
        dlg.show();
    }

    private void addSwitch(LinearLayout parent, int labelRes, boolean checked, Toggle change) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(6), 0, dp(6));
        TextView label = new TextView(this);
        label.setText(labelRes);
        label.setTextSize(15f);
        label.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        row.addView(label, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Switch toggle = new Switch(this);
        toggle.setChecked(checked);
        toggle.setOnCheckedChangeListener((b, on) -> change.onChange(on));
        row.addView(toggle);
        parent.addView(row);
    }

    private void addChannelRow(LinearLayout parent, String name, boolean visible, Toggle change) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(4));
        TextView label = new TextView(this);
        label.setText(name);
        label.setTextSize(14f);
        label.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        label.setMaxLines(1);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(label, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Switch toggle = new Switch(this);
        toggle.setChecked(visible);
        toggle.setOnCheckedChangeListener((b, on) -> change.onChange(on));
        row.addView(toggle);
        parent.addView(row);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
