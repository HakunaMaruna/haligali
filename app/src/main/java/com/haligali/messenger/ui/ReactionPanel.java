package com.haligali.messenger.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.haligali.messenger.R;
import com.haligali.messenger.model.Msg;

/**
 * Telegram-style reaction bar on top of the long-press message menu:
 * a row of popular emojis plus an expand button that opens the full
 * emoji grid page inside the same popup.
 */
public final class ReactionPanel {

    public interface Pick {
        void onPick(String emoji);
    }

    static final String[] POPULAR = {
            "\uD83D\uDD25", // 🔥
            "\uD83D\uDC4D", // 👍
            "\uD83D\uDC4E", // 👎
            "\u2764\uFE0F", // ❤️
            "\uD83E\uDD70", // 🥰
            "\uD83D\uDC4F", // 👏
            "\uD83D\uDE01", // 😁
    };

    static final String[] ALL = {
            "\uD83D\uDE00", "\uD83D\uDE02", "\uD83D\uDE0D", "\uD83D\uDC4D", "\uD83D\uDD25",
            "\uD83C\uDF89", "\uD83D\uDE2E", "\uD83D\uDE22", "\uD83D\uDE4F", "\u2764\uFE0F",
            "\uD83E\uDD1D", "\uD83D\uDC4C", "\uD83D\uDE0E", "\uD83E\uDD14", "\uD83D\uDC4F",
            "\uD83D\uDC4E", "\uD83D\uDCAF", "\uD83E\uDD70", "\uD83D\uDE18", "\uD83D\uDE1C",
            "\uD83E\uDEE0", "\uD83E\uDD17", "\uD83D\uDE34", "\uD83D\uDE21", "\uD83D\uDE31",
            "\uD83E\uDD73", "\uD83E\uDD29", "\uD83D\uDE07", "\uD83E\uDD2A", "\uD83D\uDE2C",
            "\uD83D\uDE44", "\uD83D\uDE01", "\uD83D\uDE06", "\uD83D\uDE05", "\uD83E\uDD23",
            "\uD83D\uDE0A", "\uD83D\uDE09", "\uD83D\uDE0B", "\uD83D\uDE1B", "\uD83D\uDE1D",
            "\uD83D\uDE0F", "\uD83D\uDE0C", "\uD83D\uDE14", "\uD83D\uDE16", "\uD83E\uDDFA",
            "\uD83D\uDE29", "\uD83E\uDD7A", "\uD83D\uDE33", "\uD83D\uDE25", "\uD83D\uDE24",
            "\uD83D\uDE20", "\uD83D\uDC4B", "\uD83D\uDE4C", "\uD83E\uDEF6", "\u2764\uFE0F\u200D\uD83D\uDD25",
            "\uD83D\uDC94", "\uD83D\uDC99", "\uD83D\uDC9A", "\uD83D\uDDA4", "\uD83C\uDF82",
            "\uD83C\uDF39", "\uD83C\uDF7B", "\u26A1", "\u2728", "\uD83D\uDC40",
            "\uD83D\uDCA5", "\uD83C\uDF1F", "\uD83C\uDF08", "\u2600\uFE0F", "\uD83C\uDF19",
    };

    private ReactionPanel() {}

    private static int dp(Context c, int v) {
        return (int) (v * c.getResources().getDisplayMetrics().density);
    }

    /** Populate the reaction bar + full grid inside an already-inflated menu popup. */
    public static void attach(View menuRoot, final PopupWindow popup, Msg msg, final Pick pick) {
        if (menuRoot == null || popup == null || msg == null || pick == null) return;
        final ViewGroup bar = menuRoot.findViewById(R.id.reactionBar);
        if (bar == null) return;
        final Context ctx = bar.getContext();
        final String mine = msg.myReaction == null ? "" : msg.myReaction;
        bar.removeAllViews();

        for (final String emoji : POPULAR) {
            TextView tv = new TextView(ctx);
            tv.setText(emoji);
            tv.setTextSize(24f);
            tv.setGravity(android.view.Gravity.CENTER);
            tv.setPadding(dp(ctx, 4), dp(ctx, 5), dp(ctx, 4), dp(ctx, 5));
            if (emoji.equals(mine)) {
                tv.setBackgroundResource(R.drawable.bg_reaction_chip_on);
            }
            ViewGroup.MarginLayoutParams lp = new ViewGroup.MarginLayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(ctx, 1));
            tv.setLayoutParams(lp);
            tv.setOnClickListener(v -> {
                pick.onPick(emoji);
                popup.dismiss();
            });
            bar.addView(tv);
        }

        // Expand button: opens/closes the full emoji grid page in the same popup.
        final View gridPage = menuRoot.findViewById(R.id.reactionGridPage);
        final GridLayout grid = menuRoot.findViewById(R.id.reactionGrid);
        TextView expand = new TextView(ctx);
        expand.setText("\u203A"); // ›
        expand.setTextSize(28f);
        expand.setGravity(android.view.Gravity.CENTER);
        expand.setTextColor(ContextCompat.getColor(ctx, R.color.hg_text_3));
        expand.setBackgroundResource(R.drawable.bg_reaction_chip);
        expand.setContentDescription(ctx.getString(R.string.reactions_all));
        expand.setPadding(dp(ctx, 8), dp(ctx, 2), dp(ctx, 8), dp(ctx, 2));
        ViewGroup.MarginLayoutParams elp = new ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.setMarginStart(dp(ctx, 2));
        expand.setLayoutParams(elp);
        expand.setOnClickListener(v -> {
            if (gridPage == null) return;
            boolean opening = gridPage.getVisibility() != View.VISIBLE;
            gridPage.setVisibility(opening ? View.VISIBLE : View.GONE);
            expand.setText(opening ? "\u2039" : "\u203A"); // ‹ / ›
            try { popup.update(); } catch (Throwable ignored) {}
        });
        bar.addView(expand);

        if (grid != null && grid.getChildCount() == 0) {
            for (final String emoji : ALL) {
                TextView tv = new TextView(ctx);
                tv.setText(emoji);
                tv.setTextSize(23f);
                tv.setGravity(android.view.Gravity.CENTER);
                if (emoji.equals(mine)) {
                    tv.setBackgroundResource(R.drawable.bg_reaction_chip_on);
                }
                GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                        GridLayout.spec(GridLayout.UNDEFINED, GridLayout.CENTER),
                        GridLayout.spec(GridLayout.UNDEFINED, GridLayout.CENTER));
                lp.width = dp(ctx, 34);
                lp.height = dp(ctx, 42);
                tv.setLayoutParams(lp);
                tv.setOnClickListener(v -> {
                    pick.onPick(emoji);
                    popup.dismiss();
                });
                grid.addView(tv);
            }
        }
    }
}
