package com.haligali.messenger.ui;

import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.haligali.messenger.R;
import com.haligali.messenger.XmppManager;
import com.haligali.messenger.data.ChatStore;
import com.haligali.messenger.model.Msg;
import com.haligali.messenger.util.UiHaptics;

/**
 * Fullscreen video player (tap target for inline videos): sound on,
 * seek controls, double-tap toggles a ❤️ reaction on the message,
 * long-press returns to the chat with the message menu open.
 */
public class VideoViewerActivity extends AppCompatActivity {
    public static final String EXTRA_URI = "videoUri";
    public static final String EXTRA_PATH = "videoPath";
    public static final String EXTRA_PEER = "peer";
    public static final String EXTRA_MSG_ID = "msgId";

    private VideoView player;
    private MediaController controller;
    private TextView heartOverlay;
    private String peer;
    private String msgId;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_video_viewer);
        hideBars();

        player = findViewById(R.id.videoPlayer);
        heartOverlay = findViewById(R.id.heartOverlay);
        peer = getIntent() != null ? getIntent().getStringExtra(EXTRA_PEER) : null;
        msgId = getIntent() != null ? getIntent().getStringExtra(EXTRA_MSG_ID) : null;
        String path = getIntent() != null ? getIntent().getStringExtra(EXTRA_PATH) : null;
        String uri = getIntent() != null ? getIntent().getStringExtra(EXTRA_URI) : null;
        if ((path == null || path.isEmpty()) && (uri == null || uri.isEmpty())) {
            Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        controller = new MediaController(this);
        controller.setAnchorView(player);
        player.setMediaController(controller);
        player.setOnPreparedListener(mp -> {
            controller.show(4000);
            player.start();
        });
        player.setOnErrorListener((mp, what, extra) -> {
            Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show();
            finish();
            return true;
        });

        final android.view.GestureDetector gestures = new android.view.GestureDetector(this,
                new android.view.GestureDetector.SimpleOnGestureListener() {
                    @Override public boolean onDoubleTap(android.view.MotionEvent e) {
                        toggleLike();
                        return true;
                    }
                    @Override public boolean onSingleTapConfirmed(android.view.MotionEvent e) {
                        if (controller != null && controller.isShowing()) controller.hide();
                        else if (controller != null) controller.show(4000);
                        hideBars();
                        return true;
                    }
                    @Override public void onLongPress(android.view.MotionEvent e) {
                        UiHaptics.longPress(player);
                        if (peer != null && msgId != null) {
                            MessageAdapter.requestMenuOnReturn(peer, msgId);
                        }
                        finish();
                    }
                });
        player.setOnTouchListener((v, event) -> {
            gestures.onTouchEvent(event);
            return true;
        });

        try {
            if (path != null && !path.isEmpty()) player.setVideoPath(path);
            else player.setVideoURI(Uri.parse(uri));
        } catch (Throwable t) {
            Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        player.requestFocus();
    }

    private void hideBars() {
        try {
            WindowInsetsControllerCompat controller =
                    WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
            controller.hide(WindowInsetsCompat.Type.systemBars());
            controller.setSystemBarsBehavior(
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        } catch (Throwable ignored) {}
    }

    private void toggleLike() {
        if (peer == null || msgId == null) return;
        final String current;
        try {
            Msg m = ChatStore.getMessage(peer, msgId);
            current = m != null && m.myReaction != null ? m.myReaction : "";
        } catch (Throwable ignored) {
            return;
        }
        final boolean liked = !"❤️".equals(current);
        final String neu = liked ? "❤️" : "";
        new Thread(() -> {
            try { XmppManager.get(this).setMyReaction(peer, msgId, neu); }
            catch (Throwable ignored) {}
        }, "video-like").start();
        if (liked && heartOverlay != null) {
            heartOverlay.animate().cancel();
            heartOverlay.setVisibility(View.VISIBLE);
            heartOverlay.setScaleX(0.5f);
            heartOverlay.setScaleY(0.5f);
            heartOverlay.setAlpha(1f);
            heartOverlay.animate()
                    .scaleX(1.15f).scaleY(1.15f).alpha(0f)
                    .setDuration(650)
                    .withEndAction(() -> heartOverlay.setVisibility(View.GONE))
                    .start();
        }
    }

    @Override protected void onPause() {
        super.onPause();
        try { if (player != null && player.isPlaying()) player.pause(); } catch (Throwable ignored) {}
    }
}
