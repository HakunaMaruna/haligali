package com.haligali.messenger.ui;

import android.os.Bundle;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import com.haligali.messenger.R;
import com.haligali.messenger.XmppManager;
import com.haligali.messenger.util.ThemePrefs;

public class SettingsActivity extends AppCompatActivity {
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        XmppManager x = XmppManager.get(this);
        ((TextView) findViewById(R.id.me)).setText(getString(R.string.my_jid, XmppManager.displayName(x.ownBareJid())));

        SwitchCompat noir = findViewById(R.id.noirSwitch);
        noir.setChecked(ThemePrefs.isNoir(this));
        noir.setOnCheckedChangeListener((b, checked) -> { ThemePrefs.setNoir(this, checked); recreate(); });


        findViewById(R.id.back).setOnClickListener(v -> finish());
        BottomIsland.attach(this, BottomIsland.TAB_SETTINGS);
    }

    @Override protected void onResume() {
        super.onResume();
        BottomIsland.updateBadges(this);
    }
}
