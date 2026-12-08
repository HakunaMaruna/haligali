package com.haligali.messenger.ui;

import android.app.Activity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.google.android.material.bottomsheet.BottomSheetDialog;

import com.haligali.messenger.R;
import com.haligali.messenger.pet.Food;
import com.haligali.messenger.pet.PetBus;
import com.haligali.messenger.pet.PetConfig;
import com.haligali.messenger.pet.PetNotifier;
import com.haligali.messenger.pet.PetResult;
import com.haligali.messenger.pet.PetRules;
import com.haligali.messenger.pet.PetState;
import com.haligali.messenger.pet.PetStore;

import java.util.Calendar;
import java.util.Locale;

/** Small bottom sheet on the island: three bars, food choices and care buttons. */
public final class PetCardDialog {
    private PetCardDialog() {}

    public static void show(@NonNull Activity a) {
        if (!PetStore.featureOn() || !PetStore.isEnabled(a)) return;
        final View v = LayoutInflater.from(a).inflate(R.layout.pet_card, null, false);
        final BottomSheetDialog dialog = new BottomSheetDialog(a);
        dialog.setContentView(v);
        try {
            View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) sheet.setBackgroundResource(R.drawable.bg_app_bottom_sheet);
            if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        } catch (Throwable ignored) {}

        final TextView title = v.findViewById(R.id.petCardTitle);
        final TextView subtitle = v.findViewById(R.id.petCardSubtitle);
        final TextView info = v.findViewById(R.id.petCardInfo);
        final ProgressBar hunger = v.findViewById(R.id.petStatHunger);
        final ProgressBar mood = v.findViewById(R.id.petStatMood);
        final ProgressBar energy = v.findViewById(R.id.petStatEnergy);

        final String[] note = {a.getString(R.string.pet_card_welcome)};

        final Runnable render = () -> {
            PetState s = PetStore.load(a);
            int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            PetRules.Status st = PetRules.status(s, System.currentTimeMillis(), hour, PetNotifier.dnd(a));
            boolean ru = Locale.getDefault().getLanguage().startsWith("ru");
            title.setText(s.name + " · " + s.kind.displayName(ru));
            String accessory = PetRules.accessoryName(s.accessory, ru);
            subtitle.setText(statusLine(a, st) + " · " + a.getString(R.string.pet_days, s.daysTogether)
                    + (accessory.isEmpty() ? "" : " · " + accessory));
            hunger.setProgress(s.hunger);
            mood.setProgress(s.mood);
            energy.setProgress(s.energy);
            info.setText(note[0]);
        };

        v.findViewById(R.id.petFoodApple).setOnClickListener(x -> apply(a, render, note, Food.APPLE));
        v.findViewById(R.id.petFoodFish).setOnClickListener(x -> apply(a, render, note, Food.FISH));
        v.findViewById(R.id.petFoodCake).setOnClickListener(x -> apply(a, render, note, Food.CAKE));
        v.findViewById(R.id.petFoodBug).setOnClickListener(x -> apply(a, render, note, Food.BUG));
        ((Button) v.findViewById(R.id.petActionPlay)).setOnClickListener(x -> {
            PetState s = PetStore.load(a);
            PetResult r = PetRules.play(s, System.currentTimeMillis());
            note[0] = resultText(a, r);
            if (r.ok) { PetStore.save(a, s); PetBus.care(); }
            render.run();
        });
        ((Button) v.findViewById(R.id.petActionSleep)).setOnClickListener(x -> {
            PetState s = PetStore.load(a);
            PetResult r = PetRules.sleep(s, System.currentTimeMillis());
            note[0] = resultText(a, r);
            if (r.ok) { PetStore.save(a, s); PetBus.care(); }
            render.run();
        });

        render.run();
        dialog.show();
    }

    private static void apply(Activity a, Runnable render, String[] note, Food food) {
        PetState s = PetStore.load(a);
        PetResult r = PetRules.feed(s, food, System.currentTimeMillis());
        note[0] = resultText(a, r)
                + (r.ok && food == s.kind.favoriteFood ? " " + a.getString(R.string.pet_favorite_hint) : "");
        if (r.ok) { PetStore.save(a, s); PetBus.care(); }
        render.run();
    }

    private static String resultText(Activity a, PetResult r) {
        if (!r.ok) return a.getString(R.string.pet_cooldown, PetRules.formatCooldown(r.cooldownMs));
        switch (r.replyKey) {
            case "favorite": return a.getString(R.string.pet_reply_favorite);
            case "feed": return a.getString(R.string.pet_reply_feed);
            case "play": return a.getString(R.string.pet_reply_play);
            case "sleep": return a.getString(R.string.pet_reply_sleep);
            default: return "";
        }
    }

    private static String statusLine(Activity a, PetRules.Status st) {
        switch (st) {
            case HAPPY: return a.getString(R.string.pet_status_happy);
            case HUNGRY: return a.getString(R.string.pet_status_hungry);
            case SAD: return a.getString(R.string.pet_status_sad);
            case SLEEPING: return a.getString(R.string.pet_status_sleep);
            default: return a.getString(R.string.pet_status_fed);
        }
    }
}
