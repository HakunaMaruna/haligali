package com.haligali.messenger.ui;

import android.os.Bundle;
import android.os.SystemClock;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.haligali.messenger.R;
import com.haligali.messenger.XmppManager;
import com.haligali.messenger.util.Article;
import com.haligali.messenger.util.DraftStore;

import java.util.ArrayDeque;

/** Full-screen article editor for channel posts. */
public class ArticleEditorActivity extends AppCompatActivity {

    public static final String EXTRA_PEER = "peer";
    public static final String EXTRA_CHANNEL = "channel";

    private static final String DRAFT_SEP = "\u001F";
    private static final int MAX_HISTORY = 50;
    private static final long SNAPSHOT_GAP_MS = 400L;

    private String peer;
    private EditText titleInput;
    private RichEditText bodyInput;
    private TextView undoButton, redoButton, counter;
    private RichTextPanel panel;

    private final ArrayDeque<SpannableStringBuilder> undoStack = new ArrayDeque<>();
    private final ArrayDeque<SpannableStringBuilder> redoStack = new ArrayDeque<>();
    private long lastSnapshot;
    private boolean restoring;
    private boolean sent;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        peer = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_PEER);
        if (peer == null || peer.trim().isEmpty()) {
            finish();
            return;
        }
        setContentView(R.layout.activity_article_editor);

        titleInput = findViewById(R.id.articleTitle);
        bodyInput = findViewById(R.id.articleBody);
        undoButton = findViewById(R.id.articleUndo);
        redoButton = findViewById(R.id.articleRedo);
        counter = findViewById(R.id.articleCounter);
        ImageButton send = findViewById(R.id.articleSend);

        View close = findViewById(R.id.articleClose);
        if (close != null) close.setOnClickListener(v -> finish());

        // The same formatting toolbar and shortcuts the message composer uses.
        panel = RichTextPanel.attach(findViewById(android.R.id.content), bodyInput);

        View h1 = findViewById(R.id.articleH1);
        if (h1 != null) h1.setOnClickListener(v -> applyHeading(1));
        View h2 = findViewById(R.id.articleH2);
        if (h2 != null) h2.setOnClickListener(v -> applyHeading(2));
        View bullet = findViewById(R.id.articleBullet);
        if (bullet != null) bullet.setOnClickListener(v -> toggleList(false));
        View numbered = findViewById(R.id.articleNumbered);
        if (numbered != null) numbered.setOnClickListener(v -> toggleList(true));

        if (undoButton != null) undoButton.setOnClickListener(v -> undo());
        if (redoButton != null) redoButton.setOnClickListener(v -> redo());
        if (send != null) send.setOnClickListener(v -> send());

        bodyInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                if (restoring) return;
                long now = SystemClock.uptimeMillis();
                if (undoStack.isEmpty() || now - lastSnapshot > SNAPSHOT_GAP_MS) {
                    undoStack.push(new SpannableStringBuilder(s));
                    if (undoStack.size() > MAX_HISTORY) undoStack.removeLast();
                    lastSnapshot = now;
                }
                redoStack.clear();
            }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                updateHistoryButtons();
                updateCounter();
            }
        });
        titleInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { updateCounter(); }
        });

        restoreDraft();
        updateHistoryButtons();
        updateCounter();
        bodyInput.requestFocus();
    }

    // ------------------------------------------------------------ drafts

    private String draftKey() { return peer + "#article"; }

    private void restoreDraft() {
        String draft = DraftStore.get(this, draftKey());
        if (draft == null || draft.isEmpty()) return;
        int sep = draft.indexOf(DRAFT_SEP);
        if (sep < 0) {
            titleInput.setText(draft);
            return;
        }
        titleInput.setText(draft.substring(0, sep));
        bodyInput.setText(RichText.fromHtml(draft.substring(sep + 1)));
        try { bodyInput.setSelection(bodyInput.getText().length()); } catch (Throwable ignored) {}
    }

    private boolean hasContent() {
        return titleInput.getText().toString().trim().length() > 0
                || bodyInput.getText().toString().trim().length() > 0;
    }

    private void saveDraft() {
        if (sent) return;
        if (!hasContent()) {
            DraftStore.clear(this, draftKey());
            return;
        }
        String body = RichText.toHtml(bodyInput.getText()).trim();
        DraftStore.save(this, draftKey(),
                titleInput.getText().toString().trim() + DRAFT_SEP + body);
    }

    @Override protected void onPause() {
        saveDraft();
        super.onPause();
    }

    @Override public void onBackPressed() {
        if (hasContent() && !sent) {
            saveDraft();
            Toast.makeText(this, R.string.article_draft_saved, Toast.LENGTH_SHORT).show();
        }
        super.onBackPressed();
    }

    // ------------------------------------------------------------ formatting

    private void applyHeading(int level) {
        RichText.toggleHeading(bodyInput, level);
        bodyInput.requestFocus();
    }

    /** Add or remove a bullet/numbered prefix on every selected line. */
    private void toggleList(boolean numbered) {
        Editable text = bodyInput.getText();
        if (text == null) return;
        int selStart = Math.max(0, bodyInput.getSelectionStart());
        int selEnd = Math.max(0, bodyInput.getSelectionEnd());
        int from = Math.min(selStart, selEnd);
        int to = Math.max(selStart, selEnd);

        int lineStart = 0;
        for (int i = Math.max(0, from - 1); i < text.length() && i >= 0; i--) {
            if (text.charAt(i) == '\n') { lineStart = i + 1; break; }
        }
        int lineEnd = text.length();
        for (int i = Math.min(to, text.length()); i < text.length(); i++) {
            if (text.charAt(i) == '\n') { lineEnd = i; break; }
        }
        if (lineEnd <= lineStart) return;

        String block = text.subSequence(lineStart, lineEnd).toString();
        String[] lines = block.split("\n", -1);
        boolean allMarked = true;
        for (String line : lines) {
            if (line.trim().isEmpty()) continue;
            if (!isListLine(line, numbered)) { allMarked = false; break; }
        }
        StringBuilder out = new StringBuilder();
        int n = 0;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (i > 0) out.append('\n');
            String stripped = stripListPrefix(line);
            if (line.trim().isEmpty()) {
                out.append(line);
                continue;
            }
            if (allMarked) {
                out.append(stripped);
            } else {
                n++;
                out.append(numbered ? (n + ". ") : "\u2022 ").append(stripped);
            }
        }
        int newEnd = lineStart + out.length();
        text.replace(lineStart, lineEnd, out.toString());
        try { bodyInput.setSelection(Math.min(newEnd, text.length())); } catch (Throwable ignored) {}
        bodyInput.requestFocus();
    }

    private static boolean isListLine(String line, boolean numbered) {
        String t = line.trim();
        if (numbered) {
            int dot = t.indexOf(". ");
            if (dot <= 0) return false;
            for (int i = 0; i < dot; i++) if (!Character.isDigit(t.charAt(i))) return false;
            return true;
        }
        return t.startsWith("\u2022 ");
    }

    private static String stripListPrefix(String line) {
        String t = line;
        int indent = 0;
        while (indent < t.length() && t.charAt(indent) == ' ') indent++;
        String body = t.substring(indent);
        if (body.startsWith("\u2022 ")) return t.substring(0, indent) + body.substring(2);
        int dot = body.indexOf(". ");
        if (dot > 0 && dot <= 3) {
            boolean digits = true;
            for (int i = 0; i < dot; i++) if (!Character.isDigit(body.charAt(i))) digits = false;
            if (digits) return t.substring(0, indent) + body.substring(dot + 2);
        }
        return t;
    }

    // ------------------------------------------------------------ undo / redo

    private void undo() {
        if (undoStack.isEmpty()) return;
        redoStack.push(new SpannableStringBuilder(bodyInput.getText()));
        restore(undoStack.pop());
    }

    private void redo() {
        if (redoStack.isEmpty()) return;
        undoStack.push(new SpannableStringBuilder(bodyInput.getText()));
        restore(redoStack.pop());
    }

    private void restore(SpannableStringBuilder snapshot) {
        restoring = true;
        try {
            bodyInput.setText(snapshot);
            try {
                bodyInput.setSelection(Math.min(snapshot.length(), bodyInput.getText().length()));
            } catch (Throwable ignored) {}
        } finally {
            restoring = false;
        }
        updateHistoryButtons();
        updateCounter();
    }

    private void updateHistoryButtons() {
        if (undoButton != null) {
            undoButton.setAlpha(undoStack.isEmpty() ? 0.4f : 1f);
            undoButton.setEnabled(!undoStack.isEmpty());
        }
        if (redoButton != null) {
            redoButton.setAlpha(redoStack.isEmpty() ? 0.4f : 1f);
            redoButton.setEnabled(!redoStack.isEmpty());
        }
    }

    private void updateCounter() {
        if (counter == null) return;
        String body = bodyInput.getText().toString().trim();
        if (body.isEmpty()) {
            counter.setText("");
            return;
        }
        int words = body.split("\\s+").length;
        counter.setText(getString(R.string.article_counter, words, body.length()));
    }

    // ------------------------------------------------------------ send

    private void send() {
        String title = titleInput.getText().toString().trim();
        String bodyHtml = RichText.toHtml(bodyInput.getText()).trim();
        if (title.isEmpty() && RichText.toPlain(bodyHtml).trim().isEmpty()) {
            Toast.makeText(this, R.string.article_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        final String text = Article.build(title, bodyHtml);
        new Thread(() -> {
            boolean ok;
            try {
                ok = XmppManager.get(this).sendChannelMessage(peer, text);
            } catch (Throwable t) {
                ok = false;
            }
            final boolean success = ok;
            runOnUiThread(() -> {
                if (!success) {
                    Toast.makeText(this, R.string.article_send_failed, Toast.LENGTH_SHORT).show();
                    return;
                }
                sent = true;
                DraftStore.clear(this, draftKey());
                Toast.makeText(this, R.string.article_sent, Toast.LENGTH_SHORT).show();
                finish();
            });
        }, "article-send").start();
    }
}
