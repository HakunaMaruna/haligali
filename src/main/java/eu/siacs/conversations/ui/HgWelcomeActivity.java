package eu.siacs.conversations.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import eu.siacs.conversations.BuildConfig;
import eu.siacs.conversations.R;
import eu.siacs.conversations.entities.Account;
import eu.siacs.conversations.xmpp.Jid;

public class HgWelcomeActivity extends XmppActivity {

    private EditText username;
    private EditText password;
    private TextView status;
    private Button loginBtn;
    private Button registerBtn;

    @Override
    protected void refreshUiReal() {
        // no-op
    }

    @Override
    protected void onBackendConnected() {
        // if already has account, go to conversations
        try {
            if (xmppConnectionService != null && xmppConnectionService.getAccounts().size() > 0) {
                startActivity(new Intent(this, ConversationActivity.class));
                finish();
            }
        } catch (Throwable ignored) {}
    }

    @Override
    public void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_hg_welcome);

        username = findViewById(R.id.hg_username);
        password = findViewById(R.id.hg_password);
        status = findViewById(R.id.hg_status);
        loginBtn = findViewById(R.id.hg_login);
        registerBtn = findViewById(R.id.hg_register);

        String preset = BuildConfig.APPLICATION_ID.contains("alice") ? "alice" : (BuildConfig.APPLICATION_ID.contains("bob") ? "bob" : "");
        if (username.getText().toString().isEmpty() && !preset.isEmpty()) username.setText(preset);
        if (password.getText().toString().isEmpty()) password.setText("123456");

        loginBtn.setOnClickListener(v -> submit(false));
        registerBtn.setOnClickListener(v -> submit(true));
    }

    private void submit(boolean register) {
        final String user = username.getText().toString().trim();
        final String pass = password.getText().toString();
        if (user.isEmpty()) { toast("Введите имя пользователя"); return; }
        if (user.contains("@") || user.contains(" ")) { toast("Только имя, без @domain"); return; }
        if (pass.isEmpty()) { toast("Введите пароль"); return; }
        if (xmppConnectionService == null) { toast("Сервис ещё не готов, попробуйте ещё раз"); return; }

        status.setText(register ? "Создаём аккаунт..." : "Входим...");

        try {
            final Jid jid = Jid.of(user, BuildConfig.XMPP_DOMAIN, null);
            Account account = xmppConnectionService.findAccountByJid(jid);
            if (account != null) {
                account.setPassword(pass);
                account.setHostname(BuildConfig.XMPP_HOST);
                account.setPort(BuildConfig.XMPP_PORT);
                account.setOption(Account.OPTION_REGISTER, register);
                account.setOption(Account.OPTION_DISABLED, false);
                xmppConnectionService.updateAccount(account);
            } else {
                account = new Account(jid.asBareJid(), pass);
                account.setHostname(BuildConfig.XMPP_HOST);
                account.setPort(BuildConfig.XMPP_PORT);
                account.setOption(Account.OPTION_REGISTER, register);
                xmppConnectionService.createAccount(account);
            }
            Toast.makeText(this, register ? "Регистрация..." : "Подключение...", Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this, ConversationActivity.class));
            finish();
        } catch (Exception e) {
            status.setText("Ошибка: " + e.getMessage());
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
