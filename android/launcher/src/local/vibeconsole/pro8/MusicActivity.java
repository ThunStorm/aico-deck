package local.vibeconsole.pro8;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;

/** Full-screen host for the independent music APK. Its account and queue belong to this package. */
public final class MusicActivity extends Activity {
    private FrameLayout content;
    private MusicPane pane;
    private boolean resumed;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        content = new FrameLayout(this);
        content.setBackgroundColor(LauncherStyle.BACKGROUND);
        setContentView(content);
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        immerse();
        if (pane == null) {
            pane = new MusicPane(this, this::finish, this::releaseMusic, true);
            content.addView(pane.view(), new FrameLayout.LayoutParams(-1, -1));
            pane.setVisible(true);
        }
        pane.setForeground(true);
    }

    @Override protected void onPause() {
        resumed = false;
        if (pane != null) pane.setForeground(false);
        super.onPause();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) {
            immerse();
            if (resumed && pane != null) pane.setForeground(true);
        }
    }

    @Override public void onBackPressed() {
        if (pane != null) pane.back();
        else finish();
    }

    @Override protected void onDestroy() {
        if (pane != null) releaseMusic(pane);
        super.onDestroy();
    }

    private void releaseMusic(MusicPane candidate) {
        if (pane != candidate) return;
        pane = null;
        content.removeView(candidate.view());
        candidate.close();
    }

    private void immerse() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }
}
