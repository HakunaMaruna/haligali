package com.haligali.messenger.ui;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import com.haligali.messenger.R;
import com.haligali.messenger.XmppManager;

public class LoginActivity extends Activity {

    private EditText server, host, username, port, password;
    private Button login;
    private TextView status, register;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);

        server = findViewById(R.id.server);
        host = findViewById(R.id.host);
        username = findViewById(R.id.username);
        port = findViewById(R.id.port);
        password = findViewById(R.id.password);
        login = findViewById(R.id.login);
        status = findViewById(R.id.status);
        register = findViewById(R.id.register);

        XmppManager xmpp = XmppManager.get(this);
        if (xmpp.hasSavedAccount()) {
            server.setText(xmpp.savedDomain());
            host.setText(xmpp.savedHost());
            username.setText(xmpp.savedUsername());
            port.setText(String.valueOf(xmpp.savedPort()));
        }

        login.setOnClickListener(v -> doLogin());
        register.setOnClickListener(v -> {
            Intent i = new Intent(this, RegisterActivity.class);
            i.putExtra("server", server.getText().toString());
            i.putExtra("host", host.getText().toString());
            i.putExtra("port", port.getText().toString());
            startActivity(i);
        });
    }

    private void doLogin() {
        String domain = server.getText().toString().trim();
        String hostName = host.getText().toString().trim();
        String user = username.getText().toString().trim();
        String pass = password.getText().toString();
        int p;
        try { p = Integer.parseInt(port.getText().toString().trim()); } catch (Exception e) { p = 5222; }

        if (domain.isEmpty()) domain = hostName;
        if (hostName.isEmpty()) hostName = domain;

        if (domain.isEmpty() || user.isEmpty() || pass.isEmpty()) {
            toast(getString(R.string.err_fields));
            return;
        }

        login.setEnabled(false);
        status.setText(getString(R.string.working));

        XmppManager.get(this).connectAndLogin(hostName, p, domain, user, pass, "haligali-android",
                (ok, error) -> ui.post(() -> {
                    login.setEnabled(true);
                    if (ok) {
                        Intent i = new Intent(this, ChatsActivity.class);
                        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                        startActivity(i);
                        finish();
                    } else {
                        status.setText(getString(R.string.err_connect, friendly(error)));
                    }
                }));
    }

    private String friendly(String e) {
        return e == null ? "?" : e;
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
