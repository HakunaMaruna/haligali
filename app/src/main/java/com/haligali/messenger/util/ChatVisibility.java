package com.haligali.messenger.util;

import android.content.Context;

import com.haligali.messenger.R;
import com.haligali.messenger.model.ChatType;

/** Public/private pill for channels and group chats. */
public final class ChatVisibility {
    private ChatVisibility() {}

    public static boolean isPublic(Context ctx, String peer) {
        return !ChannelSettings.inviteOnly(ctx, peer);
    }

    public static String label(Context ctx, ChatType type, boolean isPublic) {
        if (type == ChatType.CHANNEL) {
            return ctx.getString(isPublic
                    ? R.string.chat_visibility_public_channel
                    : R.string.chat_visibility_private_channel);
        }
        if (type == ChatType.GROUP) {
            return ctx.getString(isPublic
                    ? R.string.chat_visibility_public_group
                    : R.string.chat_visibility_private_group);
        }
        return "";
    }

    public static void bind(android.widget.TextView badge, Context ctx, String peer, ChatType type) {
        if (badge == null) return;
        if (type != ChatType.CHANNEL && type != ChatType.GROUP) {
            badge.setVisibility(android.view.View.GONE);
            return;
        }
        boolean isPublic = isPublic(ctx, peer);
        badge.setText(label(ctx, type, isPublic));
        badge.setTextColor(ctx.getResources().getColor(isPublic
                ? R.color.hg_chat_badge_public_text
                : R.color.hg_chat_badge_private_text, null));
        badge.setBackgroundResource(isPublic
                ? R.drawable.bg_chat_badge_public
                : R.drawable.bg_chat_badge_private);
        badge.setVisibility(android.view.View.VISIBLE);
    }
}
