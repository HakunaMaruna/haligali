package com.haligali.messenger.ui;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;

import com.haligali.messenger.R;
import com.haligali.messenger.pet.PetBus;
import com.haligali.messenger.pet.PetKind;
import com.haligali.messenger.pet.PetNotifier;
import com.haligali.messenger.pet.PetRules;
import com.haligali.messenger.pet.PetState;
import com.haligali.messenger.pet.PetStore;

import java.util.Calendar;
import java.util.Locale;

/** Settings → "Питомец на островке". Everything here is gated by the build-time feature flag. */
public final class PetSettingsActivity extends AppCompatActivity {

    private SwitchCompat enableSwitch, notifySwitch;
    private EditText nameField;
    private TextView info;
    private PetKind chosen;

    private final ActivityResultLauncher<String> notifyPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    PetState st = PetStore.load(this);
                    st.notificationsEnabled = true;
                    PetStore.save(this, st);
                    notifySwitch.setChecked(true);
                } else {
                    notifySwitch.setChecked(false);
                    Toast.makeText(this, R.string.pet_notify_denied, Toast.LENGTH_SHORT).show();
                }
            });

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!PetStore.featureOn()) { finish(); return; }
        setContentView(R.layout.activity_pet_settings);
        PetNotifier.init(this);

        enableSwitch = findViewById(R.id.petEnableSwitch);
        notifySwitch = findViewById(R.id.petNotifySwitch);
        nameField = findViewById(R.id.petName);
        info = findViewById(R.id.petSettingsInfo);

        final PetState s = PetStore.load(this);
        chosen = s.kind;

        enableSwitch.setChecked(PetStore.isEnabled(this));
        notifySwitch.setChecked(s.notificationsEnabled);
        nameField.setText(s.name);
        checkRadio(s.kind);
        renderInfo(s);

        findViewById(R.id.back).setOnClickListener(v -> finish());
        enableSwitch.setOnCheckedChangeListener((b, on) -> {
            PetStore.setEnabled(this, on);
            PetBus.settingsChanged();
            if (on) PetNotifier.init(this);
        });
        ((RadioGroup) findViewById(R.id.petKindGroup)).setOnCheckedChangeListener((g, id) -> {
            if (id == R.id.petKindMeows) chosen = PetKind.MEOWS;
            else if (id == R.id.petKindSpark) chosen = PetKind.SPARK;
            else if (id == R.id.petKindPuffy) chosen = PetKind.PUFFY;
        });
        nameField.setOnFocusChangeListener((v, focused) -> {
            if (!focused) { PetStore.rename(this, nameField.getText().toString()); PetBus.settingsChanged(); }
        });
        ((Button) findViewById(R.id.petChange)).setOnClickListener(v -> confirmChange());
        notifySwitch.setOnCheckedChangeListener((b, on) -> {
            PetState st = PetStore.load(this);
            st.notificationsEnabled = on;
            PetStore.save(this, st);
            if (on && Build.VERSION.SDK_INT >= 33
                    && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                notifySwitch.setChecked(false);
                notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
            }
        });
    }

    private void confirmChange() {
        String name = nameField.getText().toString();
        com.haligali.messenger.ui.modal.AppDialogs.builder(this)
                .setTitle(R.string.pet_change_title)
                .setMessage(R.string.pet_change_message)
                .setPositiveButton(R.string.pet_change, (d, w) -> {
                    PetState fresh = PetStore.changePet(this, chosen, name);
                    renderInfo(fresh);
                    PetBus.settingsChanged();
                    Toast.makeText(this, R.string.pet_changed, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void checkRadio(PetKind kind) {
        int id = kind == PetKind.SPARK ? R.id.petKindSpark
                : kind == PetKind.PUFFY ? R.id.petKindPuffy : R.id.petKindMeows;
        ((RadioButton) findViewById(id)).setChecked(true);
    }

    private void renderInfo(PetState s) {
        boolean ru = Locale.getDefault().getLanguage().startsWith("ru");
        String accessory = PetRules.accessoryName(s.accessory, ru);
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(s.lastActionMs > 0 ? s.lastActionMs : System.currentTimeMillis());
        String last = String.format(Locale.US, "%02d:%02d", cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE));
        info.setText(getString(R.string.pet_settings_info, s.kind.displayName(ru), s.daysTogether,
                accessory.isEmpty() ? getString(R.string.pet_no_accessory) : accessory, last));
    }
}
