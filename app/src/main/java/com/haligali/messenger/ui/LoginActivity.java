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

import com.haligali.messenger.BuildConfig;
import com.haligali.messenger.R;
import com.haligali.messenger.XmppDefaults;
import com.haligali.messenger.XmppManager;

public class LoginActivity extends AppCompatActivity {

    private EditText username, password;
    private Button login;
    private TextView status, register, serverNotice;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);
        HydraBrandView brand = findViewById(R.id.hydraBrand);
        brand.setStaticMode(true);
        brand.setEmbeddedMode(true);

        username = findViewById(R.id.username);
        password = findViewById(R.id.password);
        login = findViewById(R.id.login);
        status = findViewById(R.id.status);
        register = findViewById(R.id.register);
        serverNotice = findViewById(R.id.serverNotice);

        // built-in server: users don't type server details
        serverNotice.setText(getString(R.string.login_server_notice, XmppDefaults.XMPP_DOMAIN));

        XmppManager xmpp = XmppManager.get(this);
        if (xmpp.hasSavedAccount()) {
            username.setText(XmppManager.displayName(xmpp.savedUsername()));
            String savedPw = xmpp.savedPassword();
            if (savedPw != null && !savedPw.isEmpty()) {
                password.setText(savedPw);
                // auto-login
                doLogin();
            }
        } else {
            username.setText(BuildConfig.TEST_USER); // pre-filled test login for the alice/bob test build
            password.setText("123456"); // TEST-ONLY demo password; server account set to match. NOT for production.
        }

        login.setOnClickListener(v -> doLogin());
        register.setOnClickListener(v -> startActivity(new Intent(this, RegisterActivity.class)));
        android.view.View.OnKeyListener enter = (v, keyCode, event) -> {
            if (event.getAction() == android.view.KeyEvent.ACTION_DOWN
                    && (keyCode == android.view.KeyEvent.KEYCODE_ENTER
                        || keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER)) {
                doLogin();
                return true;
            }
            return false;
        };
        username.setOnKeyListener(enter);
        password.setOnKeyListener(enter);
    }

    private void doLogin() {
        String user = stripDomain(username.getText().toString().trim()).toLowerCase(java.util.Locale.ROOT);
        String pass = password.getText().toString();

        if (user.isEmpty() || pass.isEmpty()) { toast(getString(R.string.err_fields)); return; }

        login.setEnabled(false);
        status.setText(getString(R.string.working));

        // built-in server; user gives only the part before '@'
        XmppManager.get(this).connectAndLogin(user, pass, (ok, error) -> ui.post(() -> {
            login.setEnabled(true);
            if (ok) {
                Intent i = new Intent(this, ChatsActivity.class);
                i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(i);
                finish();
            } else {
                status.setText(getString(R.string.err_connect, error == null ? "?" : error));
            }
        }));
    }

    private static String stripDomain(String s) {
        int at = s.indexOf('@');
        return at >= 0 ? s.substring(0, at) : s;
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
