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
    private int savedScrollPos = -1;
    private int savedScrollOffset = 0;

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
        adapter.setActionListener(new MessageAdapter.ActionListener() {
            @Override public void onRetry(com.haligali.messenger.model.Msg msg) {}
            @Override public void onMessageAction(com.haligali.messenger.model.Msg msg) { showMessageActions(msg); }
            @Override public void onReplyJump(String replyToId) {}
            @Override public void onLike(com.haligali.messenger.model.Msg msg, android.view.View anchor) { onQuickLike(msg, anchor); }
            @Override public void onQuickForward(com.haligali.messenger.model.Msg msg) { showForwardPicker(msg); }
        });
        list.setAdapter(adapter);

        android.view.View scrollDown = findViewById(R.id.wallScrollDown);
        if (scrollDown != null) {
            scrollDown.setOnClickListener(v -> {
                if (adapter != null && adapter.getItemCount() > 0)
                    list.smoothScrollToPosition(adapter.getItemCount() - 1);
            });
        }
        list.addOnScrollListener(new androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
            @Override public void onScrolled(androidx.recyclerview.widget.RecyclerView rv, int dx, int dy) {
                if (scrollDown == null) return;
                scrollDown.setVisibility(rv.canScrollVertically(1) ? android.view.View.VISIBLE : android.view.View.GONE);
            }
        });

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
        if (savedScrollPos >= 0) {
            final int pos = savedScrollPos;
            final int off = savedScrollOffset;
            list.post(() -> {
                androidx.recyclerview.widget.LinearLayoutManager lm =
                        (list.getLayoutManager() instanceof androidx.recyclerview.widget.LinearLayoutManager)
                                ? (androidx.recyclerview.widget.LinearLayoutManager) list.getLayoutManager() : null;
                if (lm != null) lm.scrollToPositionWithOffset(pos, off);
            });
        }
    }

    @Override protected void onPause() {
        super.onPause();
        try {
            androidx.recyclerview.widget.LinearLayoutManager lm =
                    (list.getLayoutManager() instanceof androidx.recyclerview.widget.LinearLayoutManager)
                            ? (androidx.recyclerview.widget.LinearLayoutManager) list.getLayoutManager() : null;
            if (lm != null) {
                savedScrollPos = lm.findFirstVisibleItemPosition();
                android.view.View v = lm.findViewByPosition(savedScrollPos);
                savedScrollOffset = (v == null) ? 0 : v.getTop();
            }
        } catch (Throwable ignored) {}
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

    private void onQuickLike(com.haligali.messenger.model.Msg msg, android.view.View anchor) {
        if (msg == null || msg.id == null) return;
        String cur = msg.myReaction == null ? "" : msg.myReaction;
        String neu = "\u2764\uFE0F".equals(cur) ? "" : "\u2764\uFE0F";
        boolean liked = !neu.isEmpty();
        try { com.haligali.messenger.XmppManager.get(this).setMyReaction(msg.peer, msg.id, neu); }
        catch (Throwable t) { msg.liked = liked; }
        if (adapter != null) adapter.refreshLike(msg);
        if (liked) {
            try { new HeartBurstView(this, 0, 0); } catch (Throwable ignored) {}
            try {
                android.view.View root = findViewById(android.R.id.content);
                if (root instanceof android.view.ViewGroup) {
                    android.view.ViewGroup vg = (android.view.ViewGroup) root;
                    int[] rootLoc = new int[2];
                    vg.getLocationInWindow(rootLoc);
                    float cx = vg.getWidth() / 2f;
                    float cy = vg.getHeight() * 0.55f;
                    if (anchor != null && anchor.getWidth() > 0) {
                        int[] aLoc = new int[2];
                        anchor.getLocationInWindow(aLoc);
                        cx = aLoc[0] - rootLoc[0] + anchor.getWidth() / 2f;
                        cy = aLoc[1] - rootLoc[1] + anchor.getHeight() / 2f;
                    }
                    HeartBurstView burst = new HeartBurstView(this, cx, cy);
                    vg.addView(burst, new android.view.ViewGroup.LayoutParams(
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT));
                }
            } catch (Throwable ignored) {}
            try { com.haligali.messenger.util.UiHaptics.longPress(anchor != null ? anchor : list); } catch (Throwable ignored) {}
        }
    }

    private void showMessageActions(com.haligali.messenger.model.Msg msg) {
        if (msg == null) return;
        android.view.View menu = getLayoutInflater().inflate(R.layout.msg_context_menu, null, false);
        final android.widget.PopupWindow popup = new android.widget.PopupWindow(
                menu, android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setElevation(dp(8));
        PopupKit.close(menu, popup::dismiss);
        ReactionPanel.attach(menu, popup, msg, emoji ->
                com.haligali.messenger.XmppManager.get(this).setMyReaction(msg.peer, msg.id, emoji));
        popup.showAtLocation(list, android.view.Gravity.CENTER, 0, 0);

        android.widget.TextView favText = menu.findViewById(R.id.textFavorite);
        boolean fav = com.haligali.messenger.util.ChatFolders.isFavorite(this, msg.id);
        if (favText != null) favText.setText(fav ? R.string.msg_unfavorite : R.string.msg_favorite);

        android.view.View copy = menu.findViewById(R.id.actionCopy);
        if (copy != null) copy.setOnClickListener(v -> {
            popup.dismiss();
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            String clip = msg.text == null ? "" : msg.text;
            if (com.haligali.messenger.util.Article.isArticle(clip)) {
                clip = com.haligali.messenger.util.Article.title(clip) + "\n\n"
                        + com.haligali.messenger.ui.RichText.toPlain(
                                com.haligali.messenger.util.Article.body(clip));
            }
            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("msg", clip));
            android.widget.Toast.makeText(this, R.string.copied, android.widget.Toast.LENGTH_SHORT).show();
        });
        android.view.View favBtn = menu.findViewById(R.id.actionFavorite);
        if (favBtn != null) favBtn.setOnClickListener(v -> {
            popup.dismiss();
            com.haligali.messenger.util.ChatFolders.toggleFavorite(this, msg.id);
            android.widget.Toast.makeText(this, R.string.msg_fav_added, android.widget.Toast.LENGTH_SHORT).show();
        });
        android.view.View open = menu.findViewById(R.id.actionReply);
        if (open != null) {
            // actionReply is a LinearLayout row; relabel its TextView child.
            if (open instanceof android.view.ViewGroup) {
                android.view.ViewGroup row = (android.view.ViewGroup) open;
                for (int i = 0; i < row.getChildCount(); i++) {
                    if (row.getChildAt(i) instanceof android.widget.TextView) {
                        ((android.widget.TextView) row.getChildAt(i)).setText(R.string.profile_open_chat);
                        break;
                    }
                }
            }
            open.setOnClickListener(v -> { popup.dismiss(); openPost(msg); });
        }
        android.view.View fwd = menu.findViewById(R.id.actionForward);
        if (fwd != null) fwd.setOnClickListener(v -> { popup.dismiss(); showForwardPicker(msg); });
        android.view.View pin = menu.findViewById(R.id.actionPin);
        if (pin != null) {
            android.widget.TextView pinText = menu.findViewById(R.id.textPin);
            boolean pinned = com.haligali.messenger.util.PinnedStore.isPinned(this, msg.peer, msg.id);
            if (pinText != null) pinText.setText(pinned ? R.string.msg_unpin : R.string.msg_pin);
            pin.setOnClickListener(v -> {
                popup.dismiss();
                com.haligali.messenger.util.PinnedStore.toggle(this, msg.peer, msg.id);
                android.widget.Toast.makeText(this, R.string.msg_pinned, android.widget.Toast.LENGTH_SHORT).show();
            });
        }
        android.view.View del = menu.findViewById(R.id.actionDelete);
        if (del != null) {
            final android.view.View delRow = del;
            delRow.setVisibility(android.view.View.GONE);
            new Thread(() -> {
                boolean mgr = false;
                try { mgr = XmppManager.get(WallActivity.this).isRoomManager(msg.peer, XmppManager.get(WallActivity.this).ownBareJid()); } catch (Throwable ignored) {}
                final boolean isMgr = mgr;
                WallActivity.this.runOnUiThread(() -> delRow.setVisibility(isMgr ? android.view.View.VISIBLE : android.view.View.GONE));
            }, "wall-delete-gate").start();
        }
        if (del != null) del.setOnClickListener(v -> {
            popup.dismiss();
            com.haligali.messenger.data.ChatStore.deleteMessageLocal(msg.peer, msg.id);
            refresh();
        });
    }

    private void showForwardPicker(com.haligali.messenger.model.Msg msg) {
        java.util.List<com.haligali.messenger.model.Conversation> convs = com.haligali.messenger.data.ChatStore.conversations();
        java.util.ArrayList<com.haligali.messenger.model.Conversation> targets = new java.util.ArrayList<>();
        for (com.haligali.messenger.model.Conversation c : convs) {
            if (c.peer != null && !c.peer.equalsIgnoreCase(msg.peer)) targets.add(c);
        }
        if (targets.isEmpty()) {
            android.widget.Toast.makeText(this, R.string.no_chats, android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        android.view.View menu = getLayoutInflater().inflate(R.layout.dialog_list_menu, null, false);
        final android.widget.PopupWindow popup = new android.widget.PopupWindow(
                menu, menuWidth(), android.view.ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setElevation(dp(8));
        PopupKit.close(menu, popup::dismiss);
        ((android.widget.TextView) menu.findViewById(R.id.menuTitle)).setText(R.string.msg_forward_pick);
        android.widget.LinearLayout items = menu.findViewById(R.id.menuItems);
        for (com.haligali.messenger.model.Conversation c : targets) {
            final com.haligali.messenger.model.Conversation target = c;
            android.widget.TextView row = new android.widget.TextView(this);
            row.setText(c.title != null && !c.title.trim().isEmpty() ? c.title : com.haligali.messenger.XmppManager.displayName(c.peer));
            row.setTextSize(15f);
            row.setTextColor(androidx.core.content.ContextCompat.getColor(this, R.color.text_primary));
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.setOnClickListener(v -> { popup.dismiss(); forwardMessageTo(msg, target.peer); });
            items.addView(row);
        }
        popup.showAtLocation(list, android.view.Gravity.CENTER, 0, 0);
    }

    private void forwardMessageTo(com.haligali.messenger.model.Msg msg, String toPeer) {
        new Thread(() -> {
            try {
                com.haligali.messenger.XmppManager.get(this).sendChannelMessage(toPeer, msg.text == null ? "" : msg.text);
                com.haligali.messenger.XmppManager.get(this).recordRepost(msg.peer, msg.id, toPeer);
            } catch (Throwable ignored) {}
            runOnUiThread(() -> android.widget.Toast.makeText(this, R.string.msg_forwarded, android.widget.Toast.LENGTH_SHORT).show());
        }, "forward-msg").start();
    }

    private int menuWidth() {
        int screenW = getResources().getDisplayMetrics().widthPixels;
        return Math.max(dp(240), Math.min(dp(280), screenW - dp(48)));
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
            attrs.width = Math.min(dp(360), getResources().getDisplayMetrics().widthPixels - dp(48));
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
