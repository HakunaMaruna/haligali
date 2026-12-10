package com.haligali.messenger.ui;

import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.JsPromptResult;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.haligali.messenger.R;
import com.haligali.messenger.XmppManager;
import com.haligali.messenger.util.Article;
import com.haligali.messenger.util.DraftStore;

import org.json.JSONObject;

import java.util.Locale;

/**
 * Full-screen article editor for channel posts.
 *
 * The body is a real document editor (Quill) inside a local WebView page, so
 * every style is visible while typing: headings look like headings, lists look
 * like lists. The title stays a native field above the page. On send the page
 * returns plain HTML in the app's small safe subset.
 */
public class ArticleEditorActivity extends AppCompatActivity {

    public static final String EXTRA_PEER = "peer";
    public static final String EXTRA_CHANNEL = "channel";

    private static final String DRAFT_SEP = "\u001F";
    private static final String EDITOR_URL = "file:///android_asset/article_editor/index.html";

    private String peer;
    private EditText titleInput;
    private WebView bodyView;
    private TextView counter;
    private ImageButton sendButton;

    private String bodyHtml = "";
    private int bodyWords;
    private int bodyChars;
    private String pendingDraft;
    private boolean pageReady;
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
        bodyView = findViewById(R.id.articleBody);
        counter = findViewById(R.id.articleCounter);
        sendButton = findViewById(R.id.articleSend);

        View close = findViewById(R.id.articleClose);
        if (close != null) close.setOnClickListener(v -> finish());
        if (sendButton != null) sendButton.setOnClickListener(v -> send());

        titleInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { updateCounter(); }
        });

        readDraft();
        updateCounter();
        setUpEditor();
    }

    // ------------------------------------------------------------ editor page

    private void setUpEditor() {
        WebSettings settings = bodyView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(false);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setTextZoom(100);

        bodyView.setBackgroundColor(ContextCompat.getColor(this, R.color.screen_bg));
        bodyView.setVerticalScrollBarEnabled(false);
        bodyView.addJavascriptInterface(new Bridge(), "AndroidEditor");
        bodyView.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onJsPrompt(WebView view, String url, String message,
                                                String defaultValue, JsPromptResult result) {
                final EditText input = new EditText(ArticleEditorActivity.this);
                input.setText(defaultValue == null ? "" : defaultValue);
                input.setSingleLine(true);
                input.setHint("https://");
                final boolean[] done = {false};
                AlertDialog dialog = new AlertDialog.Builder(ArticleEditorActivity.this)
                        .setTitle(message)
                        .setView(input)
                        .setPositiveButton(android.R.string.ok, (d, w) -> {
                            done[0] = true;
                            result.confirm(input.getText().toString().trim());
                        })
                        .setNegativeButton(android.R.string.cancel, (d, w) -> {
                            done[0] = true;
                            result.cancel();
                        })
                        .create();
                dialog.setOnDismissListener(d -> {
                    if (!done[0]) result.cancel();
                });
                dialog.show();
                return true;
            }
        });
        bodyView.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                pageReady = true;
                view.evaluateJavascript("window.__init(" + JSONObject.quote(
                        getString(R.string.article_body_hint)) + ", " + JSONObject.quote(themeJson()) + ")", null);
                if (pendingDraft != null) {
                    setBodyHtml(pendingDraft);
                    pendingDraft = null;
                }
            }
        });
        bodyView.loadUrl(EDITOR_URL);
    }

    /** Colours of the article page, so it matches the screen in light and dark mode. */
    private String themeJson() {
        int accent = ContextCompat.getColor(this, R.color.hg_primary);
        int surface = ColorUtils.blendARGB(ContextCompat.getColor(this, R.color.screen_bg),
                ContextCompat.getColor(this, R.color.text_primary), 0.06f);
        try {
            JSONObject json = new JSONObject();
            json.put("bg", hex(ContextCompat.getColor(this, R.color.screen_bg)));
            json.put("surface", hex(surface));
            json.put("fg", hex(ContextCompat.getColor(this, R.color.text_primary)));
            json.put("muted", hex(ContextCompat.getColor(this, R.color.text_secondary)));
            json.put("accent", hex(accent));
            json.put("line", rgba(ContextCompat.getColor(this, R.color.text_secondary), 0.16f));
            return json.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private static String hex(int color) {
        return String.format(Locale.US, "#%06X", 0xFFFFFF & color);
    }

    private static String rgba(int color, float alpha) {
        return String.format(Locale.US, "rgba(%d,%d,%d,%.2f)",
                Color.red(color), Color.green(color), Color.blue(color), alpha);
    }

    private void setBodyHtml(String html) {
        if (bodyView == null) return;
        String safe = html == null ? "" : html;
        if (!pageReady) {
            pendingDraft = safe;
            return;
        }
        bodyView.evaluateJavascript("window.__setHtml(" + JSONObject.quote(safe) + ")", null);
    }

    private final class Bridge {
        @JavascriptInterface
        public void onChange(final String html, final int words, final int chars) {
            runOnUiThread(() -> {
                bodyHtml = html == null ? "" : html;
                bodyWords = Math.max(0, words);
                bodyChars = Math.max(0, chars);
                updateCounter();
            });
        }
    }

    // ------------------------------------------------------------ drafts

    private String draftKey() { return peer + "#article"; }

    private void readDraft() {
        String draft = DraftStore.get(this, draftKey());
        if (draft == null || draft.isEmpty()) return;
        int sep = draft.indexOf(DRAFT_SEP);
        if (sep < 0) {
            titleInput.setText(draft);
            return;
        }
        titleInput.setText(draft.substring(0, sep));
        pendingDraft = draft.substring(sep + 1);
    }

    private boolean hasContent() {
        return titleInput.getText().toString().trim().length() > 0
                || bodyWords > 0
                || bodyChars > 0;
    }

    private void saveDraft() {
        if (sent) return;
        if (!hasContent()) {
            DraftStore.clear(this, draftKey());
            return;
        }
        DraftStore.save(this, draftKey(),
                titleInput.getText().toString().trim() + DRAFT_SEP + bodyHtml.trim());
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

    @Override protected void onDestroy() {
        if (bodyView != null) {
            bodyView.removeJavascriptInterface("AndroidEditor");
            bodyView.destroy();
        }
        super.onDestroy();
    }

    private void updateCounter() {
        if (counter == null) return;
        if (bodyChars <= 0) {
            counter.setText("");
            return;
        }
        counter.setText(getString(R.string.article_counter, bodyWords, bodyChars));
    }

    // ------------------------------------------------------------ send

    private void send() {
        if (bodyView == null || !pageReady) {
            sendHtml(bodyHtml);
            return;
        }
        bodyView.evaluateJavascript("window.__html ? window.__html() : ''", value ->
                sendHtml(jsonString(value)));
    }

    private static String jsonString(String raw) {
        if (raw == null || raw.equals("null")) return "";
        try {
            return new org.json.JSONArray("[" + raw + "]").getString(0);
        } catch (Throwable t) {
            return "";
        }
    }

    private void sendHtml(String html) {
        String title = titleInput.getText().toString().trim();
        String body = html == null ? "" : html.trim();
        if (title.isEmpty() && RichText.toPlain(body).trim().isEmpty()) {
            Toast.makeText(this, R.string.article_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        final String text = Article.build(title, body);
        if (sendButton != null) sendButton.setEnabled(false);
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
                    if (sendButton != null) sendButton.setEnabled(true);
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
