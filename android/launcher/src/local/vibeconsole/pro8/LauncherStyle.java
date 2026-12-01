package local.vibeconsole.pro8;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.widget.TextView;

final class LauncherStyle {
    static final int BACKGROUND = 0xff10141b;
    static final int CARD = 0xff1b222d;
    static final int TEXT = 0xfff4f6fa;
    static final int SECONDARY = 0xffa9b5c5;
    static final int ACCENT = 0xff8bcbff;
    static final int RAIL = 0xff161d28;
    private final Context context;
    private boolean light;

    LauncherStyle(Context context) {
        this.context = context;
    }

    void setLight(boolean light) {
        this.light = light;
    }

    int color(int value) {
        if (!light) return value;
        switch (value) {
            case BACKGROUND: return 0xfff2f5fa;
            case RAIL: return 0xfff2f5fa;
            case CARD: return 0xffffffff;
            case TEXT: return 0xff172132;
            case SECONDARY: return 0xff46556b;
            case ACCENT: return 0xff245ea8;
            case 0xff2a415c: return 0xffe0ebf8;
            case 0xff30475e: return 0xffc9def5;
            default: return value;
        }
    }

    int dp(float size) {
        return Math.round(size * context.getResources().getDisplayMetrics().density);
    }

    TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextColor(color(color));
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setIncludeFontPadding(false);
        return view;
    }

    GradientDrawable rounded(int color, int radius, int border) {
        GradientDrawable result = new GradientDrawable();
        result.setColor(color);
        result.setCornerRadius(dp(radius));
        if (border != Color.TRANSPARENT) result.setStroke(dp(2), border);
        return result;
    }

    StateListDrawable control(int color, int radius) {
        StateListDrawable result = new StateListDrawable();
        result.addState(new int[]{android.R.attr.state_pressed}, rounded(color(0xff30475e), radius, color(ACCENT)));
        result.addState(new int[]{android.R.attr.state_focused}, rounded(color(color), radius, color(ACCENT)));
        result.addState(new int[0], rounded(color(color), radius, Color.TRANSPARENT));
        return result;
    }
}
