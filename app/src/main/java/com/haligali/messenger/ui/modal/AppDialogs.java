package com.haligali.messenger.ui.modal;

import androidx.appcompat.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.widget.TextView;

import com.haligali.messenger.R;

/** Minimal styling helpers for AlertDialogs to match unified modal style. */
public final class AppDialogs {
    private AppDialogs() {}

    public static AlertDialog.Builder builder(Context c) {
        return new AlertDialog.Builder(c, R.style.ThemeOverlay_HG_AppDialog);
    }

    public static void stylize(AlertDialog dlg) {
        if (dlg == null || dlg.getWindow() == null) return;
        dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
    }

    public static void showStyled(AlertDialog dlg) {
        dlg.show();
        stylize(dlg);
        // tint buttons brand/danger by text heuristic not needed; default accent is brand
    }
}
