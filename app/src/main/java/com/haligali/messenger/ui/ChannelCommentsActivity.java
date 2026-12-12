package com.haligali.messenger.ui;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.GridLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.haligali.messenger.R;
import com.haligali.messenger.XmppManager;
import com.haligali.messenger.data.ChatStore;
import com.haligali.messenger.model.Msg;
import com.haligali.messenger.util.ChannelSettings;
import com.haligali.messenger.util.DiagLog;
import com.haligali.messenger.util.MediaStore;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Comments under one channel post. Comments are stored as replies in the
 * channel's unmoderated discussion room, filtered here by the post id.
 * The composer supports text/formatting, emojis, media attachments and voice.
 */
public class ChannelCommentsActivity extends AppCompatActivity implements ChatStore.StoreListener {
    public static final String EXTRA_CHANNEL = "channelJid";
    public static final String EXTRA_POST_ID = "postId";
    public static final String EXTRA_POST_PREVIEW = "postPreview";
    public static final String EXTRA_TITLE = "title";
    private static final int REQ_CAMERA_PERM = 4712;

    private String channelJid;
    private String postId;
    private String postPreview;
    private String discussionJid;

    private RecyclerView list;
    private TextView empty;
    private RichEditText input;
    private ImageButton sendBtn;
    private ImageButton emojiBtn;
    private ImageButton attachBtn;
    private View composer;
    private View recordingBar;
    private TextView recordTimerView;
    private MessageAdapter adapter;
    private int lastCount = -1;
    private final Set<String> avatarRequested = new HashSet<>();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private MediaRecorder recorder;
    private File recordFile;
    private boolean recording;
    private long recordStartMs;
    private final List<Integer> recordAmps = new ArrayList<>();
    private Uri pendingCameraUri;
    private final Runnable recordTick = new Runnable() {
        @Override public void run() {
            if (!recording) return;
            long dur = SystemClock.elapsedRealtime() - recordStartMs;
            if (recordTimerView != null) recordTimerView.setText(formatDuration(dur));
            try {
                if (recorder != null) {
                    int amp = recorder.getMaxAmplitude();
                    int level = (int) Math.round(Math.sqrt(Math.min(1.0, amp / 32767.0)) * 100);
                    recordAmps.add(Math.max(0, Math.min(100, level)));
                }
            } catch (Throwable ignored) {}
            ui.postDelayed(this, 200);
        }
    };

    private final ActivityResultLauncher<String> pickImage =
            registerForActivityResult(new ActivityResultContracts.GetContent(),
                    uri -> { if (uri != null) onMediaPicked(uri, MediaStore.KIND_IMAGE); });
    private final ActivityResultLauncher<String> pickVideo =
            registerForActivityResult(new ActivityResultContracts.GetContent(),
                    uri -> { if (uri != null) onMediaPicked(uri, MediaStore.KIND_VIDEO); });
    private final ActivityResultLauncher<String> pickAudio =
            registerForActivityResult(new ActivityResultContracts.GetContent(),
                    uri -> { if (uri != null) onMediaPicked(uri, MediaStore.KIND_AUDIO); });
    private final ActivityResultLauncher<String[]> pickFile =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri == null) return;
                String kind = MediaStore.KIND_FILE;
                try {
                    String mime = getContentResolver().getType(uri);
                    if (mime != null) {
                        if (mime.startsWith("image/")) kind = MediaStore.KIND_IMAGE;
                        else if (mime.startsWith("video/")) kind = MediaStore.KIND_VIDEO;
                        else if (mime.startsWith("audio/")) kind = MediaStore.KIND_AUDIO;
                    }
                } catch (Throwable ignored) {}
                onMediaPicked(uri, kind);
            });
    private final ActivityResultLauncher<Uri> takePhoto =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), ok -> {
                if (ok && pendingCameraUri != null) onMediaPicked(pendingCameraUri, MediaStore.KIND_IMAGE);
            });
    private final ActivityResultLauncher<String> requestAudioPerm =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) startRecording();
                else Toast.makeText(this, R.string.err_mic_permission, Toast.LENGTH_SHORT).show();
            });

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
        emojiBtn = findViewById(R.id.commentEmoji);
        attachBtn = findViewById(R.id.commentAttach);
        composer = findViewById(R.id.commentComposer);
        recordingBar = findViewById(R.id.commentRecordingBar);
        recordTimerView = findViewById(R.id.commentRecordTimer);

        LinearLayoutManager lm = new LinearLayoutManager(this);
        lm.setStackFromEnd(true);
        list.setLayoutManager(lm);
        list.setItemAnimator(null);
        adapter = new MessageAdapter();
        adapter.setCommentsMode(true);
        list.setAdapter(adapter);

        RichTextPanel.attach(findViewById(android.R.id.content), input);
        if (input != null) {
            input.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) { updateSendIcon(); }
                @Override public void afterTextChanged(Editable s) {}
            });
        }
        if (sendBtn != null) sendBtn.setOnClickListener(v -> {
            if (recording) return;
            String plain = input.getText() == null ? "" : input.getText().toString().trim();
            if (plain.isEmpty()) startRecording();
            else sendComment();
        });
        if (emojiBtn != null) emojiBtn.setOnClickListener(v -> showEmojiPicker());
        if (attachBtn != null) attachBtn.setOnClickListener(v -> showAttachMenu());
        View recDelete = findViewById(R.id.commentRecordDelete);
        if (recDelete != null) recDelete.setOnClickListener(v -> stopRecording(false));
        View recSend = findViewById(R.id.commentRecordSend);
        if (recSend != null) recSend.setOnClickListener(v -> stopRecording(true));
        updateSendIcon();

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

    private void updateSendIcon() {
        if (sendBtn == null || input == null) return;
        boolean hasText = input.getText() != null && input.getText().toString().trim().length() > 0;
        sendBtn.setImageResource(hasText ? R.drawable.ic_send : R.drawable.ic_mic);
        sendBtn.setContentDescription(getString(hasText ? R.string.send : R.string.voice_message));
    }

    private static String formatDuration(long ms) {
        long sec = Math.max(0, ms / 1000);
        return String.format(Locale.ROOT, "%d:%02d", sec / 60, sec % 60);
    }

    // ------------------------------------------------------------- emoji picker

    private void showEmojiPicker() {
        if (input == null) return;
        String[] emojis = {"😀", "😁", "😂", "🤣", "😍", "🥰", "😘", "😎", "🤩", "🥳",
                "😊", "🙂", "😉", "😜", "🤪", "🫠", "🤗", "🤔", "🫡", "🤨",
                "😐", "😑", "😶", "🙄", "😴", "😪", "😮", "😱", "🥺", "😢",
                "😭", "😡", "🥵", "🥶", "🤯", "💯", "🔥", "❤️", "💔", "💪",
                "👍", "👎", "👏", "🙏", "👌", "🤝", "🎉", "🎂", "🎁", "⭐",
                "😇", "🥺", "😈", "💀", "👀", "🌚", "🌝", "✨", "🚀", "🐸",
                "🐱", "🐶", "🦊", "🍕", "☕", "🍺", "🌹", "❄️", "☀️", "🌙"};
        ScrollView scroll = new ScrollView(this);
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(8);
        grid.setPadding(dp(8), dp(8), dp(8), dp(8));
        for (String emoji : emojis) {
            TextView tv = new TextView(this);
            tv.setText(emoji);
            tv.setTextSize(24);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(4), dp(8), dp(4), dp(8));
            tv.setBackgroundResource(R.drawable.tab_ripple);
            tv.setOnClickListener(v -> {
                insertEmoji(emoji);
                v.getRootView().setTag("picked");
            });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = dp(44);
            lp.height = dp(48);
            tv.setLayoutParams(lp);
            grid.addView(tv);
        }
        scroll.addView(grid);
        scroll.setBackgroundResource(R.drawable.bg_card);

        int width = Math.min(dp(360), getResources().getDisplayMetrics().widthPixels - dp(24));
        final android.widget.PopupWindow popup = new android.widget.PopupWindow(
                scroll, width, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setElevation(dp(8));
        grid.setOnClickListener(null);
        for (int i = 0; i < grid.getChildCount(); i++) {
            View child = grid.getChildAt(i);
            child.setOnClickListener(v -> {
                TextView tv = (TextView) v;
                insertEmoji(tv.getText().toString());
                popup.dismiss();
                input.requestFocus();
            });
        }
        popup.showAtLocation(list != null ? list : findViewById(android.R.id.content), Gravity.CENTER, 0, 0);
    }

    private void insertEmoji(String emoji) {
        if (input == null || input.getText() == null) return;
        int pos = input.getSelectionStart();
        if (pos < 0) pos = input.getText().length();
        input.getText().insert(pos, emoji);
        input.setSelection(pos + emoji.length());
        updateSendIcon();
    }

    // ------------------------------------------------------------- attachments

    private void showAttachMenu() {
        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setBackgroundResource(R.drawable.bg_card);
        menu.setPadding(dp(8), dp(8), dp(8), dp(8));
        final android.widget.PopupWindow popup = new android.widget.PopupWindow(
                menu, dp(240), android.view.ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setElevation(dp(8));
        addAttachRow(menu, R.drawable.ic_image, R.string.attach_photo, () -> {
            popup.dismiss();
            pickImage.launch("image/*");
        });
        addAttachRow(menu, R.drawable.ic_camera, R.string.attach_camera, () -> {
            popup.dismiss();
            launchCamera();
        });
        addAttachRow(menu, R.drawable.ic_video, R.string.attach_video_file, () -> {
            popup.dismiss();
            pickVideo.launch("video/*");
        });
        addAttachRow(menu, R.drawable.ic_attach, R.string.attach_audio, () -> {
            popup.dismiss();
            pickAudio.launch("audio/*");
        });
        addAttachRow(menu, R.drawable.ic_attach, R.string.attach_file, () -> {
            popup.dismiss();
            pickFile.launch(new String[]{"*/*"});
        });
        View anchor = attachBtn != null ? attachBtn : composer;
        if (anchor != null) anchor.post(() -> popup.showAtLocation(anchor, Gravity.CENTER, 0, 0));
    }

    private void addAttachRow(LinearLayout menu, int iconRes, int labelRes, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(12), dp(12), dp(12));
        row.setBackgroundResource(R.drawable.tab_ripple);
        row.setClickable(true);
        row.setFocusable(true);
        android.widget.ImageView icon = new android.widget.ImageView(this);
        icon.setImageResource(iconRes);
        icon.setLayoutParams(new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView label = new TextView(this);
        label.setText(labelRes);
        label.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        label.setTextSize(15);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(12));
        label.setLayoutParams(lp);
        row.addView(icon);
        row.addView(label);
        row.setOnClickListener(v -> action.run());
        menu.addView(row);
    }

    private void launchCamera() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            androidx.core.app.ActivityCompat.requestPermissions(
                    this, new String[]{Manifest.permission.CAMERA}, REQ_CAMERA_PERM);
            return;
        }
        launchCameraNow();
    }

    private void launchCameraNow() {
        try {
            File dir = new File(getCacheDir(), "comment-camera");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            File f = new File(dir, "photo_" + System.currentTimeMillis() + ".jpg");
            pendingCameraUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", f);
            takePhoto.launch(pendingCameraUri);
        } catch (Throwable t) {
            DiagLog.w("COMMENT", "camera launch failed: " + t);
            Toast.makeText(this, R.string.err_camera, Toast.LENGTH_SHORT).show();
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_CAMERA_PERM
                && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            launchCameraNow();
        }
    }

    private void onMediaPicked(Uri uri, String kind) {
        if (uri == null || kind == null) return;
        if (!ChannelSettings.commentsEnabled(this, channelJid)) {
            Toast.makeText(this, R.string.channel_comments_disabled, Toast.LENGTH_SHORT).show();
            return;
        }
        String caption = "";
        if (input != null && input.getText() != null) {
            caption = RichText.toHtml(input.getText()).trim();
            input.setText("");
            updateSendIcon();
        }
        final String cap = caption;
        new Thread(() -> {
            boolean ok = false;
            try {
                ok = XmppManager.get(this).sendChannelCommentMedia(
                        channelJid, postId, postPreview, uri, kind, cap, 0, null);
            } catch (Throwable t) {
                DiagLog.w("COMMENT", "media send failed: " + t);
            }
            final boolean done = ok;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (!done) Toast.makeText(this, R.string.channel_comment_send_failed, Toast.LENGTH_LONG).show();
                refresh();
            });
        }, "send-comment-media").start();
    }

    // ------------------------------------------------------------- voice recording

    private void startRecording() {
        if (recording) return;
        if (!ChannelSettings.commentsEnabled(this, channelJid)) {
            Toast.makeText(this, R.string.channel_comments_disabled, Toast.LENGTH_SHORT).show();
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestAudioPerm.launch(Manifest.permission.RECORD_AUDIO);
            return;
        }
        try {
            File dir = new File(getCacheDir(), "voice");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            recordFile = new File(dir, "comment_" + System.currentTimeMillis() + ".m4a");
            MediaRecorder mr = new MediaRecorder();
            mr.setAudioSource(MediaRecorder.AudioSource.MIC);
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            mr.setAudioEncodingBitRate(64000);
            mr.setAudioSamplingRate(44100);
            mr.setMaxDuration(15 * 60 * 1000);
            mr.setOutputFile(recordFile.getAbsolutePath());
            mr.prepare();
            mr.start();
            recorder = mr;
            recordAmps.clear();
            recordStartMs = SystemClock.elapsedRealtime();
            recording = true;
            if (composer != null) composer.setVisibility(View.GONE);
            if (recordingBar != null) recordingBar.setVisibility(View.VISIBLE);
            if (recordTimerView != null) recordTimerView.setText("0:00");
            ui.removeCallbacks(recordTick);
            ui.post(recordTick);
        } catch (Throwable t) {
            DiagLog.w("COMMENT", "record start failed: " + t);
            Toast.makeText(this, R.string.err_record_start, Toast.LENGTH_SHORT).show();
            cleanupRecorder();
            showComposer();
        }
    }

    private void stopRecording(boolean send) {
        if (!recording) {
            showComposer();
            return;
        }
        long duration = SystemClock.elapsedRealtime() - recordStartMs;
        File f = recordFile;
        String waveform = buildWaveform(recordAmps);
        cleanupRecorder();
        recording = false;
        showComposer();
        if (!send) {
            if (f != null) {
                try { f.delete(); } catch (Throwable ignored) {}
            }
            recordFile = null;
            return;
        }
        if (f == null || !f.exists() || duration < 1000) {
            if (f != null) {
                try { f.delete(); } catch (Throwable ignored) {}
            }
            recordFile = null;
            return;
        }
        recordFile = null;
        Toast.makeText(this, R.string.sending_voice, Toast.LENGTH_SHORT).show();
        final long dur = duration;
        final String wave = waveform;
        final File file = f;
        new Thread(() -> {
            boolean ok = false;
            try {
                ok = XmppManager.get(this).sendChannelCommentMedia(channelJid, postId, postPreview,
                        Uri.fromFile(file), MediaStore.KIND_VOICE, "", dur, wave);
            } catch (Throwable t) {
                DiagLog.w("COMMENT", "voice send failed: " + t);
            }
            final boolean done = ok;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (!done) Toast.makeText(this, R.string.channel_comment_send_failed, Toast.LENGTH_LONG).show();
                refresh();
            });
        }, "send-comment-voice").start();
    }

    private static String buildWaveform(List<Integer> amps) {
        if (amps == null || amps.isEmpty()) return "50";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < amps.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(amps.get(i));
        }
        return sb.toString();
    }

    private void cleanupRecorder() {
        ui.removeCallbacks(recordTick);
        if (recorder != null) {
            try { recorder.stop(); } catch (Throwable ignored) {}
            try { recorder.release(); } catch (Throwable ignored) {}
        }
        recorder = null;
        recording = false;
    }

    private void showComposer() {
        if (recordingBar != null) recordingBar.setVisibility(View.GONE);
        boolean enabled = ChannelSettings.commentsEnabled(this, channelJid);
        if (composer != null) composer.setVisibility(enabled ? View.VISIBLE : View.GONE);
        updateSendIcon();
    }

    // ------------------------------------------------------------- text comments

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
        updateSendIcon();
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
        if (!enabled && recording) stopRecording(false);
        if (composer != null && !recording) {
            composer.setVisibility(enabled ? View.VISIBLE : View.GONE);
        }
        if (input != null) input.setEnabled(enabled);
        if (sendBtn != null) {
            sendBtn.setEnabled(enabled);
            sendBtn.setAlpha(enabled ? 1f : 0.4f);
        }
        if (emojiBtn != null) emojiBtn.setEnabled(enabled);
        if (attachBtn != null) attachBtn.setEnabled(enabled);
        List<Msg> comments = ChatStore.messagesForReply(discussionJid, postId);
        // Pull avatars of other commenters once so bubbles can show their photos.
        try {
            XmppManager xmpp = XmppManager.get(this);
            for (Msg c : comments) {
                if (c == null || c.outgoing || c.author == null) continue;
                String a = c.author.trim();
                String jid = a.contains("@") ? a.split("/")[0] : a + "@localhost";
                if (avatarRequested.add(jid)) xmpp.fetchAvatar(jid);
            }
        } catch (Throwable ignored) {}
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

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    @Override protected void onResume() {
        super.onResume();
        ChatStore.add(this);
        refresh();
    }

    @Override protected void onPause() {
        if (recording) stopRecording(false);
        ChatStore.remove(this);
        super.onPause();
    }

    @Override public void onStoreChanged() {
        try { runOnUiThread(this::refresh); } catch (Throwable ignored) {}
    }
}
