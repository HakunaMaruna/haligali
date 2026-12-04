package com.haligali.messenger.ui;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;

import com.haligali.messenger.R;

/** Shared bottom "island" nav. Call {@link #attach} from any tab activity. */
public final class BottomIsland {

    public static final int TAB_WALL = 0;
    public static final int TAB_CHATS = 1;
    public static final int TAB_SHOP = 2;
    public static final int TAB_SETTINGS = 3;

    private BottomIsland() {}

    public static void updateBadges(Activity a) {
        View root = a.findViewById(android.R.id.content);
        if (root != null) applyBadges(root);
    }

    public static void attach(final Activity a, int selectedTab) {
        View root = a.findViewById(android.R.id.content);
        if (root == null) return;
        // apply selected icon pack to nav icons
        setIcon(root, R.id.icWall, com.haligali.messenger.util.IconPack.navWall(a));
        setIcon(root, R.id.icChats, com.haligali.messenger.util.IconPack.navChats(a));
        setIcon(root, R.id.icShopTab, com.haligali.messenger.util.IconPack.navShop(a));
        setIcon(root, R.id.icSettings, com.haligali.messenger.util.IconPack.navSettings(a));
        setIcon(root, R.id.back, com.haligali.messenger.util.IconPack.back(a));

        set(root, R.id.tabWall, () -> open(a, WallActivity.class), selectedTab == TAB_WALL);
        set(root, R.id.tabChats, () -> open(a, ChatsActivity.class), selectedTab == TAB_CHATS);
        set(root, R.id.tabShop, () -> open(a, ShopsActivity.class), selectedTab == TAB_SHOP);
        set(root, R.id.tabSettings, () -> open(a, SettingsActivity.class), selectedTab == TAB_SETTINGS);

        int selectedIconId = selectedTab == TAB_WALL ? R.id.icWall
                : selectedTab == TAB_CHATS ? R.id.icChats
                : selectedTab == TAB_SHOP ? R.id.icShopTab
                : R.id.icSettings;
        pulse(root, selectedIconId);
        applyBadges(root);
    }

    private static void set(View root, int id, Runnable action, boolean selected) {
        View v = root.findViewById(id);
        if (v == null) return;
        v.setOnClickListener(view -> action.run());
        v.setAlpha(selected ? 1.0f : 0.55f);
    }

    private static void setIcon(View root, int id, int drawableId) {
        if (drawableId == 0) return;
        View v = root.findViewById(id);
        if (v instanceof android.widget.ImageView) ((android.widget.ImageView) v).setImageResource(drawableId);
    }

    private static void applyBadges(View root) {
        int total = com.haligali.messenger.data.ChatStore.totalUnread();
        // show total on chats tab
        setBadge(root, R.id.badgeChats, total);
        // mention indicator: any chat mention
        boolean anyMention = false;
        for (com.haligali.messenger.model.Conversation c : com.haligali.messenger.data.ChatStore.conversations()) {
            if (com.haligali.messenger.data.ChatStore.hasMention(c.peer)) { anyMention = true; break; }
        }
        View m = root.findViewById(R.id.badgeChatsMention);
        if (m != null) m.setVisibility(anyMention && total > 0 ? View.VISIBLE : View.GONE);

        // shop badge: unread from SHOP-type threads
        int shopUnread = 0;
        for (com.haligali.messenger.model.Conversation c : com.haligali.messenger.data.ChatStore.conversations()) {
            if (c.isShop) shopUnread += com.haligali.messenger.data.ChatStore.unreadCount(c.peer);
        }
        setBadge(root, R.id.badgeShop, shopUnread);
    }

    private static void setBadge(View root, int id, int count) {
        View v = root.findViewById(id);
        if (!(v instanceof android.widget.TextView)) return;
        android.widget.TextView tv = (android.widget.TextView) v;
        if (count > 0) {
            tv.setVisibility(View.VISIBLE);
            tv.setText(count > 99 ? "99+" : String.valueOf(count));
        } else {
            tv.setVisibility(View.GONE);
        }
    }

    private static void pulse(View root, int iconId) {
        View v = root.findViewById(iconId);
        if (v == null) return;
        ObjectAnimator anim = ObjectAnimator.ofPropertyValuesHolder(v,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.18f, 1f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.18f, 1f));
        anim.setDuration(900);
        anim.setRepeatCount(ObjectAnimator.INFINITE);
        anim.setInterpolator(new AccelerateDecelerateInterpolator());
        anim.start();
    }

    private static void open(Activity a, Class<? extends Activity> target) {
        if (a.getClass().equals(target)) return; // already here
        Intent i = new Intent(a, target);
        i.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        a.startActivity(i);
    }
}
