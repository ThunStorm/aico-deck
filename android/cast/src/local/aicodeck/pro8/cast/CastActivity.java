package local.aicodeck.pro8.cast;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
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
import android.text.Editable;
import android.text.TextWatcher;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Locale;
import java.util.UUID;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class CastActivity extends Activity implements SurfaceHolder.Callback {
    private static final int OPEN_CONTROL_DECK = 1;
    private FrameLayout root, videoArea;
    private CastInputPanel inputPanel;
    private LinearLayout mousePanel;
    private Button inputTool, keyboardTool, mouseLock;
    private int inputMode, videoAreaHeight;
    private boolean composer, clipboardEnabled, clipboardPull, reverseWheel;
    private float pointerSpeed, wheelSpeed;
    private long clipboardRequest, clipboardExpires, textRequest;
    private float mouseStartX, mouseStartY;
    private SurfaceView video;
    private LinearLayout panel;
    private TextView status;
    private Button retry, launchTools, adjustDone, watch, quality, soundButton, macButton;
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
    private static final String[] QUALITY = {"标准", "省资源", "文字优先", "自动"};
    private static final int[] QUALITY_COMMAND = {4, 3, 7, 8};
    private boolean supported, macControl, receiverWatch, congested, reduced;
    private int qualityMode, volume;
    private long actionRequest;
    private int toolOpacity, adjustPointers;
    private float adjustX, adjustY, adjustDistance;
    private TextView watchOnly;
    private CastConnection session;
    private TouchControls touch;
    private Surface surface;
    private String token, deckHandoff, deckApp;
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
        volume = Math.max(0, Math.min(100, prefs.getInt("volume", 100)));
        inputMode = Math.max(0, Math.min(2, prefs.getInt("inputMode", TouchControls.DIRECT)));
        Intent launch = getIntent();
        if (state == null && launch.getComponent() != null &&
            CastActivity.class.getName().equals(launch.getComponent().getClassName())) {
            String handoff = launch.getStringExtra("deck-handoff"), bundle = launch.getStringExtra("deck-app");
            if (handoff != null && handoff.matches("[a-f0-9]{32}") && DeckSettings.validBundle(bundle)) {
                deckHandoff = handoff;
                deckApp = bundle;
                inputMode = new DeckSettings(this).loadProfile(bundle).input;
            }
        }
        launch.removeExtra("deck-handoff");
        launch.removeExtra("deck-app");
        pointerSpeed = readSpeed("pointerSpeed");
        wheelSpeed = readSpeed("wheelSpeed");
        reverseWheel = prefs.getBoolean("reverseWheel", false);
        videoArea = new FrameLayout(this);
        root.addView(videoArea, new FrameLayout.LayoutParams(-1, -1, Gravity.TOP));
        video = new SurfaceView(this);
        video.getHolder().addCallback(this);
        videoArea.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.TOP | Gravity.LEFT));
        video.setPivotX(0);
        video.setPivotY(0);
        touch = new TouchControls(root, viewport, (action, x, y, dx, dy) -> {
            if (session != null) session.sendTouch(action, x, y, dx, dy, displayedGeneration);
            updateMouseLock();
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
        panel.addView(button("返回控制台", this::openDeck));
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
        videoArea.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> fitVideo());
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
            deckHandoff = deckApp = null;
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
        if (focused) {
            immersive();
            if (composer && inputPanel != null) inputPanel.showPendingIme();
        } else if (touch != null) releaseInput();
    }

    private void immersive() {
        if (composer) {
            getWindow().getDecorView().setSystemUiVisibility(0);
            return;
        }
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
        hideInputPanel();
        clipboardEnabled = false;
        updateTools();
        CastConnection old = session;
        session = null;
        reopenRequest = null;
        if (old != null) old.close(reason);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void stopForLifecycle(int reason, String message) {
        deckHandoff = null;
        awaitingUser = true;
        token = null;
        recoveries = 0;
        stop(reason);
        showWaiting(message);
        retry.setVisibility(View.VISIBLE);
    }

    private void showWaiting(String message) {
        touch.setEnabled(false);
        hideInputPanel();
        clipboardEnabled = false;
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
        int panelHeight = inputPanelVisible() ? inputPanel.getHeight() : 0;
        int available = root.getHeight() - panelHeight;
        if (available <= 0) return;
        if (videoAreaHeight != available) {
            releaseInput();
            videoAreaHeight = available;
        }
        FrameLayout.LayoutParams area = (FrameLayout.LayoutParams) videoArea.getLayoutParams();
        if (area.bottomMargin != panelHeight) {
            area.bottomMargin = panelHeight;
            videoArea.setLayoutParams(area);
        }
        viewport.layout(root.getWidth(), available, width, height);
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
        inputTool = tool("鼠标", this::chooseInput);
        keyboardTool = tool("键盘", this::chooseKeyboard);
        tool("视口", () -> chooseViewport());
        quality = tool("画质", () -> chooseQuality());
        watch = tool("仅观看", () -> configure(receiverWatch ? 2 : 1, "正在应用观看设置…"));
        soundButton = tool("声音", this::chooseSound);
        macButton = tool("Mac 操作", this::chooseMacAction);
        tool("诊断", () -> openDiagnostics());
        tool("工具设置", () -> chooseToolSettings());
        tool("控制台", this::openDeck);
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
        releaseInput();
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
        boolean enabled = displayedGeneration != 0 && macControl && !adjusting && sourcesDialog == null;
        boolean virtual = enabled && session != null && session.hasVirtualInput();
        touch.setEnabled(enabled);
        inputTool.setEnabled(virtual);
        keyboardTool.setEnabled(virtual);
        if (virtual && inputMode == TouchControls.MOUSE && !toolsOpen && !inputPanelVisible()) {
            showMousePanel();
        } else if (mousePanel != null) {
            mousePanel.setVisibility(View.GONE);
        }
    }

    private float readSpeed(String key) {
        float value = prefs.getFloat(key, 1);
        return value == 0.5f || value == 2 ? value : 1;
    }

    private void applyInputSettings() {
        touch.settings(session != null && session.hasVirtualInput() ? inputMode : TouchControls.DIRECT,
            pointerSpeed, wheelSpeed, reverseWheel);
        updateMouseLock();
    }

    private void openDeck() {
        stopForLifecycle(1, "正在返回控制台");
        if (deckApp != null) {
            finish();
        } else {
            startActivityForResult(new Intent(this, ControlDeckActivity.class), OPEN_CONTROL_DECK);
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != OPEN_CONTROL_DECK || resultCode != RESULT_OK) return;
        awaitingUser = false;
        recoveries = 0;
        startIfReady();
    }

    private void chooseInput() {
        String[] modes = {"直接触控", "触控板", "虚拟鼠标"};
        menu(new AlertDialog.Builder(this).setTitle("鼠标模式")
            .setSingleChoiceItems(modes, inputMode, (dialog, index) -> {
                inputMode = index;
                if (deckApp == null) prefs.edit().putInt("inputMode", index).apply();
                applyInputSettings();
                dialog.dismiss();
                setToolsOpen(false);
            })
            .setPositiveButton("速度与方向", (dialog, ignored) -> root.post(this::choosePointerSettings)));
    }

    private void choosePointerSettings() {
        menu(new AlertDialog.Builder(this).setTitle("速度与方向")
            .setItems(new String[] {"指针速度", "滚动速度", reverseWheel ? "改为默认方向" : "反转滚动方向"},
                (dialog, index) -> {
                    if (index < 2) root.post(() -> chooseSpeed(index == 0));
                    else {
                        reverseWheel = !reverseWheel;
                        prefs.edit().putBoolean("reverseWheel", reverseWheel).apply();
                        applyInputSettings();
                    }
                }));
    }

    private void chooseSpeed(boolean pointer) {
        float selected = pointer ? pointerSpeed : wheelSpeed;
        menu(new AlertDialog.Builder(this).setTitle(pointer ? "指针速度" : "滚动速度")
            .setSingleChoiceItems(new String[] {"慢", "标准", "快"}, selected < 1 ? 0 : selected > 1 ? 2 : 1,
                (dialog, index) -> {
                    float speed = new float[] {0.5f, 1, 2}[index];
                    if (pointer) pointerSpeed = speed;
                    else wheelSpeed = speed;
                    prefs.edit().putFloat(pointer ? "pointerSpeed" : "wheelSpeed", speed).apply();
                    applyInputSettings();
                    dialog.dismiss();
                }));
    }

    private void showMousePanel() {
        if (mousePanel == null) {
            mousePanel = new LinearLayout(this);
            mousePanel.setBackgroundColor(0xe8141821);
            mousePanel.setClickable(true);
            FrameLayout.LayoutParams position = new FrameLayout.LayoutParams(-2, dp(52), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            root.addView(mousePanel, position);
            Button move = button("移动面板", this::centerMousePanel);
            move.setOnTouchListener((view, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    mouseStartX = event.getRawX() - mousePanel.getTranslationX();
                    mouseStartY = event.getRawY() - mousePanel.getTranslationY();
                } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    float limit = (root.getWidth() - mousePanel.getWidth()) / 2f;
                    mousePanel.setTranslationX(Math.max(-limit, Math.min(limit, event.getRawX() - mouseStartX)));
                    mousePanel.setTranslationY(Math.max(mousePanel.getHeight() - root.getHeight(),
                        Math.min(0, event.getRawY() - mouseStartY)));
                }
                return true;
            });
            mousePanel.addView(move);
            mouseButton("左键", TouchControls.REL_TAP);
            mouseButton("双击", TouchControls.REL_DOUBLE);
            mouseButton("右键", TouchControls.REL_RIGHT);
            mouseButton("中键", TouchControls.REL_MIDDLE);
            mouseLock = button("锁定左键", () -> {
                touch.mouseButton(touch.locked() ? TouchControls.REL_UP : TouchControls.REL_DOWN);
                updateMouseLock();
            });
            mousePanel.addView(mouseLock);
            mousePanel.addView(button("隐藏鼠标", () -> {
                releaseInput();
                inputMode = TouchControls.DIRECT;
                if (deckApp == null) prefs.edit().putInt("inputMode", inputMode).apply();
                applyInputSettings();
                updateInput();
            }));
        }
        mousePanel.setVisibility(View.VISIBLE);
        updateMouseLock();
    }

    private void centerMousePanel() {
        mousePanel.setTranslationX(0);
        mousePanel.setTranslationY(0);
    }

    private void mouseButton(String label, int action) {
        mousePanel.addView(button(label, () -> touch.mouseButton(action)));
    }

    private void updateMouseLock() {
        if (mouseLock == null) return;
        String label = touch.locked() ? "释放左键" : "锁定左键";
        if (!label.contentEquals(mouseLock.getText())) mouseLock.setText(label);
    }

    private boolean inputPanelVisible() { return inputPanel != null && inputPanel.getVisibility() == View.VISIBLE; }

    private void chooseKeyboard() {
        menu(new AlertDialog.Builder(this).setTitle("键盘和剪贴板")
            .setItems(new String[] {"电脑键盘", "本机输入法",
                clipboardEnabled ? "关闭纯文本剪贴板" : "启用纯文本剪贴板（仅手动传送）"},
                (dialog, index) -> {
                    dismissMenu();
                    if (!inputAvailable()) return;
                    if (index < 2) openInputPanel(index == 1);
                    else {
                        clipboardEnabled = !clipboardEnabled;
                        clipboardRequest = 0;
                        session.clipboardCommand(clipboardEnabled ? CastConnection.CLIPBOARD_ON
                            : CastConnection.CLIPBOARD_OFF, null, displayedGeneration);
                        feedback(clipboardEnabled ? "剪贴板已开启，可用电脑键盘手动传送" : "剪贴板已关闭");
                        updateInput();
                        scheduleHide();
                    }
                }));
    }

    private boolean inputAvailable() {
        return active && macControl && !adjusting && session != null && session.hasVirtualInput() &&
            displayedGeneration != 0 && session.isCurrent(displayedGeneration);
    }

    private boolean canSendInput() { return inputAvailable() && hasWindowFocus() && sourcesDialog == null; }

    private void openInputPanel(boolean localIme) {
        hideInputPanel();
        setToolsOpen(false);
        if (inputPanel == null) {
            inputPanel = new CastInputPanel(this, new CastInputPanel.Actions() {
                @Override public void key(int action, int code, int flags) {
                    if (canSendInput()) session.sendKey(action, code, flags, displayedGeneration);
                }

                @Override public boolean text(String value) {
                    if (!canSendInput() || value.isEmpty() || textRequest != 0) return false;
                    long request = session.sendText(value, displayedGeneration);
                    if (request == 0) {
                        feedback("文字超过 64 KiB 或包含不支持的字符");
                        return false;
                    }
                    textRequest = request;
                    CastConnection from = session;
                    root.postDelayed(() -> {
                        if (session == from && textRequest == request) finishText(false);
                    }, 8000);
                    return true;
                }

                @Override public void close() { hideInputPanel(); updateInput(); }
                @Override public void clipboard(boolean pull) { transferClipboard(pull); }
            });
            root.addView(inputPanel, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
            inputPanel.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> fitVideo());
        }
        composer = localIme;
        immersive();
        inputPanel.setVisibility(View.VISIBLE);
        if (localIme) inputPanel.showComposer();
        else inputPanel.showKeyboard();
        updateInput();
    }

    private void hideInputPanel() {
        if (!inputPanelVisible()) return;
        textRequest = 0;
        releaseInput();
        inputPanel.hidePanel();
        inputPanel.setVisibility(View.GONE);
        composer = false;
        immersive();
        fitVideo();
    }

    private void releaseInput() {
        touch.reset(true);
        updateMouseLock();
        if (inputPanel != null) inputPanel.clearModifiers();
        clipboardRequest = 0;
        if (session != null) session.sendTouch(TouchControls.RELEASE_ALL, 0, 0, 0, 0, displayedGeneration);
    }

    private void finishText(boolean sent) {
        textRequest = 0;
        inputPanel.textResult(sent);
        feedback(sent ? "文字已发送到 Mac" : "Mac 未完成文本发送，草稿已保留");
    }

    private void transferClipboard(boolean pull) {
        if (!canSendInput() || !clipboardEnabled) {
            feedback("请先在键盘菜单启用纯文本剪贴板");
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (clipboardRequest != 0 && now < clipboardExpires) return;
        String text = null;
        if (!pull) {
            ClipData clip = getSystemService(ClipboardManager.class).getPrimaryClip();
            if (clip == null || clip.getItemCount() != 1 ||
                !clip.getDescription().hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) ||
                clip.getItemAt(0).getText() == null) {
                feedback("本机剪贴板没有单条纯文本");
                return;
            }
            text = clip.getItemAt(0).getText().toString();
        }
        clipboardPull = pull;
        clipboardRequest = session.clipboardCommand(pull ? CastConnection.CLIPBOARD_PULL :
            CastConnection.CLIPBOARD_PUSH, text, displayedGeneration);
        clipboardExpires = now + 3000;
        if (clipboardRequest == 0) feedback("剪贴板文本为空或超过 64 KiB");
    }

    private void feedback(String message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }

    @Override public void onBackPressed() {
        if (inputPanelVisible()) {
            hideInputPanel();
            updateInput();
        } else super.onBackPressed();
    }

    private void updateToolLabels() {
        watch.setText(receiverWatch ? "恢复操作" : "仅观看");
        watch.setEnabled(supported);
        quality.setText(!supported ? "画质 · Mac 设置" : congested ? "画质 · 拥塞" : "画质 · " + QUALITY[qualityMode]);
        quality.setEnabled(supported);
        soundButton.setText(sound ? "声音 · " + volume + "%" : "声音 · 关");
        macButton.setVisibility(session != null && session.hasReceiverFeatures() ? View.VISIBLE : View.GONE);
        macButton.setEnabled(macControl);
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
        String[] items = session != null && session.hasReceiverFeatures() ? QUALITY
            : new String[] {QUALITY[0], QUALITY[1]};
        menu(new AlertDialog.Builder(this).setTitle("投屏画质")
            .setSingleChoiceItems(items, qualityMode, (dialog, index) -> {
                dialog.dismiss();
                if (index != qualityMode) configure(QUALITY_COMMAND[index], "正在切换投屏画质…");
            }));
    }

    private void chooseSound() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(12), dp(24), dp(12));
        Button toggle = button(sound ? "关闭 Pro 8 出声" : "开启 Pro 8 出声", () -> {
            sound = !sound;
            prefs.edit().putBoolean("sound", sound).apply();
            if (session != null) session.setSound(sound);
            updateToolLabels();
            dismissMenu();
        });
        box.addView(toggle);
        TextView level = new TextView(this);
        level.setText("Pro 8 投屏音量 " + volume + "%");
        box.addView(level);
        SeekBar slider = new SeekBar(this);
        slider.setMax(100);
        slider.setProgress(volume);
        slider.setContentDescription("Pro 8 投屏音量");
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean user) {
                if (!user) return;
                volume = value;
                level.setText("Pro 8 投屏音量 " + value + "%");
                if (session != null) session.setVolume(value / 100f);
                prefs.edit().putInt("volume", volume).apply();
                updateToolLabels();
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        box.addView(slider);
        if (session != null && session.hasReceiverFeatures() && macControl) {
            box.addView(button("切换 Mac 本机静音", () -> {
                dismissMenu();
                sendMacAction(14);
            }));
        }
        menu(new AlertDialog.Builder(this).setTitle("投屏声音").setView(box));
    }

    private void chooseMacAction() {
        String[] items = {"显示桌面", "调度中心", windowSource ? "激活来源应用" : "切换应用",
            "打开访达", "打开 Safari", "将焦点窗口移入扩展屏", "最大化窗口", "最小化窗口",
            "恢复窗口", "锁定 Mac", "重新启动 Mac…", "关闭 Mac…"};
        menu(new AlertDialog.Builder(this).setTitle("Mac 操作").setItems(items, (dialog, row) -> {
            int action = row + 2;
            dismissMenu();
            if (action == 12 || action == 13) {
                root.post(() -> menu(new AlertDialog.Builder(this).setTitle(items[row])
                    .setMessage("请在 Mac 本机继续确认。返回可取消。")
                    .setPositiveButton("请求确认", (confirm, which) -> sendMacAction(action))));
            } else {
                sendMacAction(action);
            }
        }));
    }

    private void sendMacAction(int action) {
        CastConnection from = session;
        long generation = displayedGeneration;
        if (from == null || !active || !macControl || generation == 0 || !from.isCurrent(generation)) return;
        releaseInput();
        actionRequest = from.action(action, generation);
        if (actionRequest == 0) return;
        if (action == 12 || action == 13) feedback("请在 Mac 本机确认或取消");
        long request = actionRequest;
        root.postDelayed(() -> {
            if (session == from && actionRequest == request) actionRequest = 0;
        }, action == 12 || action == 13 ? 60000 : 5000);
    }

    private void configure(int command, String reason) {
        CastConnection from = session;
        long generation = displayedGeneration;
        if (from == null || generation == 0 || !from.hasReceiverControls() || !from.isCurrent(generation)) return;
        releaseInput();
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
                    + (congested ? (reduced ? "\nUSB 拥塞 · 自动降负载" : "\nUSB 拥塞") : "")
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
        if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            releaseInput();
            adjustPointers = 0;
            return true;
        }
        if (adjusting) {
            adjustViewport(event);
            return true;
        }
        for (int i = 0; i < event.getPointerCount(); i++) {
            float x = event.getX(i), y = event.getY(i);
            if (y >= videoAreaHeight || inside(launchTools, x, y) || inside(tools, x, y) ||
                (mousePanel != null && inside(mousePanel, x, y)) || (event.getEventTime() < blockToolTapsUntil && lastToolBounds.contains((int) x, (int) y))) {
                releaseInput();
                return true;
            }
        }
        return touch.onTouch(view, event);
    }

    private static boolean inside(View view, float x, float y) {
        return view.getVisibility() == View.VISIBLE && x >= view.getX() && x < view.getX() + view.getWidth()
            && y >= view.getY() && y < view.getY() + view.getHeight();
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
            if (from.hasReceiverFeatures()) {
                showSearchableSources(from, generation, data);
            } else {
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
                        if (row != current) selectSource(from, generation, ids[row]);
                    }));
            }
        } catch (JSONException ignored) {
            Toast.makeText(this, "无法读取 Mac 的来源列表", Toast.LENGTH_SHORT).show();
            scheduleHide();
        }
    }

    private void selectSource(CastConnection from, long generation, String id) {
        if (session != from || !from.isCurrent(generation)) return;
        releaseInput();
        resetViewport = true;
        showWaiting("正在切换来源…");
        from.selectSource(id, generation);
    }

    private void showSearchableSources(CastConnection from, long generation, JSONArray data) throws JSONException {
        JSONObject current = null;
        ArrayList<JSONObject> options = new ArrayList<>();
        for (int i = 0; i < data.length(); i++) {
            JSONObject item = data.getJSONObject(i);
            if (item.optBoolean("selected")) current = item;
            options.add(item);
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), 0, dp(18), 0);
        EditText search = new EditText(this);
        search.setSingleLine();
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setHint("搜索显示器、应用或窗口");
        box.addView(search);
        ListView list = new ListView(this);
        box.addView(list, new LinearLayout.LayoutParams(-1, dp(355)));
        if (current != null && current.optBoolean("pinnable") && macControl) {
            box.addView(button(current.optBoolean("favorite") ? "移除当前常用来源" : "添加当前为常用来源", () -> {
                dismissMenu();
                sendMacAction(1);
            }));
        }
        ArrayList<JSONObject> rows = new ArrayList<>();
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1) {
            @Override public boolean areAllItemsEnabled() { return false; }
            @Override public boolean isEnabled(int position) { return rows.get(position) != null; }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, row, id) -> {
            JSONObject item = rows.get(row);
            if (item == null || item.optBoolean("selected")) return;
            dismissMenu();
            selectSource(from, generation, item.optString("id"));
        });
        Runnable filter = () -> {
            String term = search.getText().toString().trim().toLowerCase(Locale.ROOT);
            String[] groups = {"常用", "显示器", "扩展屏", "应用窗口"};
            adapter.setNotifyOnChange(false);
            adapter.clear();
            rows.clear();
            for (int group = 0; group < groups.length; group++) {
                boolean first = true;
                for (JSONObject option : options) {
                    int category = option.optBoolean("favorite") ? 0 : option.optInt("group", 2) + 1;
                    String title = option.optString("title");
                    if (category != group || !(title + " " + option.optString("app"))
                            .toLowerCase(Locale.ROOT).contains(term)) continue;
                    if (first) {
                        adapter.add(groups[group]);
                        rows.add(null);
                        first = false;
                    }
                    adapter.add((option.optBoolean("selected") ? "✓  " : "") + title);
                    rows.add(option);
                }
            }
            if (rows.isEmpty()) {
                adapter.add("没有匹配的来源");
                rows.add(null);
            }
            adapter.notifyDataSetChanged();
        };
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) { filter.run(); }
            @Override public void afterTextChanged(Editable value) {}
        });
        filter.run();
        menu(new AlertDialog.Builder(this).setTitle("Mac 投屏来源").setView(box));
        sourcesDialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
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
        session = new CastConnection(this, surface, token, reopenRequest, sound, volume / 100f, deckHandoff, new CastConnection.Listener() {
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
                        deckHandoff = null;
                        supported = from.hasReceiverControls();
                        applyInputSettings();
                        updateToolLabels();
                    }
                });
            }

            @Override public void sources(CastConnection from, long generation, String list) {
                runOnUiThread(() -> showSources(from, generation, list));
            }

            @Override public void textResult(CastConnection from, long generation, long request, boolean sent) {
                runOnUiThread(() -> {
                    if (session == from && displayedGeneration == generation && textRequest == request) finishText(sent);
                });
            }

            @Override public void clipboard(CastConnection from, long generation, long request, int result, String text) {
                runOnUiThread(() -> {
                    if (session != from || displayedGeneration != generation || !canSendInput() || !clipboardEnabled ||
                        clipboardRequest != request || SystemClock.uptimeMillis() > clipboardExpires) return;
                    clipboardRequest = 0;
                    if (result != 0 || clipboardPull != !text.isEmpty() || text.indexOf(0) >= 0) {
                        feedback("Mac 未传送剪贴板文本");
                    } else if (clipboardPull) {
                        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Aico Deck", text));
                        feedback("Mac 文本已复制到本机");
                    } else feedback("文本已复制到 Mac");
                });
            }

            @Override public void actionResult(CastConnection from, long generation, long request, int result) {
                runOnUiThread(() -> {
                    if (session != from || displayedGeneration != generation || actionRequest != request) return;
                    actionRequest = 0;
                    String[] messages = {"Mac 已接受操作", "Mac 只读或权限不足", "当前来源或系统能力无法执行", "Mac 已取消"};
                    feedback(messages[result]);
                });
            }

            @Override public void congestion(CastConnection from, long generation, boolean busy, boolean limited) {
                runOnUiThread(() -> {
                    if (session != from || !from.isCurrent(generation)) return;
                    congested = busy;
                    reduced = limited;
                    updateToolLabels();
                    if (busy) feedback(limited ? "USB 视频拥塞，自动档已降低负载" : "USB 视频拥塞，可切换省资源档");
                });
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
                    if (displayedGeneration != generation) {
                        congested = reduced = false;
                        actionRequest = 0;
                    }
                    qualityMode = from.hasReceiverFeatures() ? (flags >> 4) & 3
                        : (flags & CastConnection.LOW) != 0 ? 1 : 0;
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
