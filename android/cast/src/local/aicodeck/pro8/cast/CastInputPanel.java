package local.aicodeck.pro8.cast;

import android.app.Activity;
import android.graphics.Color;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import android.widget.TextView;

final class CastInputPanel extends LinearLayout {
    interface Actions {
        void key(int action, int code, int flags);
        boolean text(String value);
        boolean commit(String value);
        void review();
        void close();
        void clipboard(boolean pull);
    }

    private static final String[] MODIFIERS = {"⌘ Command", "⌥ Option", "⌃ Control", "⇧ Shift"};
    private final Activity activity;
    private final Actions actions;
    private final Button[] modifierKeys = new Button[4];
    private LinearLayout keyboard, composer;
    private CastEditor editor;
    private Button send, composerClose, reviewButton;
    private TextView focusStatus;
    private LinearLayout shortcutRow;
    private boolean live;
    private int flags;
    private boolean waitingForIme;
    private String pendingText;

    CastInputPanel(Activity activity, Actions actions) {
        super(activity);
        this.activity = activity;
        this.actions = actions;
        setOrientation(VERTICAL);
        setBackgroundColor(0xf5141821);
        setClickable(true);
    }

    void showKeyboard() {
        if (keyboard == null) {
            keyboard = new LinearLayout(activity);
            keyboard.setOrientation(VERTICAL);
            addView(keyboard, new LayoutParams(-1, -2));
            LinearLayout row = row(keyboard);
            key(row, "Esc", 53);
            int[] function = {122, 120, 99, 118, 96, 97, 98, 100, 101, 109, 103, 111};
            for (int i = 0; i < function.length; i++) key(row, "F" + (i + 1), function[i]);
            button(row, "关闭", actions::close);
            row = row(keyboard);
            keys(row, "1234567890-=", new int[] {18, 19, 20, 21, 23, 22, 26, 28, 25, 29, 27, 24});
            key(row, "退格", 51);
            key(row, "Delete", 117);
            row = row(keyboard);
            key(row, "Tab", 48);
            keys(row, "QWERTYUIOP[]", new int[] {12, 13, 14, 15, 17, 16, 32, 34, 31, 35, 33, 30});
            key(row, "Home", 115);
            key(row, "End", 119);
            row = row(keyboard);
            keys(row, "ASDFGHJKL;'", new int[] {0, 1, 2, 3, 5, 4, 38, 40, 37, 41, 39});
            key(row, "Enter", 36);
            key(row, "PgUp", 116);
            key(row, "PgDn", 121);
            row = row(keyboard);
            for (int i = 0; i < MODIFIERS.length; i++) {
                final int index = i;
                modifierKeys[i] = button(row, MODIFIERS[i], () -> toggleModifier(index));
            }
            keys(row, "ZXCVBNM,./", new int[] {6, 7, 8, 9, 11, 45, 46, 43, 47, 44});
            row = row(keyboard);
            key(row, "←", 123);
            key(row, "↑", 126);
            key(row, "↓", 125);
            key(row, "→", 124);
            key(row, "空格", 49);
            shortcut(row, "复制", 8, 1);
            shortcut(row, "粘贴", 9, 1);
            shortcut(row, "全选", 0, 1);
            shortcut(row, "撤销", 6, 1);
            shortcut(row, "查找", 3, 1);
            shortcut(row, "切换应用", 48, 1);
            button(row, "发给 Mac", () -> actions.clipboard(false));
            button(row, "从 Mac 取", () -> actions.clipboard(true));
        }
        keyboard.setVisibility(VISIBLE);
    }

    void showComposer(boolean live) {
        this.live = live;
        if (composer == null) {
            composer = row(this);
            editor = new CastEditor(activity, new CastEditor.Submit() {
                @Override public boolean text(String value) { return actions.commit(value); }
                @Override public boolean key(int code, int eventFlags) {
                    actions.key(2,code,flags | eventFlags);
                    clearModifiers();
                    return true;
                }
            });
            editor.setHint("输入文字后发送到 Mac");
            editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            editor.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
            editor.setMaxLines(3);
            editor.setSaveEnabled(false);
            composer.addView(editor, new LayoutParams(0, -2, 5));
            send = button(composer, "发送文字", () -> {
                if (BaseInputConnection.getComposingSpanStart(editor.getText()) >= 0) {
                    Toast.makeText(activity, "请先确认输入法候选词", Toast.LENGTH_SHORT).show();
                    return;
                }
                String value = editor.getText().toString();
                if (actions.text(value)) pendingText = value;
            });
            composerClose = button(composer, "关闭", actions::close);
            shortcutRow = row(this);
            focusStatus = new TextView(activity);
            focusStatus.setTextSize(14);
            focusStatus.setPadding(12, 0, 10, 0);
            shortcutRow.addView(focusStatus, new LayoutParams(0,-2,3));
            reviewButton = button(shortcutRow, "已核对", actions::review);
            reviewButton.setVisibility(GONE);
            for (int i=0; i<MODIFIERS.length; i++) {
                final int flag=i;
                button(shortcutRow, MODIFIERS[i].substring(0,1), () -> toggleModifier(flag));
            }
            key(shortcutRow,"Esc",53);
            key(shortcutRow,"←",123);
            key(shortcutRow,"→",124);
            key(shortcutRow,"Tab",48);
            key(shortcutRow,"Enter",36);
            button(shortcutRow,"关闭",actions::close);

        }
        editor.live(live);
        send.setVisibility(live ? GONE : VISIBLE);
        shortcutRow.setVisibility(live ? VISIBLE : GONE);
        composerClose.setVisibility(live ? GONE : VISIBLE);
        // Keep the local InputConnection alive for Sogou without rendering a second text field.
        editor.setLayoutParams(live ? new LayoutParams(1, 1) : new LayoutParams(0, -2, 5));
        editor.setAlpha(live ? 0f : 1f);
        editor.setImportantForAccessibility(live ? IMPORTANT_FOR_ACCESSIBILITY_NO : IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        editor.setHint(live ? "" : "输入文字后发送到 Mac");
        composer.setVisibility(VISIBLE);
        waitingForIme = true;
        showPendingIme();
    }

    boolean live() { return live && isShown(); }

    void focusStatus(String label, boolean review) {
        if (focusStatus == null) return;
        focusStatus.setText(label);
        reviewButton.setVisibility(review ? VISIBLE : GONE);
    }

    void showPendingIme() {
        if (!waitingForIme) return;
        editor.requestFocus();
        editor.post(() -> {
            if (waitingForIme && composer.isShown() && editor.hasWindowFocus() && editor.hasFocus()) {
                waitingForIme = !ime().showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    void textResult(boolean sent) {
        if (sent && pendingText != null && pendingText.contentEquals(editor.getText())) editor.getText().clear();
        pendingText = null;
    }

    void hidePanel() {
        waitingForIme = false;
        live = false;
        if (editor != null) editor.live(false);
        pendingText = null;
        clearModifiers();
        if (keyboard != null) keyboard.setVisibility(GONE);
        if (shortcutRow != null) shortcutRow.setVisibility(GONE);
        if (composer != null) {
            ime().hideSoftInputFromWindow(editor.getWindowToken(), 0);
            editor.getText().clear();
            editor.clearFocus();
            composer.setVisibility(GONE);
        }
    }

    void clearModifiers() {
        flags = 0;
        updateModifiers();
    }

    private InputMethodManager ime() { return activity.getSystemService(InputMethodManager.class); }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(row, new LayoutParams(-1, -2));
        return row;
    }

    private Button button(LinearLayout row, String title, Runnable action) {
        Button button = new Button(activity);
        button.setText(title);
        button.setAllCaps(false);
        button.setTextSize(16);
        button.setPadding(0, 0, 0, 0);
        button.setTextColor(Color.WHITE);
        row.addView(button, new LayoutParams(0, (int) (48 * getResources().getDisplayMetrics().density), 1));
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private void keys(LinearLayout row, String labels, int[] codes) {
        for (int i = 0; i < codes.length; i++) key(row, labels.substring(i, i + 1), codes[i]);
    }

    private void key(LinearLayout row, String title, int code) {
        button(row, title, () -> {
            actions.key(2, code, flags);
            clearModifiers();
        });
    }

    private void shortcut(LinearLayout row, String title, int code, int modifiers) {
        button(row, title, () -> {
            actions.key(2, code, modifiers);
            clearModifiers();
        });
    }

    private void toggleModifier(int index) {
        int bit = 1 << index;
        flags ^= bit;
        if (!live) actions.key((flags & bit) == 0 ? 0 : 1, index, 0);
        updateModifiers();
    }

    private void updateModifiers() {
        if (keyboard == null) return;
        for (int i = 0; i < MODIFIERS.length; i++) {
            boolean down = (flags & (1 << i)) != 0;
            modifierKeys[i].setText(down ? MODIFIERS[i] + " ✓" : MODIFIERS[i]);
            modifierKeys[i].setTextColor(down ? 0xff84cbff : Color.WHITE);
        }
    }
}
