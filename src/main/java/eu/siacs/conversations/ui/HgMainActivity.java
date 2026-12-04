package eu.siacs.conversations.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;

import eu.siacs.conversations.R;

public class HgMainActivity extends XmppActivity {

    private TextView title;
    private TextView placeholder;
    private ListView conversationList;

    @Override
    protected void refreshUiReal() { }

    @Override
    protected void onBackendConnected() { }

    @Override
    public void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_hg_main);
        title = findViewById(R.id.hg_title);
        placeholder = findViewById(R.id.hg_placeholder);
        conversationList = findViewById(R.id.hg_conversation_list);

        View tabWall = findViewById(R.id.tabWall);
        View tabChats = findViewById(R.id.tabChats);
        View tabShop = findViewById(R.id.tabShop);
        View tabSettings = findViewById(R.id.tabSettings);

        tabWall.setOnClickListener(v -> showTab("Wall", "Лента скоро будет здесь"));
        tabShop.setOnClickListener(v -> showTab("Storefront", "Витрины скоро будут здесь"));
        tabSettings.setOnClickListener(v -> {
            startActivity(new Intent(this, eu.siacs.conversations.ui.activity.SettingsActivity.class));
        });
        tabChats.setOnClickListener(v -> {
            // open Conversations' chat UI (full XMPP features)
            startActivity(new Intent(this, ConversationsActivity.class));
        });

        showTab("Wall", "Лента скоро будет здесь");
    }

    private void showTab(String name, String text) {
        title.setText(name.equals("Wall") ? "HaliGali" : name);
        placeholder.setText(text);
        placeholder.setVisibility(View.VISIBLE);
        conversationList.setVisibility(View.GONE);
    }
}
