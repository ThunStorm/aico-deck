package local.aicodeck.pro8.cast;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.UUID;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class CastActivity extends Activity implements SurfaceHolder.Callback {
    private FrameLayout root;
    private SurfaceView video;
    private LinearLayout panel;
    private TextView status;
    private Button source, windowFit, retry;
    private TextView watchOnly;
    private CastConnection session;
    private TouchControls touch;
    private Surface surface;
    private String token;
    private String reopenRequest;
    private final BroadcastReceiver reopenGrant = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!active || reopenRequest == null ||
                !reopenRequest.equals(intent.getStringExtra("request"))) return;
            acceptToken(intent.getStringExtra("token"));
        }
    };
    private boolean active;
    private boolean awaitingUser;
    private int recoveries;
    private long firstFrameAt, displayedGeneration;
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) return;
            stopForLifecycle(2, "屏幕已关闭，可手动重连");
        }
    };
    private int width, height;
    private boolean windowSource;
    private boolean fillWindow = true;
    private AlertDialog sourcesDialog;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setTurnScreenOn(true);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        video = new SurfaceView(this);
        video.getHolder().addCallback(this);
        root.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        touch = new TouchControls(video, (action, x, y, dx, dy) -> {
            if (session != null) session.sendTouch(action, x, y, dx, dy, displayedGeneration);
        });
        video.setOnTouchListener(touch);

        panel = new LinearLayout(this);
        panel.setGravity(Gravity.CENTER);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(0xff141821);
        root.addView(panel, new FrameLayout.LayoutParams(-1, -1));
        TextView title = new TextView(this);
        title.setText("Aico Deck 有线投屏");
        title.setTextSize(30);
        panel.addView(title);
        status = new TextView(this);
        status.setTextSize(18);
        status.setGravity(Gravity.CENTER);
        status.setPadding(12, 18, 12, 12);
        panel.addView(status);
        retry = new Button(this);
        retry.setText("重连");
        retry.setVisibility(View.GONE);
        retry.setOnClickListener(view -> {
            awaitingUser = false;
            recoveries = 0;
            startIfReady();
        });
        panel.addView(retry);
        watchOnly = new TextView(this);
        watchOnly.setText("仅观看");
        watchOnly.setGravity(Gravity.CENTER);
        watchOnly.setBackgroundColor(0xa8141821);
        FrameLayout.LayoutParams badge = new FrameLayout.LayoutParams(dp(84), dp(35), Gravity.BOTTOM | Gravity.RIGHT);
        badge.setMargins(0, 0, dp(8), dp(2));
        root.addView(watchOnly, badge);

        LinearLayout tools = new LinearLayout(this);
        FrameLayout.LayoutParams toolbar = new FrameLayout.LayoutParams(-2, dp(40), Gravity.BOTTOM | Gravity.LEFT);
        toolbar.setMargins(dp(6), 0, 0, 0);
        root.addView(tools, toolbar);
        Button exit = new Button(this);
        exit.setText("退出");
        exit.setContentDescription("退出投屏");
        tools.addView(exit, new LinearLayout.LayoutParams(dp(68), -1));
        exit.setOnClickListener(view -> finish());
        source = new Button(this);
        source.setText("来源");
        tools.addView(source, new LinearLayout.LayoutParams(dp(75), -1));
        source.setOnClickListener(view -> {
            if (session == null) return;
            touch.reset(true);
            session.requestSources();
        });
        windowFit = new Button(this);
        windowFit.setText("适应");
        windowFit.setVisibility(View.GONE);
        tools.addView(windowFit, new LinearLayout.LayoutParams(dp(75), -1));
        windowFit.setOnClickListener(view -> {
            fillWindow = !fillWindow;
            windowFit.setText(fillWindow ? "适应" : "填充");
            fitVideo();
        });
        root.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> fitVideo());
        setContentView(root);
        // The system can recreate a prior task on wake. Only a fresh launch may
        // start a session without a press on the reconnect button.
        awaitingUser = state != null;
        receiveLaunch(getIntent(), state == null);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        receiveLaunch(intent, true);
    }

    private void receiveLaunch(Intent intent, boolean explicit) {
        // Android checks DUMP before resolving UsbStart. The public launcher
        // alias ignores all inputs and retains any already authorized session.
        String entry = intent.getComponent() == null ? "" : intent.getComponent().getClassName();
        if ((getPackageName() + ".UsbStart").equals(entry)) {
            String next = intent.getStringExtra("token");
            intent.removeExtra("token");
            if (explicit) acceptToken(next);
        }
        if (session != null) return;
        if (explicit && (getPackageName() + ".Launcher").equals(entry)) {
            awaitingUser = false;
            recoveries = 0;
        }
        showWaiting(awaitingUser ? "投屏已停止，可手动重连" : "正在等待 Mac 有线投屏…");
        retry.setVisibility(awaitingUser ? View.VISIBLE : View.GONE);
        startIfReady();
    }

    private void acceptToken(String next) {
        if (next == null || !next.matches("[a-f0-9]{32}") || next.equals(token)) return;
        stop(0);
        awaitingUser = false;
        token = next;
        startIfReady();
    }

    @Override public void onResume() {
        super.onResume();
        active = true;
        registerReceiver(reopenGrant, new IntentFilter(getPackageName() + ".REOPEN_GRANT"),
            "android.permission.DUMP", null);
        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        immersive();
        startIfReady();
    }

    @Override public void onPause() {
        active = false;
        unregisterReceiver(reopenGrant);
        unregisterReceiver(screenOff);
        stopForLifecycle(1, "投屏已停止，可手动重连");
        super.onPause();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) immersive();
        else if (touch != null) touch.reset(true);
    }

    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private void stop(int reason) {
        if (sourcesDialog != null) {
            sourcesDialog.dismiss();
            sourcesDialog = null;
        }
        source.setVisibility(View.GONE);
        windowFit.setVisibility(View.GONE);
        touch.reset(false);
        displayedGeneration = 0;
        CastConnection old = session;
        session = null;
        reopenRequest = null;
        if (old != null) old.close(reason);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void stopForLifecycle(int reason, String message) {
        awaitingUser = true;
        token = null;
        recoveries = 0;
        stop(reason);
        showWaiting(message);
        retry.setVisibility(View.VISIBLE);
    }

    private void showWaiting(String message) {
        touch.setEnabled(false);
        displayedGeneration = 0;
        if (sourcesDialog != null) {
            sourcesDialog.dismiss();
            sourcesDialog = null;
        }
        windowFit.setVisibility(View.GONE);
        video.setContentDescription(null);
        panel.setVisibility(View.VISIBLE);
        status.setText(message);
        watchOnly.setVisibility(View.GONE);

        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    @Override public void surfaceCreated(SurfaceHolder holder) {
        surface = holder.getSurface();
        startIfReady();
    }

    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        fitVideo();
    }

    @Override public void surfaceDestroyed(SurfaceHolder holder) {
        surface = null;
        stopForLifecycle(3, "显示区域已关闭，可手动重连");
    }

    private void fitVideo() {
        if (width <= 0 || height <= 0 || root.getWidth() <= 0 || root.getHeight() <= 0) return;
        double scale = Math.min((double) root.getWidth() / width, (double) root.getHeight() / height);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) video.getLayoutParams();
        int w = (int) (width * scale), h = (int) (height * scale);
        w = Math.max(1, w);
        h = Math.max(1, h);
        float zoom = windowSource && fillWindow
            ? Math.max((float) root.getWidth() / w, (float) root.getHeight() / h) : 1f;
        if (params.width == w && params.height == h && video.getScaleX() == zoom) return;
        touch.reset(true);
        if (params.width != w || params.height != h) {
            params.width = w;
            params.height = h;
            video.setLayoutParams(params);
        }
        // View dispatch inverts the same transform for MotionEvent local coordinates.
        video.setScaleX(zoom);
        video.setScaleY(zoom);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void showSources(CastConnection from, long generation, String payload) {
        if (session != from || !from.isCurrent(generation) || !hasWindowFocus()) return;
        try {
            JSONArray data = new JSONArray(payload);
            String[] names = new String[data.length()];
            String[] ids = new String[data.length()];
            int selected = -1;
            for (int i = 0; i < names.length; i++) {
                JSONObject item = data.getJSONObject(i);
                names[i] = item.getString("title");
                ids[i] = item.getString("id");
                if (item.optBoolean("selected")) selected = i;
            }
            if (sourcesDialog != null) sourcesDialog.dismiss();
            sourcesDialog = new AlertDialog.Builder(this).setTitle("Mac 投屏来源")
                .setSingleChoiceItems(names, selected, (dialog, row) -> {
                    dialog.dismiss();
                    if (session != from || !from.isCurrent(generation)) return;
                    showWaiting("正在切换来源…");
                    from.selectSource(ids[row], generation);
                })
                .setNegativeButton("返回", null).create();
            sourcesDialog.show();
        } catch (JSONException ignored) {
            status.setText("无法读取 Mac 的来源列表");
        }
    }

    private boolean interactive() {
        return getSystemService(PowerManager.class).isInteractive() &&
            !getSystemService(KeyguardManager.class).isKeyguardLocked();
    }

    private void startIfReady() {
        if (session != null || surface == null || !active || awaitingUser || !interactive()) return;
        retry.setVisibility(View.GONE);
        firstFrameAt = 0;
        reopenRequest = token == null ? UUID.randomUUID().toString().replace("-", "") : null;
        session = new CastConnection(this, surface, token, reopenRequest, new CastConnection.Listener() {
            @Override public void waiting(CastConnection from, String reason) {
                runOnUiThread(() -> { if (session == from) showWaiting(reason); });
            }

            @Override public void ended(CastConnection from, boolean canRetry, String reason) {
                runOnUiThread(() -> {
                    if (session != from) return;
                    if (firstFrameAt > 0 && SystemClock.elapsedRealtime() - firstFrameAt >= 5000) recoveries = 0;
                    stop(0);
                    if (canRetry && recoveries < 3 && active && !awaitingUser && interactive()) {
                        recoveries++;
                        showWaiting("正在恢复 Mac 有线投屏…");
                        startIfReady();
                    } else {
                        showWaiting(reason);
                        retry.setVisibility(View.VISIBLE);
                    }
                });
            }

            @Override public void authenticated(CastConnection from) {
                runOnUiThread(() -> { if (session == from) source.setVisibility(View.VISIBLE); });
            }

            @Override public void sources(CastConnection from, long generation, String list) {
                runOnUiThread(() -> showSources(from, generation, list));
            }

            @Override public void video(CastConnection from, int w, int h, boolean control, boolean window, long generation) {
                runOnUiThread(() -> {
                    if (session != from || !from.isCurrent(generation)) return;
                    if (firstFrameAt == 0) firstFrameAt = SystemClock.elapsedRealtime();
                    width = w;
                    height = h;
                    windowSource = window;
                    fitVideo();
                    displayedGeneration = generation;
                    windowFit.setVisibility(window ? View.VISIBLE : View.GONE);
                    touch.setEnabled(control);
                    video.setContentDescription(control ? "Mac 画面，可触控" : "Mac 画面，仅观看");
                    panel.setVisibility(View.GONE);
                    watchOnly.setVisibility(control ? View.GONE : View.VISIBLE);
                    source.setVisibility(View.VISIBLE);
                    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                });
            }
        });
        token = null;
        session.start();
    }
}
