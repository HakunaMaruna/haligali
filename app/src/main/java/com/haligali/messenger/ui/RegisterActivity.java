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

public class RegisterActivity extends AppCompatActivity {

    private EditText username, password, password2;
    private Button register;
    private TextView status;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);

        username = findViewById(R.id.username);
        password = findViewById(R.id.password);
        password2 = findViewById(R.id.password2);
        register = findViewById(R.id.register);
        status = findViewById(R.id.status);
        TextView serverNotice = findViewById(R.id.serverNotice);

        serverNotice.setText("Встроенный сервер: " + XmppDefaults.XMPP_DOMAIN + ". JID = логин@" + XmppDefaults.XMPP_DOMAIN + ".");

        register.setOnClickListener(v -> doRegister());
    }

    private void doRegister() {
        String user = stripDomain(username.getText().toString().trim());
        String pass = password.getText().toString();
        String pass2 = password2.getText().toString();

        if (user.isEmpty() || pass.isEmpty()) { toast(getString(R.string.err_fields)); return; }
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
                String msg = "XEP-0077".equals(error)
                        ? getString(R.string.err_no_server_reg)
                        : getString(R.string.err_register, error == null ? "?" : error);
                status.setText(msg);
            }
        }));
    }

    private static String stripDomain(String s) {
        int at = s.indexOf('@');
        return at >= 0 ? s.substring(0, at) : s;
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
