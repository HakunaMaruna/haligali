package com.haligali.messenger.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import com.haligali.messenger.R;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Collapsible formatting toolbar above a composer.
 *
 * Collapsed it is a single compact "Aa" button. Expanded it shows the style
 * buttons and reflects the styles at the cursor.
 */
public final class RichTextPanel {

    private final RichEditText input;
    private final View root;
    private final View toggle;
    private final View scroll;
    private final Map<View, RichText.Style> styles = new LinkedHashMap<>();
    private boolean expanded;
    private ValueAnimator animator;

    private RichTextPanel(View root, RichEditText input, View toggle, View scroll) {
        this.root = root;
        this.input = input;
        this.toggle = toggle;
        this.scroll = scroll;
    }

    /** Bind the panel that lives above {@code input} inside {@code root}. */
    public static RichTextPanel attach(View root, RichEditText input) {
        if (root == null || input == null) return null;
        View toggle = root.findViewById(R.id.formatToggle);
        View scroll = root.findViewById(R.id.formatScroll);
        if (toggle == null || scroll == null) return null;
        RichTextPanel panel = new RichTextPanel(root, input, toggle, scroll);
        panel.bind();
        return panel;
    }

    private void bind() {
        addButton(R.id.fmtBold, RichText.Style.BOLD);
        addButton(R.id.fmtItalic, RichText.Style.ITALIC);
        addButton(R.id.fmtUnderline, RichText.Style.UNDERLINE);
        addButton(R.id.fmtStrike, RichText.Style.STRIKE);
        addButton(R.id.fmtMono, RichText.Style.MONO);
        addButton(R.id.fmtCodeBlock, RichText.Style.CODE_BLOCK);
        addButton(R.id.fmtSpoiler, RichText.Style.SPOILER);
        addButton(R.id.fmtQuote, RichText.Style.QUOTE);
        addButton(R.id.fmtQuoteFold, RichText.Style.QUOTE_FOLD);

        View link = root.findViewById(R.id.fmtLink);
        if (link != null) {
            link.setOnClickListener(v -> {
                askLink();
                input.requestFocus();
                refresh();
            });
        }
        View plain = root.findViewById(R.id.fmtPlain);
        if (plain != null) {
            plain.setOnClickListener(v -> applyPlain());
        }

        toggle.setOnClickListener(v -> setExpanded(!expanded));
        toggle.setContentDescription(toggle.getContext().getString(R.string.format_expand));

        // Show the toolbar only while a text range is selected (so formatting
        // can be applied to it). For plain typing keep the toolbar and the Aa
        // toggle hidden to avoid stray UI (e.g. the pill rendering oddly on
        // some OEMs). Selection formatting is still offered on select.
        toggle.setVisibility(View.GONE);
        scroll.setVisibility(View.GONE);
        input.setSelectionListener((start, end) -> {
            refresh();
            boolean hasSelection = end > start;
            if (!hasSelection) {
                if (expanded) collapse();
                toggle.setVisibility(View.GONE);
            } else {
                toggle.setVisibility(View.VISIBLE);
                if (!expanded) setExpanded(true);
            }
        });
        input.setShortcutListener(new RichEditText.ShortcutListener() {
            @Override public void onStyleShortcut(RichText.Style style) {
                applyStyle(style);
            }
            @Override public void onLinkShortcut() {
                askLink();
                refresh();
            }
            @Override public void onClearShortcut() {
                applyPlain();
            }
            @Override public void onEscape() {
                collapse();
            }
        });
        input.addTextChangedListener(new RichText.Watcher(input, this::refresh));
    }

    private void addButton(int id, final RichText.Style style) {
        View button = root.findViewById(id);
        if (button == null) return;
        styles.put(button, style);
        button.setOnClickListener(v -> applyStyle(style));
    }

    /** Apply a style to the selection, or to the last one when the focus moved away. */
    private void applyStyle(RichText.Style style) {
        int[] range = input.actionRange();
        RichText.toggle(input, style, range[0], range[1]);
        input.clearSavedSelection();
        input.requestFocus();
        refresh();
    }

    private void applyPlain() {
        int[] range = input.actionRange();
        RichText.clearFormatting(input, range[0], range[1]);
        input.clearSavedSelection();
        input.requestFocus();
        refresh();
    }

    /** Highlight the styles that are active at the caret or selection. */
    public void refresh() {
        for (Map.Entry<View, RichText.Style> entry : styles.entrySet()) {
            entry.getKey().setSelected(RichText.isActive(input, entry.getValue()));
        }
    }

    public boolean isExpanded() { return expanded; }

    public void collapse() { setExpanded(false); }

    public void setExpanded(final boolean expand) {
        if (expanded == expand) return;
        expanded = expand;
        if (animator != null) animator.cancel();

        int width = scroll.getWidth();
        if (width <= 0) width = root.getWidth();
        if (width <= 0) width = root.getResources().getDisplayMetrics().widthPixels;
        scroll.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        final int target = expand && scroll.getMeasuredHeight() > 0
                ? scroll.getMeasuredHeight() : 0;
        final int from = scroll.getHeight() > 0 ? scroll.getHeight() : 0;

        scroll.setVisibility(View.VISIBLE);
        animator = ValueAnimator.ofInt(from, target);
        animator.setDuration(180);
        animator.addUpdateListener(a -> {
            int value = (int) a.getAnimatedValue();
            ViewGroup.LayoutParams lp = scroll.getLayoutParams();
            lp.height = value;
            scroll.setLayoutParams(lp);
            float fraction = target > 0 ? Math.min(1f, (float) value / target) : 0f;
            scroll.setAlpha(expand ? fraction : 1f - fraction);
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                ViewGroup.LayoutParams lp = scroll.getLayoutParams();
                if (expanded) {
                    lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                    scroll.setAlpha(1f);
                } else {
                    scroll.setVisibility(View.GONE);
                    scroll.setAlpha(1f);
                }
                scroll.setLayoutParams(lp);
            }
        });
        animator.start();
        toggle.setSelected(expand);
        toggle.setContentDescription(toggle.getContext().getString(
                expand ? R.string.format_collapse : R.string.format_expand));
        if (expand) refresh();
    }

    private void askLink() {
        final int[] range = input.actionRange();
        Context context = input.getContext();
        final EditText field = new EditText(context);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        field.setSingleLine(true);
        field.setHint(R.string.format_link_hint);
        int pad = Math.round(16 * context.getResources().getDisplayMetrics().density);
        field.setPadding(pad, pad, pad, pad);
        final AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.format_link_title)
                .setView(field)
                .setPositiveButton(android.R.string.ok, null)
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        dialog.setOnShowListener(d -> {
            field.requestFocus();
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String url = field.getText().toString().trim();
                if (!url.isEmpty()) {
                    String lower = url.toLowerCase(java.util.Locale.ROOT);
                    if (!lower.startsWith("http://") && !lower.startsWith("https://")
                            && !lower.startsWith("mailto:")) {
                        url = "https://" + url;
                    }
                    RichText.applyLink(input, url, range[0], range[1]);
                }
                dialog.dismiss();
                input.clearSavedSelection();
                input.requestFocus();
                refresh();
            });
        });
        dialog.show();
    }
}
