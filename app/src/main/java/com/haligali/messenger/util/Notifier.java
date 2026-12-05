package com.haligali.messenger.util;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.core.app.NotificationCompat;

import com.haligali.messenger.R;
import com.haligali.messenger.ui.ChatsActivity;

/** Simple incoming-message notifications. */
public final class Notifier {
    private static final String CHANNEL = "hg_messages";
    private static final int ID = 1001;
    private static int nextId = ID;

    private Notifier() {}

    public static void init(Context ctx) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL, "HaliGali",
                        NotificationManager.IMPORTANCE_DEFAULT);
                ch.setDescription("Входящие сообщения");
                nm.createNotificationChannel(ch);
            }
        }
    }

    /** Show a notification for an incoming message, unless that chat is open. */
    public static void show(Context ctx, String peer, String text) {
        try {
            init(ctx);
            String active = com.haligali.messenger.data.ChatStore.getActivePeer();
            if (active != null && active.equalsIgnoreCase(peer)) return;
            Intent intent = new Intent(ctx, ChatsActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(ctx, 0, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                            ? PendingIntent.FLAG_IMMUTABLE : 0));
            String title = com.haligali.messenger.XmppManager.displayName(peer);
            String body = text == null ? "" : text;
            if (body.length() > 120) body = body.substring(0, 120) + "…";
            Notification n = new NotificationCompat.Builder(ctx, CHANNEL)
                    .setSmallIcon(R.drawable.ic_launcher)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .build();
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(nextId++, n);
        } catch (Throwable t) {
            DiagLog.w("NOTIFY", "failed: " + t);
        }
    }
}
