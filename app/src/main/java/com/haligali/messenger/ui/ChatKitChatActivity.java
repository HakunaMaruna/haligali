package com.haligali.messenger.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.haligali.messenger.R;
import com.haligali.messenger.XmppManager;
import com.haligali.messenger.data.ChatStore;
import com.haligali.messenger.model.Msg;
import com.haligali.messenger.util.MediaStore;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Main chat screen (kept class name for manifest/routes).
 * Uses a simple RecyclerView adapter (not ChatKit) so we can render voice/media bubbles.
 */
public class ChatKitChatActivity extends AppCompatActivity implements XmppManager.XmppListener, ChatStore.StoreListener {

    public static final String EXTRA_PEER = "peer";
    public static final String EXTRA_TITLE = "title";

    private String peer;
    private String titleBase;
    private XmppManager xmpp;
    private MessageAdapter adapter;
    private RecyclerView list;
    private EditText input;
    private long lastComposingSent = 0;
    private View recordingBar;
    private View recordLockHint;
    private TextView recordTimer;
    private TextView recordHint;
    private ImageButton sendBtn;
    private final Handler ui = new Handler(Looper.getMainLooper());

    // recording state
    private MediaRecorder recorder;
    private File recordFile;
    private boolean recording = false;
    private boolean recordLocked = false;
    private long recordStartMs = 0;
    private final List<Integer> recordAmps = new ArrayList<>();
    private final Runnable recordTick = new Runnable() {
        @Override public void run() {
            if (!recording) return;
            long elapsed = SystemClock.elapsedRealtime() - recordStartMs;
            recordTimer.setText(formatDur(elapsed));
            try {
                int amp = recorder != null ? recorder.getMaxAmplitude() : 0;
                // normalize to 0..100 (MediaRecorder amplitude is 0..32767)
                int v = Math.min(100, (int) (Math.sqrt(Math.max(0, amp)) / 1.8));
                recordAmps.add(v);
            } catch (Throwable ignored) { recordAmps.add(10); }
            // pulse the dot
            View dot = findViewById(R.id.recordDot);
            if (dot != null) dot.setAlpha(dot.getAlpha() < 0.5f ? 1f : 0.25f);
            ui.postDelayed(this, 120);
        }
    };

    private Uri pendingCameraUri;
    private final ActivityResultLauncher<String> pickImage =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> { if (uri != null) onMediaPicked(uri, MediaStore.KIND_IMAGE); });
    private final ActivityResultLauncher<String> pickVideo =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> { if (uri != null) onMediaPicked(uri, MediaStore.KIND_VIDEO); });
    private final ActivityResultLauncher<String> pickAudio =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> { if (uri != null) onMediaPicked(uri, MediaStore.KIND_AUDIO); });
    private final ActivityResultLauncher<String[]> pickFile =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> { if (uri != null) onMediaPicked(uri, MediaStore.KIND_FILE); });
    private final ActivityResultLauncher<Uri> takePhoto =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), ok -> {
                if (ok && pendingCameraUri != null) onMediaPicked(pendingCameraUri, MediaStore.KIND_IMAGE);
            });
    private final ActivityResultLauncher<String> pickImages =
            registerForActivityResult(new ActivityResultContracts.GetMultipleContents(), uris -> {
                if (uris == null || uris.isEmpty()) return;
                int n = Math.min(10, uris.size());
                for (int i = 0; i < n; i++) {
                    Uri uri = uris.get(i);
                    if (uri != null) {
                        try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Throwable ignored) {}
                        sendPickedMedia(uri, MediaStore.KIND_IMAGE, "", false);
                    }
                }
                if (uris.size() > 10) Toast.makeText(this, getString(R.string.attach_limit_photos, n), Toast.LENGTH_SHORT).show();
            });
    private final ActivityResultLauncher<String> requestAudioPerm =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) startRecording();
                else Toast.makeText(this, R.string.err_mic_permission, Toast.LENGTH_SHORT).show();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        com.haligali.messenger.data.ChatStore.init(this);
        setContentView(R.layout.chatkit_activity_chat);
        com.haligali.messenger.util.IconPack.applyToActivity(this);

        peer = getIntent().getStringExtra(EXTRA_PEER);
        String title = getIntent().getStringExtra(EXTRA_TITLE);
        if (title == null || title.isEmpty()) title = peer;
        titleBase = XmppManager.displayName(title);
        ((TextView) findViewById(R.id.title)).setText(titleBase);
        View statusDot = findViewById(R.id.statusDot);
        if (statusDot != null) {
            String st = com.haligali.messenger.data.ChatStore.getStatus(peer);
            boolean online = com.haligali.messenger.data.ChatStore.STATUS_ONLINE.equals(st);
            boolean away = com.haligali.messenger.data.ChatStore.STATUS_AWAY.equals(st);
            statusDot.setBackgroundResource(online ? R.drawable.status_online
                    : away ? R.drawable.status_away : R.drawable.status_offline);
            statusDot.setContentDescription(getString(online ? R.string.presence_online
                    : away ? R.string.presence_away : R.string.presence_offline));
        }
        findViewById(R.id.back).setOnClickListener(v -> finish());

        xmpp = XmppManager.get(this);
        list = findViewById(R.id.messagesList);
        LinearLayoutManager lm = new LinearLayoutManager(this);
        lm.setStackFromEnd(true);
        list.setLayoutManager(lm);
        adapter = new MessageAdapter();
        adapter.setActionListener(new MessageAdapter.ActionListener() {
            @Override public void onRetry(Msg msg) { showRetryDialog(msg); }
            @Override public void onMessageAction(Msg msg) { showMessageActions(msg); }
        });
        list.setAdapter(adapter);

        input = findViewById(R.id.input);
        sendBtn = findViewById(R.id.send);
        ImageButton attachBtn = findViewById(R.id.attach);
        ImageButton emojiBtn = findViewById(R.id.emoji);
        recordingBar = findViewById(R.id.recordingBar);
        recordLockHint = findViewById(R.id.recordLockHint);
        recordTimer = findViewById(R.id.recordTimer);
        recordHint = findViewById(R.id.recordHint);

        updateSendIcon();
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateSendIcon();
                if (s != null && s.length() > 0) maybeSendComposing();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        sendBtn.setOnClickListener(v -> {
            String text = input.getText().toString().trim();
            if (!text.isEmpty()) {
                sendText();
            } else if (recordLocked) {
                finishRecording(true);
            } else {
                Toast.makeText(this, R.string.hold_to_record, Toast.LENGTH_SHORT).show();
            }
        });

        // Hold-to-record on mic (when input is empty)
        sendBtn.setOnTouchListener((v, ev) -> {
            boolean hasText = !input.getText().toString().trim().isEmpty();
            if (hasText || recordLocked) return false; // let click handle
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.setPressed(true);
                    beginRecordGesture(ev.getRawX(), ev.getRawY());
                    return true;
                case MotionEvent.ACTION_MOVE:
                    handleRecordMove(ev.getRawX(), ev.getRawY());
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    endRecordGesture(ev.getActionMasked() == MotionEvent.ACTION_UP);
                    return true;
            }
            return false;
        });

        if (attachBtn != null) attachBtn.setOnClickListener(v -> showAttachMenu());
        if (emojiBtn != null) emojiBtn.setOnClickListener(v -> showEmojiPicker());

        ChatStore.ensureThread(peer, title);
        refresh();
    }

    // ---------------- text ----------------
    private void sendText() {
        String text = input.getText().toString().trim();
        if (text.isEmpty()) return;
        input.setText("");
        final String msgText = text;
        new Thread(() -> {
            // Clear peer's typing indicator before our message; same thread keeps stanza order.
            xmpp.sendChatState(peer, "active");
            boolean ok = xmpp.sendMessage(peer, msgText);
            if (ok) com.haligali.messenger.pet.PetBus.outgoing(); // silent wave, no chat content
            if (!ok) ui.post(() -> {
                if (input.getText().toString().trim().isEmpty()) input.setText(msgText);
                Toast.makeText(this, R.string.err_no_connection, Toast.LENGTH_SHORT).show();
            });
        }, "send-text").start();
    }

    private void updateSendIcon() {
        if (sendBtn == null || input == null) return;
        boolean hasText = !input.getText().toString().trim().isEmpty();
        if (recordLocked) {
            sendBtn.setImageResource(R.drawable.ic_send);
            sendBtn.setContentDescription(getString(R.string.send));
        } else {
            sendBtn.setImageResource(hasText ? R.drawable.ic_send : R.drawable.ic_mic);
            sendBtn.setContentDescription(getString(hasText ? R.string.send : R.string.voice_message));
        }
    }

    // ---------------- attachments ----------------
    private void showAttachMenu() {
        String[] items = new String[]{
                getString(R.string.attach_photo),
                getString(R.string.attach_video_file),
                getString(R.string.attach_audio),
                getString(R.string.attach_file),
                getString(R.string.attach_camera)
        };
        new AlertDialog.Builder(this)
                .setTitle(R.string.attach)
                .setItems(items, (d, which) -> {
                    if (which == 0) pickImages.launch("image/*");
                    else if (which == 1) pickVideo.launch("video/*");
                    else if (which == 2) pickAudio.launch("audio/*");
                    else if (which == 3) pickFile.launch(new String[]{"*/*"});
                    else launchCamera();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void launchCamera() {
        try {
            File dir = new File(getCacheDir(), "camera");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            File f = new File(dir, "photo_" + System.currentTimeMillis() + ".jpg");
            pendingCameraUri = androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", f);
            takePhoto.launch(pendingCameraUri);
        } catch (Throwable t) {
            Toast.makeText(this, R.string.err_camera, Toast.LENGTH_SHORT).show();
        }
    }

    private void onMediaPicked(Uri uri, String kind) {
        try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Throwable ignored) {}
        if (MediaStore.KIND_IMAGE.equals(kind)) {
            String[] opts = new String[]{getString(R.string.compress_and_send), getString(R.string.send_as_file)};
            new AlertDialog.Builder(this)
                    .setTitle(R.string.attach_photo)
                    .setItems(opts, (d, which) -> askCaptionAndSend(uri, which == 1 ? MediaStore.KIND_FILE : kind, which == 1))
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            return;
        }
        askCaptionAndSend(uri, kind, false);
    }

    private void askCaptionAndSend(Uri uri, String kind, boolean asFile) {
        final EditText cap = new EditText(this);
        cap.setHint(R.string.add_caption);
        cap.setSingleLine(false);
        cap.setMaxLines(3);
        new AlertDialog.Builder(this)
                .setTitle(R.string.attach)
                .setView(cap)
                .setPositiveButton(R.string.send, (d, w) -> sendPickedMedia(uri, kind, cap.getText().toString().trim(), asFile))
                .setNegativeButton(android.R.string.cancel, (d, w) -> sendPickedMedia(uri, kind, "", asFile))
                .show();
    }

    private void sendPickedMedia(Uri uri, String kind, String caption, boolean asFile) {
        Toast.makeText(this, R.string.sending_attachment, Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            Uri sendUri = uri;
            long dur = 0;
            String sendKind = kind;
            if (MediaStore.KIND_IMAGE.equals(kind) && !asFile) {
                sendUri = MediaStore.compressImage(this, uri, 1600, 82);
            } else if (asFile) {
                sendKind = MediaStore.KIND_FILE;
            } else if (MediaStore.KIND_VIDEO.equals(kind) || MediaStore.KIND_AUDIO.equals(kind)) {
                dur = readDurationMs(uri);
            }
            xmpp.sendMedia(peer, sendUri, sendKind, caption, dur, null);
            ui.post(this::refresh);
        }, "send-media").start();
    }

    private long readDurationMs(Uri uri) {
        android.media.MediaMetadataRetriever mmr = new android.media.MediaMetadataRetriever();
        try {
            mmr.setDataSource(this, uri);
            String d = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
            return d == null ? 0 : Long.parseLong(d);
        } catch (Throwable t) { return 0; }
        finally { try { mmr.release(); } catch (Throwable ignored) {} }
    }

    private void showRetryDialog(Msg msg) {
        if (msg == null) return;
        new AlertDialog.Builder(this)
                .setTitle(R.string.retry_title)
                .setMessage(msg.text == null ? "" : msg.text)
                .setPositiveButton(R.string.retry, (d,w) -> {
                    new Thread(() -> {
                        if (msg.mediaKind != null && msg.mediaUrl != null) {
                            xmpp.resendMediaDescriptor(msg);
                        } else if (msg.mediaKind != null) {
                            ui.post(() -> Toast.makeText(this, R.string.err_retry_attachment, Toast.LENGTH_SHORT).show());
                        } else {
                            com.haligali.messenger.data.ChatStore.deleteMessageLocal(msg.peer, msg.id);
                            xmpp.sendMessage(msg.peer, msg.text);
                        }
                        ui.post(this::refresh);
                    }, "retry-send").start();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showMessageActions(Msg msg) {
        if (msg == null) return;
        java.util.ArrayList<String> opts = new java.util.ArrayList<>();
        java.util.ArrayList<Integer> actions = new java.util.ArrayList<>();
        opts.add(getString(R.string.action_copy)); actions.add(0);
        opts.add(getString(R.string.action_reply)); actions.add(1);
        if (msg.outgoing && (msg.mediaKind == null || msg.mediaKind.isEmpty())) {
            opts.add(getString(R.string.action_edit)); actions.add(2);
        }
        opts.add(getString(R.string.action_delete_local)); actions.add(3);
        final String[] arr = opts.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setItems(arr, (d, which) -> {
                    int action = actions.get(which);
                    if (action == 0) {
                        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                        if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("msg", msg.text == null ? "" : msg.text));
                        Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
                    } else if (action == 3) {
                        com.haligali.messenger.data.ChatStore.deleteMessageLocal(msg.peer, msg.id);
                        refresh();
                    } else if (action == 1) {
                        input.setText("> " + (msg.text == null ? "" : msg.text).replace("\n", " ") + "\n");
                        input.setSelection(input.getText().length());
                        input.requestFocus();
                    } else if (action == 2) {
                        final EditText et = new EditText(this);
                        et.setText(msg.text == null ? "" : msg.text);
                        new AlertDialog.Builder(this)
                                .setTitle(R.string.action_edit)
                                .setView(et)
                                .setPositiveButton(R.string.save, (d2,w2) -> {
                                    String nt = et.getText().toString().trim();
                                    if (!nt.isEmpty()) { com.haligali.messenger.data.ChatStore.editMessage(msg.peer, msg.id, nt); refresh(); }
                                })
                                .setNegativeButton(android.R.string.cancel, null)
                                .show();
                    }
                })
                .show();
    }

    private void showEmojiPicker() {
        String[] emojis = new String[]{"😀","😂","😍","👍","🔥","🎉","😮","😢","🙏","❤️"};
        new AlertDialog.Builder(this)
                .setTitle(R.string.emoji)
                .setItems(emojis, (d, which) -> {
                    int start = Math.max(input.getSelectionStart(), 0);
                    int end = Math.max(input.getSelectionEnd(), 0);
                    input.getText().replace(Math.min(start, end), Math.max(start, end), emojis[which]);
                })
                .show();
    }

    // ---------------- voice recording ----------------
    private float recStartX, recStartY;

    private void beginRecordGesture(float x, float y) {
        recStartX = x; recStartY = y;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestAudioPerm.launch(Manifest.permission.RECORD_AUDIO);
            return;
        }
        startRecording();
    }

    private void handleRecordMove(float x, float y) {
        if (!recording || recordLocked) return;
        float dx = recStartX - x; // swipe left
        float dy = recStartY - y; // swipe up
        if (dy > dp(80) && dy > dx) {
            // lock
            recordLocked = true;
            recordHint.setText(R.string.recording_locked);
            if (recordLockHint != null) recordLockHint.setVisibility(View.GONE);
            updateSendIcon();
            Toast.makeText(this, R.string.recording_locked, Toast.LENGTH_SHORT).show();
        } else if (dx > dp(120)) {
            cancelRecording();
            Toast.makeText(this, R.string.record_cancel, Toast.LENGTH_SHORT).show();
        } else {
            recordHint.setText(getString(R.string.slide_cancel) + "   ↑ " + getString(R.string.record_lock));
        }
    }

    private void endRecordGesture(boolean up) {
        if (!recording) return;
        if (recordLocked) return; // wait for send button
        if (up) finishRecording(true);
        else cancelRecording();
    }

    private void startRecording() {
        if (recording) return;
        try {
            File dir = new File(getCacheDir(), "voice");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            recordFile = new File(dir, "voice_" + System.currentTimeMillis() + ".m4a");
            MediaRecorder mr = new MediaRecorder();
            mr.setAudioSource(MediaRecorder.AudioSource.MIC);
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            mr.setAudioEncodingBitRate(64000);
            mr.setAudioSamplingRate(44100);
            mr.setMaxDuration(15 * 60 * 1000); // 15 min
            mr.setOutputFile(recordFile.getAbsolutePath());
            mr.prepare();
            mr.start();
            recorder = mr;
            recordAmps.clear();
            recordStartMs = SystemClock.elapsedRealtime();
            recording = true;
            recordLocked = false;
            input.setVisibility(View.INVISIBLE);
            recordingBar.setVisibility(View.VISIBLE);
            if (recordLockHint != null) recordLockHint.setVisibility(View.VISIBLE);
            recordHint.setText(getString(R.string.slide_cancel) + "   ↑ " + getString(R.string.record_lock));
            recordTimer.setText("0:00");
            ui.post(recordTick);
        } catch (Throwable t) {
            com.haligali.messenger.util.DiagLog.e("VOICE", "record start failed: " + t);
            Toast.makeText(this, R.string.err_record_start, Toast.LENGTH_SHORT).show();
            cleanupRecorder();
            resetRecordUi();
        }
    }

    private void finishRecording(boolean send) {
        if (!recording) { resetRecordUi(); return; }
        long dur = SystemClock.elapsedRealtime() - recordStartMs;
        File f = recordFile;
        String wave = buildWaveform(recordAmps, 48);
        cleanupRecorder();
        resetRecordUi();
        if (!send || f == null || !f.exists() || dur < 600) {
            if (f != null) //noinspection ResultOfMethodCallIgnored
                f.delete();
            return;
        }
        final long duration = dur;
        final String waveform = wave;
        Toast.makeText(this, R.string.sending_voice, Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            xmpp.sendMedia(peer, Uri.fromFile(f), MediaStore.KIND_VOICE, "", duration, waveform);
            ui.post(this::refresh);
        }, "send-voice").start();
    }

    private void cancelRecording() {
        File f = recordFile;
        cleanupRecorder();
        resetRecordUi();
        if (f != null) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }

    private void cleanupRecorder() {
        ui.removeCallbacks(recordTick);
        if (recorder != null) {
            try { recorder.stop(); } catch (Throwable ignored) {}
            try { recorder.release(); } catch (Throwable ignored) {}
        }
        recorder = null;
        recording = false;
        recordLocked = false;
    }

    private void resetRecordUi() {
        recordingBar.setVisibility(View.GONE);
        if (recordLockHint != null) recordLockHint.setVisibility(View.GONE);
        input.setVisibility(View.VISIBLE);
        updateSendIcon();
    }

    private static String buildWaveform(List<Integer> amps, int target) {
        if (amps == null || amps.isEmpty()) return "";
        int n = Math.min(target, amps.size());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            int idx = (int) ((long) i * amps.size() / n);
            if (i > 0) sb.append(',');
            sb.append(Math.max(4, amps.get(idx)));
        }
        return sb.toString();
    }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

    private static String formatDur(long ms) {
        long s = Math.max(0, ms / 1000);
        return (s / 60) + ":" + String.format(Locale.US, "%02d", s % 60);
    }

    private void maybeSendComposing() {
        long now = System.currentTimeMillis();
        if (now - lastComposingSent < 3000) return;
        lastComposingSent = now;
        // Send inline so the composing stanza is ordered before any later message
        // stanza on the same XMPP connection (separate threads caused reordering).
        try { xmpp.sendChatState(peer, "composing"); } catch (Throwable ignored) {}
    }

    private void updateTypingTitle() {
        TextView t = findViewById(R.id.title);
        if (t == null) return;
        if (com.haligali.messenger.data.ChatStore.isTyping(peer)) t.setText(getString(R.string.chat_typing_title, titleBase));
        else t.setText(titleBase);
    }

    // ---------------- lifecycle / store ----------------
    @Override protected void onResume() {
        super.onResume();
        try { XmppManager.get(this).ensureConnected(); } catch (Throwable ignored) {}
        try { XmppManager.get(this).requestMamSync(); } catch (Throwable ignored) {}
        ChatStore.setOwnLocal(xmpp.ownBareJid() != null ? xmpp.ownBareJid().split("@")[0] : null);
        ChatStore.setActivePeer(peer);
        ChatStore.markRead(peer);
        xmpp.addListener(this);
        ChatStore.add(this);
        refresh();
        // Mark last incoming as displayed when opening chat.
        new Thread(() -> {
            try {
                String last = com.haligali.messenger.data.ChatStore.lastIncomingMessageId(peer);
                if (last != null) xmpp.sendDisplayed(peer, last);
            } catch (Throwable ignored) {}
        }, "displayed-on-open").start();
    }

    @Override protected void onPause() {
        super.onPause();
        ChatStore.clearActivePeer(peer);
        xmpp.removeListener(this);
        ChatStore.remove(this);
        if (recording && !recordLocked) cancelRecording();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        cleanupRecorder();
    }

    private void refresh() {
        List<Msg> msgs = ChatStore.messagesFor(peer);
        adapter.setItems(msgs);
        if (adapter.getItemCount() > 0) list.scrollToPosition(adapter.getItemCount() - 1);
        updateTypingTitle();
    }

    @Override public void onStoreChanged() { ui.post(this::refresh); }
    @Override public void onConnected(String ownBareJid) {}
    @Override public void onDisconnected(String reason) {}
    @Override public void onMessage(Msg msg) { if (peer.equals(msg.peer)) ui.post(this::refresh); }
    @Override public void onKeyUpdate(String p) { ui.post(this::refresh); }
    @Override public void onError(String message) {
        if (message != null && !message.isEmpty()) ui.post(() -> Toast.makeText(this, message, Toast.LENGTH_SHORT).show());
    }
}
