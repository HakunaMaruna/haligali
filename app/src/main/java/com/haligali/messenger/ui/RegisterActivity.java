package com.haligali.messenger.ui;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import com.haligali.messenger.R;
import com.haligali.messenger.XmppManager;

public class RegisterActivity extends Activity {

    private EditText server, host, port, username, password, password2;
    private Button register;
    private TextView status;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);

        server = findViewById(R.id.server);
        host = findViewById(R.id.host);
        port = findViewById(R.id.port);
        username = findViewById(R.id.username);
        password = findViewById(R.id.password);
        password2 = findViewById(R.id.password2);
        register = findViewById(R.id.register);
        status = findViewById(R.id.status);

        server.setText(getIntent().getStringExtra("server"));
        host.setText(getIntent().getStringExtra("host"));
        String p = getIntent().getStringExtra("port");
        if (p != null && !p.isEmpty()) port.setText(p);

        register.setOnClickListener(v -> doRegister());
    }

    private void doRegister() {
        String domain = server.getText().toString().trim();
        String hostName = host.getText().toString().trim();
        String user = username.getText().toString().trim();
        String pass = password.getText().toString();
        String pass2 = password2.getText().toString();
        int p;
        try { p = Integer.parseInt(port.getText().toString().trim()); } catch (Exception e) { p = 5222; }

        if (domain.isEmpty()) domain = hostName;
        if (hostName.isEmpty()) hostName = domain;

        if (domain.isEmpty() || user.isEmpty() || pass.isEmpty()) { toast(getString(R.string.err_fields)); return; }
        if (!pass.equals(pass2)) { toast(getString(R.string.err_password_match)); return; }

        register.setEnabled(false);
        status.setText(getString(R.string.working));

        XmppManager.get(this).register(hostName, p, domain, user, pass, "haligali-android",
                (ok, error) -> ui.post(() -> {
                    register.setEnabled(true);
                    if (ok) {
                        Intent i = new Intent(this, ChatsActivity.class);
                        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                        startActivity(i);
                        finish();
                    } else {
                        String msg = "XEP-0077".equals(error)
                                ? getString(R.string.err_no_server_reg)
                                : getString(R.string.err_register, error == null ? "?" : error);
                        status.setText(msg);
                    }
                }));
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
