package com.haligali.messenger.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.haligali.messenger.R;
import com.haligali.messenger.XmppManager;
import com.haligali.messenger.data.ChatStore;
import com.haligali.messenger.model.Msg;
import com.haligali.messenger.util.ChannelSettings;
import com.haligali.messenger.util.DiagLog;

import java.util.List;

/**
 * Comments under one channel post. Comments are stored as replies in the
 * channel's unmoderated discussion room, filtered here by the post id.
 */
public class ChannelCommentsActivity extends AppCompatActivity implements ChatStore.StoreListener {
    public static final String EXTRA_CHANNEL = "channelJid";
    public static final String EXTRA_POST_ID = "postId";
    public static final String EXTRA_POST_PREVIEW = "postPreview";
    public static final String EXTRA_TITLE = "title";

    private String channelJid;
    private String postId;
    private String postPreview;
    private String discussionJid;

    private RecyclerView list;
    private TextView empty;
    private RichEditText input;
    private ImageButton sendBtn;
    private View composer;
    private MessageAdapter adapter;
    private int lastCount = -1;

    public static Intent intentFor(Context ctx, Msg post, String preview) {
        Intent i = new Intent(ctx, ChannelCommentsActivity.class);
        if (post != null) {
            i.putExtra(EXTRA_CHANNEL, post.peer);
            i.putExtra(EXTRA_POST_ID, post.id);
            i.putExtra(EXTRA_TITLE, XmppManager.displayName(post.peer));
        }
        i.putExtra(EXTRA_POST_PREVIEW, preview == null ? "" : preview);
        return i;
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ChatStore.init(this);
        setContentView(R.layout.activity_channel_comments);

        channelJid = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_CHANNEL);
        postId = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_POST_ID);
        postPreview = getIntent() == null ? "" : getIntent().getStringExtra(EXTRA_POST_PREVIEW);
        String title = getIntent() == null ? "" : getIntent().getStringExtra(EXTRA_TITLE);
        if (channelJid == null || channelJid.isEmpty() || postId == null || postId.isEmpty()) {
            finish();
            return;
        }
        discussionJid = ChannelSettings.discussionJid(channelJid);
        if (title == null || title.isEmpty()) title = XmppManager.displayName(channelJid);
        final String roomTitle = getString(R.string.channel_comments_room_title, title);
        ChatStore.ensureThread(discussionJid, roomTitle, com.haligali.messenger.model.ChatType.GROUP);

        findViewById(R.id.back).setOnClickListener(v -> finish());
        TextView subtitle = findViewById(R.id.commentsSubtitle);
        if (subtitle != null) subtitle.setText(title);

        TextView preview = findViewById(R.id.postPreview);
        String plainPreview = plainPreview(postPreview);
        if (preview != null) {
            preview.setVisibility(plainPreview.isEmpty() ? View.GONE : View.VISIBLE);
            preview.setText(plainPreview);
        }

        list = findViewById(R.id.commentsList);
        empty = findViewById(R.id.commentsEmpty);
        input = findViewById(R.id.commentInput);
        sendBtn = findViewById(R.id.commentSend);
        composer = findViewById(R.id.commentComposer);

        LinearLayoutManager lm = new LinearLayoutManager(this);
        lm.setStackFromEnd(true);
        list.setLayoutManager(lm);
        list.setItemAnimator(null);
        adapter = new MessageAdapter();
        adapter.setCommentsMode(true);
        list.setAdapter(adapter);

        RichTextPanel.attach(findViewById(android.R.id.content), input);
        if (sendBtn != null) sendBtn.setOnClickListener(v -> sendComment());

        // Join/create the discussion room off the UI thread, then pull archive.
        new Thread(() -> {
            boolean ok = false;
            try { ok = XmppManager.get(this).ensureDiscussionRoom(channelJid); } catch (Throwable ignored) {}
            if (ok) {
                try { XmppManager.get(this).syncArchiveNow(); } catch (Throwable ignored) {}
            }
            runOnUiThread(this::refresh);
        }, "comment-room").start();

        refresh();
    }

    private static String plainPreview(String raw) {
        if (raw == null) return "";
        String text = raw;
        int sep = text.indexOf('\u241F');
        if (sep < 0) sep = text.indexOf('\u001F');
        if (sep >= 0) text = text.substring(sep + 1);
        text = RichText.toPlain(text).replace('\n', ' ').trim();
        if (text.length() > 220) text = text.substring(0, 220) + "…";
        return text;
    }

    private void sendComment() {
        if (input == null) return;
        String plain = input.getText() == null ? "" : input.getText().toString().trim();
        if (plain.isEmpty()) return;
        if (!ChannelSettings.commentsEnabled(this, channelJid)) {
            Toast.makeText(this, R.string.channel_comments_disabled, Toast.LENGTH_SHORT).show();
            return;
        }
        String text = RichText.toHtml(input.getText()).trim();
        if (text.isEmpty()) text = plain;
        final String msgText = text;
        input.setText("");
        new Thread(() -> {
            boolean ok = false;
            try { ok = XmppManager.get(this).sendChannelComment(channelJid, postId, postPreview, msgText); }
            catch (Throwable t) { DiagLog.w("COMMENT", "send failed: " + t); }
            final boolean done = ok;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (!done) {
                    if (input != null && input.getText().toString().trim().isEmpty()) {
                        input.setText(RichText.fromHtml(msgText));
                        input.setSelection(input.getText().length());
                    }
                    Toast.makeText(this, R.string.channel_comment_send_failed, Toast.LENGTH_LONG).show();
                }
                refresh();
            });
        }, "send-comment").start();
    }

    private void refresh() {
        if (adapter == null || discussionJid == null) return;
        boolean enabled = ChannelSettings.commentsEnabled(this, channelJid);
        if (composer != null) {
            composer.setVisibility(enabled ? View.VISIBLE : View.GONE);
        }
        if (input != null) input.setEnabled(enabled);
        if (sendBtn != null) {
            sendBtn.setEnabled(enabled);
            sendBtn.setAlpha(enabled ? 1f : 0.4f);
        }
        List<Msg> comments = ChatStore.messagesForReply(discussionJid, postId);
        adapter.setItems(comments);
        boolean noComments = comments.isEmpty();
        if (empty != null) {
            empty.setVisibility(noComments ? View.VISIBLE : View.GONE);
            empty.setText(enabled ? R.string.channel_comments_empty : R.string.channel_comments_disabled);
        }
        if (list != null) {
            list.setVisibility(noComments ? View.GONE : View.VISIBLE);
            if (!comments.isEmpty() && (lastCount < 0 || comments.size() != lastCount)) {
                list.scrollToPosition(comments.size() - 1);
            }
        }
        lastCount = comments.size();
    }

    @Override protected void onResume() {
        super.onResume();
        ChatStore.add(this);
        refresh();
    }

    @Override protected void onPause() {
        ChatStore.remove(this);
        super.onPause();
    }

    @Override public void onStoreChanged() {
        try { runOnUiThread(this::refresh); } catch (Throwable ignored) {}
    }
}
