package com.haligali.messenger.pet;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.haligali.messenger.R;

import java.util.Calendar;

/** Quiet, at-most-twice-a-day pet reminders. Triggered on app foreground, no background alarms. */
public final class PetNotifier {
    private static final String CHANNEL = "hg_island_pet";
    private static final int ID = 4242;

    private PetNotifier() {}

    public static void init(Context c) {
        if (!PetStore.featureOn()) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            NotificationChannel ch = new NotificationChannel(CHANNEL,
                    c.getString(R.string.pet_notify_channel), NotificationManager.IMPORTANCE_LOW);
            ch.setDescription(c.getString(R.string.pet_notify_channel_desc));
            ch.enableVibration(false);
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
        }
    }

    public static void maybeNotify(Context c) {
        if (!PetStore.isEnabled(c)) return;
        PetState s = PetStore.load(c);
        if (!s.notificationsEnabled) return;

        long now = System.currentTimeMillis();
        long today = PetRules.dayIndex(now);
        if (s.lastNotifyDayMs != today) s.notifiesToday = 0; // new day

        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (!PetRules.canNotify(hour, today, s.lastNotifyDayMs, s.notifiesToday)) return;
        if (dnd(c)) return;

        PetRules.Status st = PetRules.status(s, now, hour, false);
        if (!PetRules.needsAttention(st)) return;

        String title = s.name;
        String text = c.getString(st == PetRules.Status.SLEEPING ? R.string.pet_notify_sleep
                : st == PetRules.Status.SAD ? R.string.pet_notify_sad
                : R.string.pet_notify_hungry, s.name);

        NotificationCompat.Builder b = new NotificationCompat.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_pet_notif)
                .setContentTitle(title)
                .setContentText(text)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setAutoCancel(true)
                .setOngoing(false);
        try {
            NotificationManagerCompat.from(c).notify(ID, b.build());
            s.notifiesToday++;
            s.lastNotifyDayMs = today;
            PetStore.save(c, s);
        } catch (Throwable ignored) {}
    }

    public static boolean dnd(Context c) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            return nm != null && nm.getCurrentInterruptionFilter() != NotificationManager.INTERRUPTION_FILTER_ALL;
        } catch (Throwable t) {
            return false;
        }
    }
}
