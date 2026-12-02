package local.aicodeck.pro8.cast;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.UUID;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class CastActivity extends Activity implements SurfaceHolder.Callback {
    private FrameLayout root;
    private SurfaceView video;
    private LinearLayout panel;
    private TextView status;
    private Button retry, launchTools, adjustDone, watch, quality, soundButton;
    private LinearLayout tools;
    private SharedPreferences prefs;
    private final CastViewport viewport = new CastViewport();
    private final Rect lastToolBounds = new Rect();
    private long blockToolTapsUntil;
    private final Runnable hideTools = () -> {
        tools.getHitRect(lastToolBounds);
        blockToolTapsUntil = SystemClock.uptimeMillis() + 350;
        setToolsOpen(false);
    };
    private boolean toolsOpen, toolLeft, sound, adjusting, choosingSource;
    private boolean supported, macControl, receiverWatch, low;
    private int toolOpacity, adjustPointers;
    private float adjustX, adjustY, adjustDistance;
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
    private boolean windowSource, haveViewport, resetViewport;
    private AlertDialog sourcesDialog;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setTurnScreenOn(true);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.setMotionEventSplittingEnabled(false);
        prefs = getSharedPreferences("cast-ui", MODE_PRIVATE);
        toolLeft = prefs.getBoolean("toolsLeft", false);
        toolOpacity = prefs.getInt("toolsOpacity", 224);
        if (toolOpacity != 184 && toolOpacity != 246) toolOpacity = 224;
        sound = prefs.getBoolean("sound", true);
        video = new SurfaceView(this);
        video.getHolder().addCallback(this);
        root.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.TOP | Gravity.LEFT));
        video.setPivotX(0);
        video.setPivotY(0);
        touch = new TouchControls(root, viewport, (action, x, y, dx, dy) -> {
            if (session != null) session.sendTouch(action, x, y, dx, dy, displayedGeneration);
        });
        root.setOnTouchListener(this::onCanvasTouch);

        panel = new LinearLayout(this);
        panel.setGravity(Gravity.CENTER);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(0xff141821);
        panel.setClickable(true);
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
        panel.addView(button("退出投屏", this::finish));
        watchOnly = new TextView(this);
        watchOnly.setText("仅观看");
        watchOnly.setGravity(Gravity.CENTER);
        watchOnly.setBackgroundColor(0xa8141821);
        FrameLayout.LayoutParams badge = new FrameLayout.LayoutParams(dp(96), dp(40), Gravity.BOTTOM | Gravity.RIGHT);
        badge.setMargins(0, 0, dp(12), dp(8));
        watchOnly.setClickable(true);
        root.addView(watchOnly, badge);

        makeTools();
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
        displayedGeneration = 0;
        choosingSource = adjusting = toolsOpen = false;
        haveViewport = false;
        dismissMenu();
        touch.reset(false);
        updateTools();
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
        choosingSource = adjusting = false;
        dismissMenu();
        updateTools();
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
        viewport.layout(root.getWidth(), root.getHeight(), width, height);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) video.getLayoutParams();
        if (params.width != width || params.height != height) {
            params.width = width;
            params.height = height;
            video.setLayoutParams(params);
        }
        video.setScaleX(viewport.scale);
        video.setScaleY(viewport.scale);
        video.setTranslationX(viewport.left);
        video.setTranslationY(viewport.top);
    }

    private void makeTools() {
        launchTools = button("操作", () -> setToolsOpen(true));
        launchTools.setContentDescription("打开操作中心");
        root.addView(launchTools, new FrameLayout.LayoutParams(dp(64), dp(52)));
        tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.VERTICAL);
        tools.setPadding(dp(8), dp(6), dp(8), dp(6));
        tools.setClickable(true);
        root.addView(tools, new FrameLayout.LayoutParams(dp(176), -2));
        tool("收起", () -> setToolsOpen(false));
        tool("来源", () -> {
            if (session != null && displayedGeneration != 0) {
                choosingSource = true;
                session.requestSources();
            }
        });
        tool("视口", () -> chooseViewport());
        quality = tool("画质", () -> chooseQuality());
        watch = tool("仅观看", () -> configure(receiverWatch ? 2 : 1, "正在应用观看设置…"));
        soundButton = tool("声音", () -> {
            sound = !sound;
            prefs.edit().putBoolean("sound", sound).apply();
            if (session != null) session.setSound(sound);
            updateToolLabels();
        });
        tool("诊断", () -> openDiagnostics());
        tool("工具设置", () -> chooseToolSettings());
        tool("退出投屏", this::finish);
        adjustDone = button("完成画面调整", () -> {
            adjusting = false;
            adjustPointers = 0;
            updateTools();
        });
        FrameLayout.LayoutParams done = new FrameLayout.LayoutParams(dp(176), dp(52),
            Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        done.topMargin = dp(12);
        root.addView(adjustDone, done);
        placeTools();
        updateToolLabels();
        updateTools();
    }

    private Button button(String title, Runnable action) {
        Button button = new Button(this);
        button.setText(title);
        button.setTextSize(16);
        button.setAllCaps(false);
        button.setMinHeight(dp(48));
        button.setOnClickListener(view -> {
            action.run();
            scheduleHide();
        });
        return button;
    }

    private Button tool(String title, Runnable action) {
        Button button = button(title, action);
        tools.addView(button, new LinearLayout.LayoutParams(-1, dp(52)));
        button.setOnTouchListener((view, event) -> {
            root.removeCallbacks(hideTools);
            if (event.getActionMasked() == MotionEvent.ACTION_UP ||
                event.getActionMasked() == MotionEvent.ACTION_CANCEL) scheduleHide();
            return false;
        });
        button.setOnFocusChangeListener((view, focused) -> scheduleHide());
        return button;
    }

    private void setToolsOpen(boolean value) {
        touch.reset(true);
        toolsOpen = value;
        updateTools();
    }

    private void scheduleHide() {
        if (root == null) return;
        root.removeCallbacks(hideTools);
        if (toolsOpen && displayedGeneration != 0 && sourcesDialog == null && !choosingSource &&
            !tools.hasFocus() && !getSystemService(AccessibilityManager.class).isTouchExplorationEnabled()) {
            root.postDelayed(hideTools, 3000);
        }
    }

    private void placeTools() {
        int side = toolLeft ? Gravity.LEFT : Gravity.RIGHT;
        for (View view : new View[] { launchTools, tools }) {
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
            params.gravity = side | Gravity.CENTER_VERTICAL;
            params.setMargins(dp(8), 0, dp(8), 0);
            view.setLayoutParams(params);
        }
        GradientDrawable background = new GradientDrawable();
        background.setColor((toolOpacity << 24) | 0x141821);
        background.setCornerRadius(dp(12));
        tools.setBackground(background);
    }

    private void updateTools() {
        boolean showing = displayedGeneration != 0;
        launchTools.setVisibility(showing && !toolsOpen && !adjusting ? View.VISIBLE : View.GONE);
        tools.setVisibility(showing && toolsOpen && !adjusting ? View.VISIBLE : View.GONE);
        adjustDone.setVisibility(showing && adjusting ? View.VISIBLE : View.GONE);
        updateInput();
        scheduleHide();
    }

    private void updateInput() {
        touch.setEnabled(displayedGeneration != 0 && macControl && !adjusting && sourcesDialog == null);
    }

    private void updateToolLabels() {
        watch.setText(receiverWatch ? "恢复操作" : "仅观看");
        watch.setEnabled(supported);
        quality.setText(supported ? (low ? "画质 · 省资源" : "画质 · 标准") : "画质 · Mac 设置");
        quality.setEnabled(supported);
        soundButton.setText(sound ? "声音 · 开" : "声音 · 关");
    }

    private void chooseToolSettings() {
        menu(new AlertDialog.Builder(this).setTitle("工具设置")
            .setItems(new String[] {toolLeft ? "移到右侧" : "移到左侧", "面板透明度"}, (dialog, index) -> {
                if (index == 0) {
                    toolLeft = !toolLeft;
                    prefs.edit().putBoolean("toolsLeft", toolLeft).apply();
                    placeTools();
                } else {
                    root.post(this::chooseOpacity);
                }
            }));
    }

    private void chooseOpacity() {
        String[] labels = {"低透明", "中等透明", "高透明"};
        int[] values = {246, 224, 184};
        int current = toolOpacity == 246 ? 0 : toolOpacity == 184 ? 2 : 1;
        menu(new AlertDialog.Builder(this).setTitle("面板透明度")
            .setSingleChoiceItems(labels, current, (dialog, index) -> {
                toolOpacity = values[index];
                prefs.edit().putInt("toolsOpacity", toolOpacity).apply();
                placeTools();
                dialog.dismiss();
            }));
    }

    private void chooseViewport() {
        menu(new AlertDialog.Builder(this).setTitle("视口")
            .setItems(new String[] {"等比适应", "等比填充", "原始像素", "缩放和平移", "重置视口"},
                (dialog, index) -> {
                    if (index == 3) {
                        adjusting = true;
                        setToolsOpen(false);
                    } else {
                        viewport.setMode(index == 4 ? CastViewport.FIT : index);
                        fitVideo();
                    }
                }));
    }

    private void chooseQuality() {
        menu(new AlertDialog.Builder(this).setTitle("投屏画质")
            .setSingleChoiceItems(new String[] {"标准 · 30 帧", "省资源 · 20 帧"}, low ? 1 : 0,
                (dialog, index) -> {
                    dialog.dismiss();
                    if ((index == 1) != low) configure(index == 1 ? 3 : 4, "正在切换投屏画质…");
                }));
    }

    private void configure(int command, String reason) {
        CastConnection from = session;
        long generation = displayedGeneration;
        if (from == null || generation == 0 || !from.hasReceiverControls() || !from.isCurrent(generation)) return;
        touch.reset(true);
        showWaiting(reason);
        from.configure(command, generation);
    }

    private void menu(AlertDialog.Builder builder) {
        dismissMenu();
        AlertDialog dialog = builder.setNegativeButton("返回", null).create();
        sourcesDialog = dialog;
        updateInput();
        scheduleHide();
        dialog.setOnDismissListener(ignored -> {
            if (sourcesDialog == dialog) {
                sourcesDialog = null;
                updateInput();
                scheduleHide();
            }
        });
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setMinHeight(dp(48));
    }

    private void dismissMenu() {
        if (sourcesDialog != null) {
            AlertDialog dialog = sourcesDialog;
            sourcesDialog = null;
            dialog.dismiss();
        }
    }

    private void openDiagnostics() {
        CastConnection from = session;
        if (from == null || displayedGeneration == 0) return;
        TextView summary = new TextView(this);
        summary.setTextSize(17);
        summary.setPadding(dp(24), dp(18), dp(24), dp(18));
        menu(new AlertDialog.Builder(this).setTitle("投屏诊断").setView(summary));
        AlertDialog dialog = sourcesDialog;
        from.subscribeDiagnostics(true);
        root.post(new Runnable() {
            @Override public void run() {
                if (sourcesDialog != dialog || session != from || !active) return;
                String value = "USB · H.264 · " + width + " × " + height + "\n\n"
                    + rates(from.hostSample(), "Mac 采集", "编码", "传输完成") + "\n"
                    + rates(from.receiverSample(), "Pro 8 收到", "解码", "提交 Surface")
                    + "\n\n实际呈现帧率由 SurfaceFlinger 取样";
                if (!value.contentEquals(summary.getText())) summary.setText(value);
                root.postDelayed(this, 1000);
            }
        });
        dialog.setOnDismissListener(ignored -> {
            from.subscribeDiagnostics(false);
            if (sourcesDialog == dialog) {
                sourcesDialog = null;
                updateInput();
                scheduleHide();
            }
        });
    }

    private static String rates(int[] sample, String left, String middle, String right) {
        if (sample == null) return left + " / " + middle + " / " + right + " · 等待采样";
        return String.format(java.util.Locale.ROOT, "%s %.1f / %s %.1f / %s %.1f 帧/秒",
            left, sample[1] * 1000.0 / sample[0], middle, sample[2] * 1000.0 / sample[0],
            right, sample[3] * 1000.0 / sample[0]);
    }

    private boolean onCanvasTouch(View view, MotionEvent event) {
        if (adjusting) {
            adjustViewport(event);
            return true;
        }
        for (int i = 0; i < event.getPointerCount(); i++) {
            float x = event.getX(i), y = event.getY(i);
            if (inside(launchTools, x, y) || inside(tools, x, y) ||
                (event.getEventTime() < blockToolTapsUntil && lastToolBounds.contains((int) x, (int) y))) {
                touch.reset(true);
                return true;
            }
        }
        return touch.onTouch(view, event);
    }

    private static boolean inside(View view, float x, float y) {
        return view.getVisibility() == View.VISIBLE && x >= view.getLeft() && x < view.getRight()
            && y >= view.getTop() && y < view.getBottom();
    }

    private void adjustViewport(MotionEvent event) {
        int action = event.getActionMasked(), count = event.getPointerCount();
        if (count > 2 || (action != MotionEvent.ACTION_DOWN && action != MotionEvent.ACTION_MOVE)) {
            adjustPointers = 0;
            return;
        }
        float x = event.getX(), y = event.getY(), distance = 0;
        if (count == 2) {
            float otherX = event.getX(1), otherY = event.getY(1);
            distance = (float) Math.hypot(x - otherX, y - otherY);
            x = (x + otherX) / 2;
            y = (y + otherY) / 2;
        }
        if (action == MotionEvent.ACTION_MOVE && count == adjustPointers) {
            float ratio = count == 2 && adjustDistance > 1 && distance > 1 ? distance / adjustDistance : 1f;
            viewport.move(adjustX, adjustY, x, y, ratio);
            fitVideo();
        }
        adjustPointers = count;
        adjustX = x;
        adjustY = y;
        adjustDistance = distance;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void showSources(CastConnection from, long generation, String payload) {
        if (session != from || !from.isCurrent(generation) || !hasWindowFocus() || !choosingSource) return;
        choosingSource = false;
        try {
            JSONArray data = new JSONArray(payload);
            if (data.length() == 0) {
                Toast.makeText(this, "Mac 暂无可用来源", Toast.LENGTH_SHORT).show();
                scheduleHide();
                return;
            }
            String[] names = new String[data.length()];
            String[] ids = new String[data.length()];
            int selected = -1;
            for (int i = 0; i < names.length; i++) {
                JSONObject item = data.getJSONObject(i);
                names[i] = item.getString("title");
                ids[i] = item.getString("id");
                if (item.optBoolean("selected")) selected = i;
            }
            final int current = selected;
            menu(new AlertDialog.Builder(this).setTitle("Mac 投屏来源")
                .setSingleChoiceItems(names, selected, (dialog, row) -> {
                    dialog.dismiss();
                    if (row == current || session != from || !from.isCurrent(generation)) return;
                    touch.reset(true);
                    resetViewport = true;
                    showWaiting("正在切换来源…");
                    from.selectSource(ids[row], generation);
                }));
        } catch (JSONException ignored) {
            Toast.makeText(this, "无法读取 Mac 的来源列表", Toast.LENGTH_SHORT).show();
            scheduleHide();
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
        session = new CastConnection(this, surface, token, reopenRequest, sound, new CastConnection.Listener() {
            @Override public void waiting(CastConnection from, String reason) {
                runOnUiThread(() -> {
                    if (session != from) return;
                    showWaiting(reason);
                    if (reason.contains("失效") || reason.contains("不可用") || reason.contains("未就绪")) {
                        Toast.makeText(CastActivity.this, reason, Toast.LENGTH_SHORT).show();
                    }
                });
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
                runOnUiThread(() -> {
                    if (session == from) {
                        supported = from.hasReceiverControls();
                        updateToolLabels();
                    }
                });
            }

            @Override public void sources(CastConnection from, long generation, String list) {
                runOnUiThread(() -> showSources(from, generation, list));
            }

            @Override public void video(CastConnection from, int w, int h, int flags, long generation) {
                runOnUiThread(() -> {
                    if (session != from || !from.isCurrent(generation)) return;
                    if (firstFrameAt == 0) firstFrameAt = SystemClock.elapsedRealtime();
                    width = w;
                    height = h;
                    boolean window = (flags & CastConnection.WINDOW) != 0;
                    if (!haveViewport || resetViewport || windowSource != window) {
                        viewport.setMode(window ? CastViewport.FILL : CastViewport.FIT);
                        haveViewport = true;
                        resetViewport = false;
                    }
                    windowSource = window;
                    macControl = (flags & CastConnection.CAN_TOUCH) != 0;
                    receiverWatch = (flags & CastConnection.RECEIVER_WATCH) != 0;
                    low = (flags & CastConnection.LOW) != 0;
                    fitVideo();
                    displayedGeneration = generation;
                    video.setContentDescription(macControl ? "Mac 画面，可触控" : "Mac 画面，仅观看");
                    panel.setVisibility(View.GONE);
                    watchOnly.setVisibility(macControl ? View.GONE : View.VISIBLE);
                    updateToolLabels();
                    updateTools();
                    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                });
            }
        });
        token = null;
        session.start();
    }
}
