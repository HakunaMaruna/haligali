package com.haligali.messenger.ui;

import android.content.Context;
import android.util.AttributeSet;
import android.view.KeyEvent;

import androidx.appcompat.widget.AppCompatEditText;

/** EditText that reports selection changes and handles formatting shortcuts. */
public class RichEditText extends AppCompatEditText {

    public interface SelectionListener {
        void onSelectionChanged(int start, int end);
    }

    public interface ShortcutListener {
        void onStyleShortcut(RichText.Style style);
        void onLinkShortcut();
        void onEscape();
    }

    private SelectionListener selectionListener;
    private ShortcutListener shortcutListener;

    public RichEditText(Context context) { super(context); }
    public RichEditText(Context context, AttributeSet attrs) { super(context, attrs); }
    public RichEditText(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public void setSelectionListener(SelectionListener listener) {
        this.selectionListener = listener;
    }

    public void setShortcutListener(ShortcutListener listener) {
        this.shortcutListener = listener;
    }

    @Override protected void onSelectionChanged(int selStart, int selEnd) {
        super.onSelectionChanged(selStart, selEnd);
        if (selectionListener != null) selectionListener.onSelectionChanged(selStart, selEnd);
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (shortcutListener != null && keyCode == KeyEvent.KEYCODE_ESCAPE) {
            shortcutListener.onEscape();
            return true;
        }
        if (shortcutListener != null && (event.isCtrlPressed() || event.isMetaPressed())) {
            boolean shift = event.isShiftPressed();
            switch (keyCode) {
                case KeyEvent.KEYCODE_B:
                    if (!shift) { shortcutListener.onStyleShortcut(RichText.Style.BOLD); return true; }
                    break;
                case KeyEvent.KEYCODE_I:
                    if (!shift) { shortcutListener.onStyleShortcut(RichText.Style.ITALIC); return true; }
                    break;
                case KeyEvent.KEYCODE_U:
                    if (!shift) { shortcutListener.onStyleShortcut(RichText.Style.UNDERLINE); return true; }
                    break;
                case KeyEvent.KEYCODE_X:
                    if (shift) { shortcutListener.onStyleShortcut(RichText.Style.STRIKE); return true; }
                    break;
                case KeyEvent.KEYCODE_M:
                    if (shift) { shortcutListener.onStyleShortcut(RichText.Style.MONO); return true; }
                    break;
                case KeyEvent.KEYCODE_K:
                    if (!shift) { shortcutListener.onLinkShortcut(); return true; }
                    break;
                default:
                    break;
            }
        }
        return super.onKeyDown(keyCode, event);
    }
}
