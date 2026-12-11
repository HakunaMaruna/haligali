package com.haligali.messenger.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.haligali.messenger.R;
import com.haligali.messenger.XmppManager;
import com.haligali.messenger.util.ChannelInviteStore;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Searchable members page for a room (settings inline list does not scale). */
public class RoomMembersActivity extends AppCompatActivity {
    public static final String EXTRA_ROOM = "room";

    private String roomJid;
    private boolean isMgr;
    private final List<String> all = new ArrayList<>();
    private final List<String> shown = new ArrayList<>();
    private final Set<String> pending = new HashSet<>();
    private MembersAdapter adapter;
    private TextView emptyView;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_room_members);
        roomJid = getIntent() != null ? getIntent().getStringExtra(EXTRA_ROOM) : null;
        findViewById(R.id.back).setOnClickListener(v -> finish());
        emptyView = findViewById(R.id.membersEmpty);

        RecyclerView rv = findViewById(R.id.membersRv);
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new MembersAdapter();
        rv.setAdapter(adapter);

        android.widget.EditText search = findViewById(R.id.memberSearch);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { applyFilter(s == null ? "" : s.toString()); }
            @Override public void afterTextChanged(Editable s) {}
        });

        findViewById(R.id.inviteFriends).setOnClickListener(v -> {
            Intent i = new Intent(this, ChannelSettingsActivity.class);
            i.putExtra(ChannelSettingsActivity.EXTRA_JID, roomJid);
            i.putExtra(ChannelSettingsActivity.EXTRA_INVITE, true);
            startActivity(i);
        });

        load();
    }

    private void load() {
        new Thread(() -> {
            List<String> members = new ArrayList<>();
            Set<String> pend = new HashSet<>();
            boolean mgr = false;
            try {
                XmppManager xmpp = XmppManager.get(this);
                List<String> m = xmpp.channelMembers(roomJid);
                if (m != null) members.addAll(m);
                List<String> p = ChannelInviteStore.sent(this, roomJid);
                if (p != null) for (String j : p) pend.add(j.toLowerCase(Locale.ROOT));
                mgr = xmpp.isRoomManager(roomJid, xmpp.ownBareJid());
            } catch (Throwable ignored) {}
            final List<String> fm = members;
            final Set<String> fp = pend;
            final boolean fmgr = mgr;
            runOnUiThread(() -> {
                isMgr = fmgr;
                all.clear(); all.addAll(fm);
                pending.clear(); pending.addAll(fp);
                applyFilter("");
            });
        }, "room-members").start();
    }

    private void applyFilter(String q) {
        shown.clear();
        String needle = q.trim().toLowerCase(Locale.ROOT);
        for (String jid : all) {
            if (needle.isEmpty()
                    || jid.toLowerCase(Locale.ROOT).contains(needle)
                    || XmppManager.displayName(jid).toLowerCase(Locale.ROOT).contains(needle)) {
                shown.add(jid);
            }
        }
        if (adapter != null) adapter.notifyDataSetChanged();
        if (emptyView != null) emptyView.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void confirmKick(String jid) {
        String own = XmppManager.get(this).ownBareJid();
        if (own != null && own.equalsIgnoreCase(jid)) return;
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setMessage(R.string.room_member_kick_confirm)
                .setPositiveButton(R.string.room_member_kick, (d, w) -> {
                    new Thread(() -> {
                        try { XmppManager.get(this).removeRoomMember(roomJid, jid); } catch (Throwable ignored) {}
                        runOnUiThread(this::load);
                    }, "member-kick").start();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private class MembersAdapter extends RecyclerView.Adapter<MembersAdapter.Holder> {
        @Override public Holder onCreateViewHolder(ViewGroup parent, int vt) {
            LinearLayout row = new LinearLayout(RoomMembersActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(dp(16), dp(10), dp(16), dp(10));
            TextView name = new TextView(RoomMembersActivity.this);
            name.setTextColor(getColor(R.color.text_primary));
            name.setTextSize(15);
            TextView mark = new TextView(RoomMembersActivity.this);
            mark.setTextColor(getColor(R.color.hg_accent));
            mark.setTextSize(13);
            row.addView(name);
            row.addView(mark);
            return new Holder(row, name, mark);
        }

        @Override public void onBindViewHolder(Holder h, int pos) {
            final String jid = shown.get(pos);
            h.name.setText(XmppManager.displayName(jid) + "  ·  " + jid);
            boolean waiting = pending.contains(jid.toLowerCase(Locale.ROOT));
            h.mark.setText(waiting ? "  ·  " + getString(R.string.channel_invited) : "");
            h.row.setOnClickListener(isMgr ? v -> confirmKick(jid) : null);
        }

        @Override public int getItemCount() { return shown.size(); }

        class Holder extends RecyclerView.ViewHolder {
            final View row; final TextView name; final TextView mark;
            Holder(View r, TextView n, TextView m) { super(r); row = r; name = n; mark = m; }
        }
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
}
