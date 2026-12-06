package com.haligali.messenger.ui;

import android.view.View;

import com.haligali.messenger.R;

/** Wiring helpers shared by the island-style popups and dialogs. */
final class PopupKit {
    private PopupKit() {}

    /**
     * Bind the common X button and give the popup the animated neon rim.
     * Every island-style menu calls this, so the whole app gets the same look.
     */
    static void close(View root, Runnable dismiss) {
        if (root == null) return;
        applyNeon(root);
        View close = root.findViewById(R.id.menuClose);
        if (close != null) close.setOnClickListener(v -> dismiss.run());
    }

    /** Replace the flat island background with a rounded sheet + running neon edge. */
    static void applyNeon(View root) {
        try {
            if (root.getBackground() instanceof NeonBorderDrawable) return;
            root.setBackground(new NeonBorderDrawable(root.getContext()));
        } catch (Throwable ignored) {
            // A missing resource must never break opening a menu.
        }
    }
}
