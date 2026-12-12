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
 * The composer is the shared chat composer (composer_bar): emoji, Aa
 * formatting toggle, attach menu and voice recording behave like in chats.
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
    private ImageButton recordPauseBtn;
    private WaveformView recordWave;
    private MessageAdapter adapter;
    private int lastCount = -1;
    private final Set<String> avatarRequested = new HashSet<>();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private MediaRecorder recorder;
    private File recordFile;
    private boolean recording;
    private boolean recordPaused;
    private boolean recordPreview;
    private File recordPreviewFile;
    private long recordPreviewDur;
    private String recordPreviewWave;
    private long recordStartMs;
    private long recordPausedAccumMs;
    private long recordPauseStartedMs;
    private final List<Integer> recordAmps = new ArrayList<>();
    private Uri pendingCameraUri;
    private final Runnable recordTick = new Runnable() {
        @Override public void run() {
            if (!recording) return;
            long now = SystemClock.elapsedRealtime();
            long dur = (recordPaused ? recordPauseStartedMs : now) - recordStartMs - recordPausedAccumMs;
            if (recordTimerView != null) recordTimerView.setText(formatDuration(Math.max(0, dur)));
            try {
                if (recorder != null && !recordPaused) {
                    int amp = recorder.getMaxAmplitude();
                    int level = (int) Math.round(Math.sqrt(Math.min(1.0, amp / 32767.0)) * 100);
                    recordAmps.add(Math.max(0, Math.min(100, level)));
                }
            } catch (Throwable ignored) {}
            if (recordWave != null) {
                float[] samples = new float[recordAmps.size()];
                for (int i = 0; i < samples.length; i++) samples[i] = recordAmps.get(i);
                recordWave.setSamples(samples);
            }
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

    /**
     * Comments open in the regular chat activity (comments mode): identical
     * composer, emoji/stickers, voice and attachments as in any chat.
     * This activity class is kept for compatibility but no longer used.
     */
    public static Intent intentFor(Context ctx, Msg post, String preview) {
        Intent i = new Intent(ctx, ChatKitChatActivity.class);
        if (post != null) {
            String discussion = ChannelSettings.discussionJid(post.peer);
            i.putExtra(ChatKitChatActivity.EXTRA_PEER, discussion);
            i.putExtra(ChatKitChatActivity.EXTRA_TITLE, XmppManager.displayName(post.peer));
            i.putExtra(ChatKitChatActivity.EXTRA_COMMENT_CHANNEL, post.peer);
            i.putExtra(ChatKitChatActivity.EXTRA_COMMENT_POST_ID, post.id);
            i.putExtra(ChatKitChatActivity.EXTRA_COMMENT_PREVIEW, preview == null ? "" : preview);
        }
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
        input = findViewById(R.id.input);
        sendBtn = findViewById(R.id.send);
        emojiBtn = findViewById(R.id.emoji);
        attachBtn = findViewById(R.id.attach);
        composer = findViewById(R.id.commentComposer);
        recordingBar = findViewById(R.id.recordingBar);
        recordTimerView = findViewById(R.id.recordTimer);
        recordPauseBtn = findViewById(R.id.recordPause);
        recordWave = findViewById(R.id.recordWave);
        if (input != null) input.setHint(R.string.channel_comment_hint);

        LinearLayoutManager lm = new LinearLayoutManager(this);
        lm.setStackFromEnd(true);
        list.setLayoutManager(lm);
        list.setItemAnimator(null);
        adapter = new MessageAdapter();
        adapter.setCommentsMode(true);
        list.setAdapter(adapter);

        RichTextPanel.attach(findViewById(android.R.id.content), input);
        // Move the Aa toggle into the composer island, exactly like in chats.
        try {
            View fmtToggle = findViewById(R.id.formatToggle);
            if (fmtToggle != null && attachBtn != null && attachBtn.getParent() instanceof android.view.ViewGroup) {
                android.view.ViewGroup island = (android.view.ViewGroup) attachBtn.getParent();
                android.view.ViewGroup oldParent = (android.view.ViewGroup) fmtToggle.getParent();
                if (oldParent != null) { oldParent.setVisibility(View.GONE); oldParent.removeView(fmtToggle); }
                int pillH = (int) android.util.TypedValue.applyDimension(
                        android.util.TypedValue.COMPLEX_UNIT_DIP, 36, getResources().getDisplayMetrics());
                android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT, pillH);
                lp.gravity = android.view.Gravity.CENTER_VERTICAL;
                lp.setMarginEnd(2);
                island.addView(fmtToggle, island.indexOfChild(attachBtn), lp);
            }
        } catch (Throwable ignored) {}

        if (input != null) {
            input.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) { updateSendIcon(); }
                @Override public void afterTextChanged(Editable s) {}
            });
        }
        if (sendBtn != null) sendBtn.setOnClickListener(v -> onSendButton());
        if (emojiBtn != null) emojiBtn.setOnClickListener(v -> showEmojiPicker());
        if (attachBtn != null) attachBtn.setOnClickListener(v -> showAttachMenu());
        View recDelete = findViewById(R.id.recordDelete);
        if (recDelete != null) recDelete.setOnClickListener(v -> cancelRecording());
        if (recordPauseBtn != null) recordPauseBtn.setOnClickListener(v -> togglePauseRecording());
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
        if (sendBtn == null) return;
        int icon;
        int desc;
        if (recordPreview) {
            icon = R.drawable.ic_send;
            desc = R.string.send;
        } else if (recording) {
            icon = R.drawable.ic_stop;
            desc = R.string.record_stop;
        } else {
            boolean hasText = input != null && input.getText() != null
                    && input.getText().toString().trim().length() > 0;
            icon = hasText ? R.drawable.ic_send : R.drawable.ic_mic;
            desc = hasText ? R.string.send : R.string.voice_message;
        }
        sendBtn.setImageResource(icon);
        sendBtn.setContentDescription(getString(desc));
        if (attachBtn != null) {
            attachBtn.setVisibility((recording || recordPreview) ? View.INVISIBLE : View.VISIBLE);
        }
    }

    private void onSendButton() {
        if (recordPreview) {
            sendRecording();
            return;
        }
        if (recording) {
            stopToPreview();
            return;
        }
        String plain = input == null || input.getText() == null ? "" : input.getText().toString().trim();
        if (plain.isEmpty()) startRecording();
        else sendComment();
    }

    private static String formatDuration(long ms) {
        long sec = Math.max(0, ms / 1000);
        return String.format(Locale.ROOT, "%d:%02d", sec / 60, sec % 60);
    }

    // ------------------------------------------------------------- emoji picker

    private void showEmojiPicker() {
        if (input == null) return;
        final View menu = getLayoutInflater().inflate(R.layout.emoji_picker, null, false);
        final android.widget.PopupWindow popup = new android.widget.PopupWindow(
                menu, android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setElevation(dp(12));
        PopupKit.close(menu, popup::dismiss);

        // Same picker surface as chats; comments use the emoji tab (stickers stay in chats for now).
        View tabStickers = menu.findViewById(R.id.tabStickers);
        View tabVideo = menu.findViewById(R.id.tabVideoStickers);
        View packStrip = menu.findViewById(R.id.packStrip);
        if (tabStickers != null) tabStickers.setVisibility(View.GONE);
        if (tabVideo != null) tabVideo.setVisibility(View.GONE);
        if (packStrip != null) packStrip.setVisibility(View.GONE);

        String[] emojis = {"😀", "😂", "😍", "👍", "🔥", "🎉", "😮", "😢", "🙏", "❤️",
                "🤝", "👌", "😎", "🤔", "👏", "💯", "🥰", "😘", "😜", "🫠",
                "🤗", "😴", "😡", "😱", "🥳", "🤩", "😇", "🤪", "😬", "🙄"};
        GridLayout grid = menu.findViewById(R.id.emojiGrid);
        if (grid != null) {
            grid.removeAllViews();
            grid.setColumnCount(5);
            for (String emoji : emojis) {
                TextView tv = new TextView(this);
                tv.setText(emoji);
                tv.setTextSize(26);
                tv.setGravity(Gravity.CENTER);
                tv.setPadding(dp(8), dp(8), dp(8), dp(8));
                tv.setBackgroundResource(R.drawable.tab_ripple);
                tv.setOnClickListener(v -> {
                    insertEmoji(emoji);
                    popup.dismiss();
                    input.requestFocus();
                });
                grid.addView(tv);
            }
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
        View anchor = attachBtn != null ? attachBtn : composer;
        if (anchor == null) return;
        View menu = getLayoutInflater().inflate(R.layout.attach_menu, null, false);
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int menuW = Math.max(dp(200), Math.min(dp(240), screenW - dp(96)));
        final android.widget.PopupWindow popup = new android.widget.PopupWindow(
                menu, menuW, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setElevation(dp(8));
        PopupKit.close(menu, popup::dismiss);
        View articleRow = menu.findViewById(R.id.actArticle);
        if (articleRow != null) articleRow.setVisibility(View.GONE);
        menu.findViewById(R.id.actPhoto).setOnClickListener(v -> { popup.dismiss(); pickImage.launch("image/*"); });
        menu.findViewById(R.id.actCamera).setOnClickListener(v -> { popup.dismiss(); launchCamera(); });
        menu.findViewById(R.id.actVideo).setOnClickListener(v -> { popup.dismiss(); pickVideo.launch("video/*"); });
        menu.findViewById(R.id.actAudio).setOnClickListener(v -> { popup.dismiss(); pickAudio.launch("audio/*"); });
        menu.findViewById(R.id.actFile).setOnClickListener(v -> { popup.dismiss(); pickFile.launch(new String[]{"*/*"}); });
        anchor.post(() -> popup.showAtLocation(anchor, Gravity.CENTER, 0, 0));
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
        if (recording || recordPreview) return;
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
            recordPausedAccumMs = 0;
            recordPauseStartedMs = 0;
            recording = true;
            recordPaused = false;
            recordPreview = false;
            if (input != null) input.setVisibility(View.INVISIBLE);
            if (recordingBar != null) recordingBar.setVisibility(View.VISIBLE);
            if (recordPauseBtn != null) recordPauseBtn.setImageResource(R.drawable.ic_pause);
            if (recordTimerView != null) recordTimerView.setText("0:00");
            if (recordWave != null) recordWave.setSamples(new float[0]);
            updateSendIcon();
            ui.removeCallbacks(recordTick);
            ui.post(recordTick);
        } catch (Throwable t) {
            DiagLog.w("COMMENT", "record start failed: " + t);
            Toast.makeText(this, R.string.err_record_start, Toast.LENGTH_SHORT).show();
            cleanupRecorder();
            resetRecordUi();
        }
    }

    private void togglePauseRecording() {
        if (!recording || recorder == null) return;
        try {
            if (!recordPaused) {
                recorder.pause();
                recordPaused = true;
                recordPauseStartedMs = SystemClock.elapsedRealtime();
                if (recordPauseBtn != null) recordPauseBtn.setImageResource(R.drawable.ic_play);
            } else {
                recorder.resume();
                recordPausedAccumMs += SystemClock.elapsedRealtime() - recordPauseStartedMs;
                recordPaused = false;
                if (recordPauseBtn != null) recordPauseBtn.setImageResource(R.drawable.ic_pause);
            }
        } catch (Throwable t) {
            DiagLog.w("COMMENT", "pause/resume failed: " + t);
        }
    }

    private void stopToPreview() {
        if (!recording) return;
        long now = SystemClock.elapsedRealtime();
        long dur = (recordPaused ? recordPauseStartedMs : now) - recordStartMs - recordPausedAccumMs;
        if (dur < 0) dur = 0;
        File f = recordFile;
        String wave = buildWaveform(recordAmps);
        cleanupRecorder();
        recording = false;
        if (f == null || !f.exists() || dur < 1000) {
            if (f != null) {
                try { f.delete(); } catch (Throwable ignored) {}
            }
            recordFile = null;
            resetRecordUi();
            return;
        }
        recordPreview = true;
        recordPreviewFile = f;
        recordPreviewDur = dur;
        recordPreviewWave = wave;
        recordFile = null;
        if (input != null) input.setVisibility(View.INVISIBLE);
        if (recordingBar != null) recordingBar.setVisibility(View.VISIBLE);
        if (recordTimerView != null) recordTimerView.setText(formatDuration(dur));
        updateSendIcon();
    }

    private void sendRecording() {
        if (!recordPreview || recordPreviewFile == null) return;
        final File f = recordPreviewFile;
        final long duration = recordPreviewDur;
        final String waveform = recordPreviewWave;
        recordPreview = false;
        recordPreviewFile = null;
        resetRecordUi();
        Toast.makeText(this, R.string.sending_voice, Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            boolean ok = false;
            try {
                ok = XmppManager.get(this).sendChannelCommentMedia(channelJid, postId, postPreview,
                        Uri.fromFile(f), MediaStore.KIND_VOICE, "", duration, waveform);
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

    private void cancelRecording() {
        File f = recordFile;
        if (recordPreviewFile != null) {
            try { recordPreviewFile.delete(); } catch (Throwable ignored) {}
        }
        recordPreview = false;
        recordPreviewFile = null;
        cleanupRecorder();
        recording = false;
        resetRecordUi();
        if (f != null) {
            try { f.delete(); } catch (Throwable ignored) {}
        }
        recordFile = null;
    }

    private void cleanupRecorder() {
        ui.removeCallbacks(recordTick);
        if (recorder != null) {
            try {
                if (recordPaused) recorder.resume();
            } catch (Throwable ignored) {}
            try { recorder.stop(); } catch (Throwable ignored) {}
            try { recorder.release(); } catch (Throwable ignored) {}
        }
        recorder = null;
        recording = false;
        recordPaused = false;
        recordPausedAccumMs = 0;
        recordPauseStartedMs = 0;
    }

    private void resetRecordUi() {
        if (recordingBar != null) recordingBar.setVisibility(View.GONE);
        if (input != null) input.setVisibility(View.VISIBLE);
        if (recordPauseBtn != null) recordPauseBtn.setImageResource(R.drawable.ic_pause);
        updateSendIcon();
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
        if (!enabled && (recording || recordPreview)) cancelRecording();
        if (composer != null && !recording && !recordPreview) {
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
        if (recording || recordPreview) cancelRecording();
        ChatStore.remove(this);
        super.onPause();
    }

    @Override public void onStoreChanged() {
        try { runOnUiThread(this::refresh); } catch (Throwable ignored) {}
    }
}
