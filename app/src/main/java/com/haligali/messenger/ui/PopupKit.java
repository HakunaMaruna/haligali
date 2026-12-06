package com.haligali.messenger.ui;

import android.view.View;

import com.haligali.messenger.R;

/** Wiring helpers shared by the island-style popups and dialogs. */
final class PopupKit {
    private PopupKit() {}

    /** Bind the common X button of a popup layout to the given dismiss action. */
    static void close(View root, Runnable dismiss) {
        if (root == null) return;
        View close = root.findViewById(R.id.menuClose);
        if (close != null) close.setOnClickListener(v -> dismiss.run());
    }
}
