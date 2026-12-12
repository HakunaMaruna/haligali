package com.haligali.messenger.ui;

import androidx.appcompat.app.AppCompatActivity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import com.haligali.messenger.R;
import com.haligali.messenger.XmppDefaults;
import com.haligali.messenger.XmppManager;

import java.util.Locale;

public class RegisterActivity extends AppCompatActivity {

    private EditText username, password, password2;
    private Button register;
    private TextView status;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);
        HydraBrandView brand = findViewById(R.id.hydraBrand);
        brand.setStaticMode(true);
        brand.setEmbeddedMode(true);

        username = findViewById(R.id.username);
        password = findViewById(R.id.password);
        password2 = findViewById(R.id.password2);
        register = findViewById(R.id.register);
        status = findViewById(R.id.status);
        TextView serverNotice = findViewById(R.id.serverNotice);

        serverNotice.setText(getString(R.string.register_server_notice,
                XmppDefaults.XMPP_HOST, XmppDefaults.XMPP_DOMAIN));

        register.setOnClickListener(v -> doRegister());
    }

    private void doRegister() {
        String user = stripDomain(username.getText().toString().trim()).toLowerCase(Locale.ROOT);
        String pass = password.getText().toString();
        String pass2 = password2.getText().toString();

        String err = validateUsername(user);
        if (err != null) { toast(err); status.setText(err); return; }
        if (pass.isEmpty()) { toast(getString(R.string.err_fields)); return; }
        if (pass.length() < 6) { String m = getString(R.string.err_password_short); toast(m); status.setText(m); return; }
        if (!pass.equals(pass2)) { toast(getString(R.string.err_password_match)); return; }

        register.setEnabled(false);
        status.setText(getString(R.string.working));

        // built-in server; user creates only the part before '@'
        XmppManager.get(this).register(user, pass, (ok, error) -> ui.post(() -> {
            register.setEnabled(true);
            if (ok) {
                Intent i = new Intent(this, ChatsActivity.class);
                i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(i);
                finish();
            } else {
                String msg;
                String e = error == null ? "" : error.toLowerCase(Locale.ROOT);
                if (e.contains("conflict") || e.contains("409") || e.contains("already") || e.contains("exists") || e.contains("not-acceptable")) {
                    msg = getString(R.string.err_login_taken);
                } else if ("XEP-0077".equals(error)) {
                    msg = getString(R.string.err_no_server_reg);
                } else {
                    msg = getString(R.string.err_register, error == null ? "?" : error);
                }
                status.setText(msg);
            }
        }));
    }

    private String validateUsername(String user) {
        if (user == null || user.trim().isEmpty()) return getString(R.string.err_username_empty);
        String u = com.haligali.messenger.util.Usernames.normalize(user);
        // The _bot suffix is reserved for BotFather-issued bot accounts.
        if (u.endsWith("_bot")) return getString(R.string.err_username_bot_suffix);
        if (u.length() < 3) return getString(R.string.err_username_short);
        if (u.length() > 30) return getString(R.string.err_username_long);
        if (!u.matches("[a-z0-9_]+")) return getString(R.string.err_username_chars);
        if (!u.matches("[a-z][a-z0-9_]*")) return getString(R.string.err_username_start);
        if (com.haligali.messenger.util.Usernames.isReserved(u)) return getString(R.string.err_username_reserved);
        return null;
    }

    private static String stripDomain(String s) {
        int at = s.indexOf('@');
        return at >= 0 ? s.substring(0, at) : s;
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
