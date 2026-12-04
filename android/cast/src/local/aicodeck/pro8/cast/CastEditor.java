package local.aicodeck.pro8.cast;

import android.content.Context;
import android.view.KeyEvent;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.widget.EditText;

/** Local IME composition. The remote queue sees explicit commits and discrete edit keys only. */
final class CastEditor extends EditText {
    interface Submit {
        boolean text(String value);
        boolean key(int code, int flags);
    }

    private final Submit submit;
    private boolean live;
    private int batchDepth;
    private boolean needsTrim;
    private long lastActionTime;
    private int lastActionCode;

    CastEditor(Context context, Submit submit) {
        super(context);
        this.submit = submit;
    }

    void live(boolean next) {
        live = next;
        batchDepth = 0;
        needsTrim = false;
        lastActionTime = 0;
        lastActionCode = 0;
    }

    private boolean composing() { return BaseInputConnection.getComposingSpanStart(getText()) >= 0; }

    @Override public InputConnection onCreateInputConnection(EditorInfo info) {
        InputConnection base = super.onCreateInputConnection(info);
        if (base == null || !live) return base;
        return new InputConnectionWrapper(base, false) {
            @Override public boolean beginBatchEdit() {
                batchDepth++;
                return super.beginBatchEdit();
            }

            @Override public boolean endBatchEdit() {
                boolean result = super.endBatchEdit();
                if (batchDepth > 0) batchDepth--;
                trimAfterCommit();
                return result;
            }

            @Override public boolean commitText(CharSequence text, int cursor) {
                if (text == null || !live) return false;
                boolean result = super.commitText(text, cursor);
                if (result && text.length() != 0) {
                    submit.text(text.toString());
                    needsTrim = true;
                    trimAfterCommit();
                }
                return result;
            }

            @Override public boolean deleteSurroundingText(int before, int after) {
                if (!live) return false;
                if (composing()) return super.deleteSurroundingText(before, after);
                return deleteRemote(before, after);
            }

            @Override public boolean deleteSurroundingTextInCodePoints(int before, int after) {
                if (!live) return false;
                if (composing()) return super.deleteSurroundingTextInCodePoints(before, after);
                return deleteRemote(before, after);
            }

            @Override public boolean performEditorAction(int action) {
                if (live && !composing() && (action == EditorInfo.IME_ACTION_DONE ||
                    action == EditorInfo.IME_ACTION_SEND || action == EditorInfo.IME_NULL)) {
                    lastActionCode = 36;
                    lastActionTime = android.os.SystemClock.uptimeMillis();
                    return submit.key(36,0);
                }
                return super.performEditorAction(action);
            }
        };
    }

    private boolean deleteRemote(int before, int after) {
        if ((before == 1 && after == 0) || (before == 0 && after == 1)) {
            lastActionCode=before==1?51:117;
            lastActionTime=android.os.SystemClock.uptimeMillis();
            return submit.key(lastActionCode,0);
        }
        return before == 0 && after == 0;
    }

    private void trimAfterCommit() {
        if (!live || batchDepth != 0 || !needsTrim || composing()) return;
        needsTrim = false;
        getText().clear();
    }

    @Override public boolean onKeyDown(int code, KeyEvent event) {
        if (!live || composing()) return super.onKeyDown(code,event);
        int remote;
        switch (code) {
            case KeyEvent.KEYCODE_DEL: remote=51; break;
            case KeyEvent.KEYCODE_FORWARD_DEL: remote=117; break;
            case KeyEvent.KEYCODE_DPAD_LEFT: remote=123; break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: remote=124; break;
            case KeyEvent.KEYCODE_DPAD_UP: remote=126; break;
            case KeyEvent.KEYCODE_DPAD_DOWN: remote=125; break;
            case KeyEvent.KEYCODE_ENTER: remote=36; break;
            case KeyEvent.KEYCODE_TAB: remote=48; break;
            case KeyEvent.KEYCODE_ESCAPE: remote=53; break;
            default:
                int state = event.getMetaState();
                int flags = (event.isMetaPressed()?1:0) | (event.isAltPressed()?2:0) |
                    (event.isCtrlPressed()?4:0) | (event.isShiftPressed()?8:0);
                if ((flags&7)!=0 && code>=KeyEvent.KEYCODE_A && code<=KeyEvent.KEYCODE_Z) {
                    return submit.key(DeckSettings.KEYS[code-KeyEvent.KEYCODE_A],flags);
                }
                int unicode=event.getUnicodeChar(state);
                if (unicode >= 32 && Character.isValidCodePoint(unicode)) {
                    submit.text(new String(Character.toChars(unicode)));
                    return true;
                }
                return super.onKeyDown(code, event);
        }
        // A soft editor action may be followed by a synthetic Enter key in the same dispatch.
        if (remote == lastActionCode && event.getDeviceId() < 0 && event.getEventTime() >= lastActionTime &&
            event.getEventTime()-lastActionTime < 32) {
            lastActionCode=0;
            return true;
        }
        int flags=(event.isMetaPressed()?1:0)|(event.isAltPressed()?2:0)|
            (event.isCtrlPressed()?4:0)|(event.isShiftPressed()?8:0);
        submit.key(remote,flags);
        return true;
    }
}
