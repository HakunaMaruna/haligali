package com.haligali.messenger.ui;

import android.app.Activity;
import android.content.Intent;
import android.view.View;

import com.haligali.messenger.R;

/** Shared bottom "island" nav. Call {@link #attach} from any tab activity. */
public final class BottomIsland {

    public static final int TAB_WALL = 0;
    public static final int TAB_CHATS = 1;
    public static final int TAB_SHOP = 2;
    public static final int TAB_SETTINGS = 3;

    private BottomIsland() {}

    public static void attach(final Activity a, int selectedTab) {
        View root = a.findViewById(android.R.id.content);
        if (root == null) return;
        set(root, R.id.tabWall, () -> open(a, WallActivity.class), selectedTab == TAB_WALL);
        set(root, R.id.tabChats, () -> open(a, ChatsActivity.class), selectedTab == TAB_CHATS);
        set(root, R.id.tabShop, () -> open(a, ShopsActivity.class), selectedTab == TAB_SHOP);
        set(root, R.id.tabSettings, () -> open(a, SettingsActivity.class), selectedTab == TAB_SETTINGS);
    }

    private static void set(View root, int id, Runnable action, boolean selected) {
        View v = root.findViewById(id);
        if (v == null) return;
        v.setOnClickListener(view -> action.run());
        v.setAlpha(selected ? 1.0f : 0.6f);
    }

    private static void open(Activity a, Class<? extends Activity> target) {
        if (a.getClass().equals(target)) return; // already here
        Intent i = new Intent(a, target);
        i.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        a.startActivity(i);
    }
}
