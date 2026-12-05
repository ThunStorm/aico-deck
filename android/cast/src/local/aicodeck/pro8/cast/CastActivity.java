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
import android.widget.ScrollView;
import android.widget.Switch;
import java.util.List;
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
import android.view.ViewConfiguration;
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
    private int peakContacts, fourContactStarts;
    private FrameLayout root, videoArea;
    private CastInputPanel inputPanel;
    private CastMousePanel mousePanel;
    private Button inputTool, keyboardTool, modeTool;
    private final Button[] shortcutTools = new Button[3];
    private final String[] shortcuts = new String[3];
    private CastDockLayout dockLayout;
    private int systemTop, cutoutTop, immersiveTop, paintedKeys = -1, paintedOpacity;
    private boolean paintedVertical, mouseOpen, selectMode, switchingWindow, inlineWatch;
    private boolean dockDragging, dockTouchCancelled;
    private float dockStartX, dockStartY;
    private int dockStartLeft, dockStartTop;
    private int floatingDockX = -1, floatingDockY = -1;
    private final CastFourFinger fourFinger = new CastFourFinger();
    private final int[] gestureIds = new int[4];
    private final float[] gestureX = new float[4], gestureY = new float[4];
    private boolean gestureHeld, fourFingerQualified;
    private int intendedMode;
    private Switch watch;
    private LinearLayout center;
    private int inputMode, videoAreaHeight;
    private boolean composer, clipboardEnabled, clipboardPull, reverseWheel;
    private float pointerSpeed, wheelSpeed;
    private long clipboardRequest, clipboardExpires, textRequest;
    private boolean legacyReview;
    private SurfaceView video;
    private LinearLayout panel;
    private TextView status;
    private Button retry, launchTools, adjustDone;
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
    private boolean toolsOpen, sound, adjusting, choosingSource;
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
    private boolean active, haveEverShown;
    private boolean awaitingUser;
    private int recoveries;
    private long firstFrameAt, displayedGeneration, lastClick, lastClickAt, clickGeneration;
    private CastConnection clickConnection;
    private CastViewport.Snapshot imeViewport, restoreViewport;
    private long imeGeneration;
    private int imeFullHeight;
    private boolean imeSeen;
    private final CastEditQueue edits = new CastEditQueue((label, review) -> {
        if (inputPanel != null) inputPanel.focusStatus(label, review);
    });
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
        immersiveTop = prefs.getInt("immersiveDock", CastDockLayout.AUTO);
        fourFingerQualified = prefs.getBoolean("qualifiedFourFinger", false);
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
        touch = new TouchControls(root, viewport, this::sendTouch, this::renderViewport);
        root.setOnTouchListener(this::onCanvasTouch);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int top = insets.getSystemWindowInsetTop();
            android.view.DisplayCutout cutout = insets.getDisplayCutout();
            int cutoutInset = cutout == null ? 0 : cutout.getSafeInsetTop();
            if (top != systemTop || cutoutInset != cutoutTop) {
                systemTop = top;
                cutoutTop = cutoutInset;
                fitVideo();
            }
            return insets;
        });
        root.setOnSystemUiVisibilityChangeListener(flags -> fitVideo());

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
        badge.setMargins(0, 0, dp(36), dp(30));
        watchOnly.setClickable(true);
        root.addView(watchOnly, badge);

        makeTools();
        root.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            if (composer && imeViewport != null) {
                if (root.getHeight() < imeFullHeight-dp(120)) imeSeen = true;
                else if (imeSeen && root.getHeight() >= imeFullHeight-dp(32)) {
                    imeSeen = false;
                    root.post(() -> { if (composer) { hideInputPanel(); updateInput(); }});
                }
            }
            fitVideo();
        });
        videoArea.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> fitVideo());
        setContentView(root);
        // The system can recreate a prior task on wake. Only a fresh launch may
        // start a session without a press on the reconnect button.
        awaitingUser = state != null;
        receiveLaunch(getIntent(), state == null);
    }

    private void sendTouch(int action, float x, float y, int dx, int dy) {
        CastConnection from = session;
        if (from == null || displayedGeneration == 0) return;
        boolean click = action == TouchControls.TAP || action == TouchControls.REL_TAP;
        if (click && inputPanel != null && inputPanel.live()) edits.interrupt();
        long sent = from.sendTouch(action,x,y,dx,dy,displayedGeneration);
        if (click && sent != 0) {
            lastClick = sent;
            lastClickAt = SystemClock.uptimeMillis();
            clickGeneration = displayedGeneration;
            clickConnection = from;
            if (inputPanel != null && inputPanel.live()) edits.bind(from,displayedGeneration,sent);
        } else if (action == TouchControls.DOWN || action == TouchControls.RIGHT ||
                   action == TouchControls.REL_DOWN || action == TouchControls.REL_RIGHT) {
            lastClick = 0;
        }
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
        } else if (touch != null) {
            edits.interrupt();
            lastClick = 0;
            releaseInput();
        }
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
        edits.interrupt();
        imeViewport = restoreViewport = null;
        lastClick = 0;
        displayedGeneration = 0;
        closeCenter();
        haveEverShown = mouseOpen = selectMode = switchingWindow = false;
        peakContacts = fourContactStarts = 0;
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
        edits.interrupt();
        imeViewport = restoreViewport = null;
        lastClick = 0;
        touch.setEnabled(false);
        if (!inlineWatch) closeCenter();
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
        placeTools();
        if (restoreViewport != null && !inputPanelVisible() && root.getHeight() >= imeFullHeight) {
            viewport.restore(restoreViewport);
            restoreViewport = null;
        }
        renderViewport();
    }

    private void renderViewport() {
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
        launchTools = dockButton("⋯", "展开快捷栏", () -> setToolsOpen(true));
        root.addView(launchTools, new FrameLayout.LayoutParams(dp(48), dp(48)));
        launchTools.setOnTouchListener(this::onDockTouch);
        tools = new LinearLayout(this);
        tools.setClickable(true);
        root.addView(tools, new FrameLayout.LayoutParams(-2, -2));
        inputTool = tool("鼠标", "mouse", () -> {
            releaseInput();
            mouseOpen = !mouseOpen;
            if (mouseOpen) hideInputPanel();
            updateInput();
        });
        keyboardTool = tool("键盘", "keyboard", () -> {
            if (!inputAvailable()) return;
            if (inputPanelVisible()) { hideInputPanel(); updateInput(); }
            else openInputPanel(session != null && session.hasFocusInput());
        });
        tool("适应", "fit", () -> {
            releaseInput();
            viewport.setMode(CastViewport.FIT);
            fitVideo();
        });
        modeTool = tool("扩展", "mode", this::switchMode);
        for (int i = 0; i < shortcutTools.length; i++) {
            final int slot = i;
            shortcutTools[i] = tool("快捷项", "source", () -> runShortcut(slot));
        }
        tool("更多", "more", this::openCenter);
        tool("收起", "hide", () -> setToolsOpen(false));

        adjustDone = button("完成画面调整", () -> {
            adjusting = false;
            adjustPointers = 0;
            updateTools();
        });
        FrameLayout.LayoutParams done = new FrameLayout.LayoutParams(dp(176), dp(48),
            Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        done.topMargin = dp(44);
        root.addView(adjustDone, done);
        loadShortcuts();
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

    private Button dockButton(String title, String description, Runnable action) {
        Button button = button(title, action);
        button.setContentDescription(description);
        button.setTextSize(14);
        button.setTextColor(0xffedf4f6);
        button.setMinWidth(0);
        button.setPadding(0, 0, 0, 0);
        button.setSingleLine(true);
        button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return button;
    }

    private Button tool(String title, String glyph, Runnable action) {
        Button button = dockButton(title, title, action);
        button.setTextSize(12);
        button.setIncludeFontPadding(false);
        button.setPadding(2,dp(3),2,dp(3));
        setDockIcon(button,glyph);
        tools.addView(button, new LinearLayout.LayoutParams(dp(54), dp(48)));
        button.setOnTouchListener(this::onDockTouch);
        button.setOnFocusChangeListener((view, focused) -> scheduleHide());
        return button;
    }

    private boolean onDockTouch(View key, MotionEvent event) {
        root.removeCallbacks(hideTools);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dockDragging = dockTouchCancelled = false;
                dockStartX = event.getRawX();
                dockStartY = event.getRawY();
                if (dockLayout != null) {
                    dockStartLeft = dockLayout.x;
                    dockStartTop = dockLayout.y;
                }
                return false;
            case MotionEvent.ACTION_MOVE:
                if (dockLayout == null || dockLayout.inBlack || dockTouchCancelled) return dockTouchCancelled;
                float dx = event.getRawX() - dockStartX, dy = event.getRawY() - dockStartY;
                if (!dockDragging) {
                    if (Math.hypot(dx,dy) <= ViewConfiguration.get(this).getScaledTouchSlop()) return false;
                    releaseInput();
                    dockDragging = true;
                    key.setPressed(false);
                    key.cancelLongPress();
                }
                floatingDockX = Math.round(dockStartLeft + dx);
                floatingDockY = Math.round(dockStartTop + dy);
                placeTools();
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                dockTouchCancelled = true;
                key.setPressed(false);
                key.cancelLongPress();
                return true;
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_UP:
                boolean consumed = dockDragging || dockTouchCancelled;
                if (dockDragging && dockLayout != null && !dockLayout.inBlack) {
                    floatingDockX = dockLayout.x;
                    floatingDockY = dockLayout.y;
                }
                dockDragging = dockTouchCancelled = false;
                scheduleHide();
                return consumed;
            default:
                return dockDragging || dockTouchCancelled;
        }
    }

    private void setDockIcon(Button button, String glyph) {
        button.setCompoundDrawablesWithIntrinsicBounds(null,new CastDockGlyph(dp(19),glyph),null,null);
        button.setCompoundDrawablePadding(dp(1));
    }

    private GradientDrawable dockBackground(float topLeft, float topRight, float bottomRight, float bottomLeft) {
        GradientDrawable background = new GradientDrawable();
        float[] radii = {topLeft, topLeft, topRight, topRight, bottomRight, bottomRight, bottomLeft, bottomLeft};
        background.setColor(toolOpacity << 24 | 0x263e49);
        background.setCornerRadii(radii);
        background.setStroke(dp(1), 0x807091a0);
        return background;
    }

    private void setToolsOpen(boolean value) {
        releaseInput();
        toolsOpen = value;
        updateTools();
    }

    private void scheduleHide() {
        if (root == null) return;
        root.removeCallbacks(hideTools);
        if (!dockDragging && toolsOpen && dockLayout != null && !dockLayout.inBlack && displayedGeneration != 0 &&
            sourcesDialog == null && !choosingSource && !inputPanelVisible() && !mouseOpen &&
            !touch.gesturing() && !tools.hasFocus() &&
            !getSystemService(AccessibilityManager.class).isTouchExplorationEnabled()) {
            root.postDelayed(hideTools, 4000);
        }
    }

    private void placeTools() {
        if (root.getWidth() <= 0 || videoAreaHeight <= 0) return;
        int safeTop = safeTop();
        int safeBottom = inputPanelVisible() ? 0 : dp(23);
        int pictureW = width <= 0 || height <= 0 ? root.getWidth()
            : Math.round(width * Math.min((float)root.getWidth()/width, (float)videoAreaHeight/height));
        int pictureH = width <= 0 || height <= 0 ? videoAreaHeight
            : Math.round(height * Math.min((float)root.getWidth()/width, (float)videoAreaHeight/height));
        int keys = 0;
        for (int i = 0; i < tools.getChildCount(); i++) if (tools.getChildAt(i).getVisibility() != View.GONE) keys++;
        CastDockLayout next = CastDockLayout.fit(root.getWidth(), videoAreaHeight, pictureW, pictureH,
            safeTop, safeBottom, dp(30), dp(4), dp(54), dp(48), keys,
            composer ? CastDockLayout.AUTO : immersiveTop, inputPanelVisible());
        if (!next.inBlack && (dockDragging || (floatingDockX >= 0 && floatingDockY >= 0))) {
            next = next.relocate(floatingDockX, floatingDockY, root.getWidth(), videoAreaHeight,
                safeTop,safeBottom,dp(30),dp(4),dp(54),dp(48),keys);
        }
        dockLayout = next;
        viewport.setDockOffset(next.videoOffset);
        tools.setOrientation(next.vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        position(tools, next.x, next.y);
        position(launchTools, next.x + (next.vertical ? 0 : keys*dp(54)-dp(48)), next.y);
        if (paintedKeys != keys || paintedVertical != next.vertical || paintedOpacity != toolOpacity) {
            float corner = dp(10);
            int index = 0;
            for (int i = 0; i < tools.getChildCount(); i++) {
                View key = tools.getChildAt(i);
                if (key.getVisibility() == View.GONE) continue;
                boolean first = index == 0, last = ++index == keys;
                key.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x5594e5de),
                    next.vertical ? dockBackground(first?corner:0, first?corner:0, last?corner:0, last?corner:0)
                        : dockBackground(first?corner:0, last?corner:0, last?corner:0, first?corner:0), null));
            }
            launchTools.setBackground(dockBackground(corner,corner,corner,corner));
            paintedKeys=keys; paintedVertical=next.vertical; paintedOpacity=toolOpacity;
        }
        layoutCenter();
        if (mousePanel != null) placeMouse(mousePanel.getX(), mousePanel.getY());
    }

    private int safeTop() {
        // Layout-stable can retain a status-bar inset after Android hides the bar.
        // Gesture exclusions at the sides and bottom are handled independently.
        boolean fullscreen = !composer &&
            (root.getWindowSystemUiVisibility() & View.SYSTEM_UI_FLAG_FULLSCREEN) != 0;
        return CastDockLayout.topInset(fullscreen,systemTop,cutoutTop);
    }

    private void position(View view, int x, int y) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
        if (params.gravity == (Gravity.TOP | Gravity.LEFT) && params.leftMargin == x && params.topMargin == y) return;
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.leftMargin = x;
        params.topMargin = y;
        view.setLayoutParams(params);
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
        inputTool.setActivated(mouseOpen);
        keyboardTool.setEnabled(virtual);
        keyboardTool.setActivated(inputPanelVisible());
        modeTool.setEnabled(displayedGeneration != 0 && session != null);
        if (virtual && mouseOpen && !inputPanelVisible()) showMousePanel();
        else if (mousePanel != null) {
            mousePanel.cancel();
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
        if (mousePanel != null) mousePanel.cancel();
    }

    private void openDeck() {
        closeCenter();
        stopForLifecycle(1, "正在返回控制台");
        if (deckApp != null) {
            finish();
        } else {
            startActivityForResult(new Intent(this, ControlDeckActivity.class), OPEN_CONTROL_DECK);
        }
    }

    private void openDeckFor(String app) {
        if (deckApp != null) {
            stopForLifecycle(1, "正在连接应用投屏");
            Intent next = new Intent(this, ControlDeckActivity.class).putExtra("cast-shortcut-app", app)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(next);
            finish();
            return;
        }
        stopForLifecycle(1, "正在连接应用投屏");
        startActivityForResult(new Intent(this, ControlDeckActivity.class).putExtra("cast-shortcut-app", app), OPEN_CONTROL_DECK);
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
            mousePanel = new CastMousePanel(this, new CastMousePanel.Actions() {
                @Override public void relative(int action, int dx, int dy) {
                    if (session != null && (macControl || action == TouchControls.REL_UP)) {
                        sendTouch(action,0,0,dx,dy);
                    }
                }
                @Override public void relocate(float x, float y) { placeMouse(x, y); }
            });
            root.addView(mousePanel, new FrameLayout.LayoutParams(dp(160), dp(176), Gravity.TOP | Gravity.LEFT));
            mousePanel.bringToFront();
            int left = (int) (viewport.left > dp(202) ? dp(36) : root.getWidth() - dp(210));
            placeMouse(left, videoAreaHeight - dp(218));
        }
        mousePanel.speeds(pointerSpeed, wheelSpeed, reverseWheel);
        mousePanel.setVisibility(View.VISIBLE);
    }

    private void placeMouse(float px, float py) {
        int w = dp(160), h = dp(176);
        float left = dp(36), right = Math.max(left, root.getWidth()-left-w);
        float top = safeTop()+dp(4), bottom = Math.max(top, videoAreaHeight-dp(29)-h);
        float x = Math.max(left, Math.min(right, px)), y = Math.max(top, Math.min(bottom, py));
        View dock = toolsOpen ? tools : launchTools;
        if (dock.getVisibility() == View.VISIBLE && x < dock.getX()+dock.getWidth()+dp(4) &&
            x+w > dock.getX()-dp(4) && y < dock.getY()+dock.getHeight()+dp(4) && y+h > dock.getY()-dp(4)) {
            float before = dock.getX()-w-dp(4), below = dock.getY()+dock.getHeight()+dp(4);
            float after = dock.getX()+dock.getWidth()+dp(4), above = dock.getY()-h-dp(4);
            if (before >= left) x = before;
            else if (after <= right) x = after;
            else if (below <= bottom) y = below;
            else if (above >= top) y = above;
        }
        // Pointer motion only translates the overlay, leaving the video surface and decoder untouched.
        mousePanel.setTranslationX(x);
        mousePanel.setTranslationY(y);
    }

    private boolean inputPanelVisible() { return inputPanel != null && inputPanel.getVisibility() == View.VISIBLE; }

    private void chooseKeyboard() {
        menu(new AlertDialog.Builder(this).setTitle("键盘和剪贴板")
            .setItems(new String[] {"电脑键盘", session != null && session.hasFocusInput() ? "本机输入法" : "旧版兼容 · 手动文字",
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
        if (localIme) {
            imeViewport = viewport.snapshot();
            imeGeneration = displayedGeneration;
            imeFullHeight = root.getHeight();
            imeSeen = false;
            viewport.setMode(CastViewport.FIT);
        }
        setToolsOpen(false);
        if (inputPanel == null) {
            inputPanel = new CastInputPanel(this, new CastInputPanel.Actions() {
                @Override public void key(int action, int code, int flags) {
                    if (!canSendInput()) return;
                    if (inputPanel.live()) {
                        if (action == 2) edits.key(code,flags);
                    } else session.sendKey(action, code, flags, displayedGeneration);
                }

                @Override public boolean text(String value) {
                    if (legacyReview) {
                        menu(new AlertDialog.Builder(CastActivity.this)
                            .setTitle("结果未确认，请检查远端")
                            .setMessage("核对 Mac 文本后可继续。此处不会自动发送原草稿。")
                            .setPositiveButton("已核对", (dialog, which) -> legacyReview=false));
                        return false;
                    }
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

                @Override public boolean commit(String value) {
                    return canSendInput() && edits.text(value);
                }
                @Override public void review() { lastClick=0; edits.acknowledge(); }
                @Override public void close() { hideInputPanel(); updateInput(); }
            @Override public void clipboard(boolean pull) { transferClipboard(pull); }
            });
            root.addView(inputPanel, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
            inputPanel.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> fitVideo());
        }
        composer = localIme;
        immersive();
        inputPanel.setVisibility(View.VISIBLE);
        if (localIme) {
            boolean focusEdit = session != null && session.hasFocusInput();
            inputPanel.showComposer(focusEdit);
            if (focusEdit) {
                edits.prompt();
                CastConnection from = session;
                long click = lastClick, current = displayedGeneration;
                if (from == clickConnection && current == clickGeneration && click > 0 &&
                    SystemClock.uptimeMillis()-lastClickAt < 1500) {
                    root.postDelayed(() -> {
                        if (session==from && displayedGeneration==current && lastClick==click &&
                            inputPanel.live() && canSendInput()) edits.bind(from,current,click);
                    },150);
                }
            }
        } else inputPanel.showKeyboard();
        updateInput();
    }

    private void hideInputPanel() {
        if (!inputPanelVisible()) return;
        if (textRequest != 0) legacyReview=true;
        textRequest = 0;
        edits.interrupt();
        if (imeViewport != null && imeGeneration == displayedGeneration) restoreViewport = imeViewport;
        imeViewport = null;
        releaseInput();
        imeSeen = false;
        inputPanel.hidePanel();
        inputPanel.setVisibility(View.GONE);
        composer = false;
        immersive();
        fitVideo();
    }

    private void releaseInput() {
        touch.reset(true);
        if (mousePanel != null) mousePanel.cancel();
        if (inputPanel != null) inputPanel.clearModifiers();
        clipboardRequest = 0;
        if (session != null) session.sendTouch(TouchControls.RELEASE_ALL, 0, 0, 0, 0, displayedGeneration);
    }

    private void finishText(boolean sent) {
        textRequest = 0;
        legacyReview = !sent;
        inputPanel.textResult(sent);
        feedback(sent ? "文字已发送到 Mac" : "结果未确认，请检查远端");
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
        if (center != null) { closeCenter(); return; }
        if (inputPanelVisible()) {
            hideInputPanel();
            updateInput();
        } else super.onBackPressed();
    }

    private void updateToolLabels() {
        modeTool.setText(switchingWindow ? "镜像" : "扩展");
        if (watch != null) {
            watch.setOnCheckedChangeListener(null);
            watch.setChecked(receiverWatch);
            watch.setEnabled(supported && !inlineWatch);
            watch.setOnCheckedChangeListener((view, value) -> toggleWatch());
        }
    }

    private void chooseToolSettings() {
        menu(new AlertDialog.Builder(this).setTitle("工具设置").setItems(
            new String[] {"沉浸态顶部快捷栏", "快捷栏透明度", "鼠标模式和灵敏度", "编辑快捷栏"}, (dialog, index) -> {
                if (index == 0) root.post(this::chooseImmersiveDock);
                else if (index == 1) root.post(this::chooseOpacity);
                else if (index == 2) root.post(this::chooseInput);
                else root.post(this::editShortcuts);
            }));
    }

    private void chooseImmersiveDock() {
        menu(new AlertDialog.Builder(this).setTitle("沉浸态顶部快捷栏").setSingleChoiceItems(
            new String[] {"自动", "固定上方", "仅侧边"}, immersiveTop, (dialog, value) -> {
                immersiveTop = value;
                prefs.edit().putInt("immersiveDock", value).apply();
                dialog.dismiss();
                fitVideo();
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
        LinearLayout box = column();
        Button toggle = button(sound ? "声音开启" : "已静音", this::toggleSound);
        toggle.setOnClickListener(v -> {toggleSound(); toggle.setText(sound ? "声音开启" : "已静音");});
        row(box, toggle);
        TextView level = heading("Pro 8 投屏音量 " + volume + "%");
        box.addView(level);
        row(box, volumeSlider(level));
        if (session != null && session.hasReceiverFeatures() && macControl) {
            row(box, button("切换 Mac 本机静音", () -> {dismissMenu(); sendMacAction(14);}));
        }
        menu(new AlertDialog.Builder(this).setTitle("投屏声音").setView(box));
    }

    private void chooseMacAction() {
        LinearLayout box = column();
        box.addView(heading("桌面"));
        row(box, macAction("调度中心", 3), macAction("显示桌面", 2));
        row(box, macAction("激活来源应用", 4), macAction("移入扩展", 7));
        box.addView(heading("窗口"));
        row(box, macAction("最大化", 8), macAction("恢复大小", 10), macAction("最小化", 9));
        row(box, macAction("访达", 5), macAction("Safari", 6));
        box.addView(heading("电源"));
        row(box, macAction("睡眠", 15), macAction("重启", 12), macAction("关机", 13));
        row(box, macAction("锁定", 11));
        menu(new AlertDialog.Builder(this).setTitle("Mac 操作").setView(box));
    }

    private Button macAction(String name, int action) {
        Button key = button(name, () -> {
            dismissMenu();
            if (action == 12 || action == 13 || action == 15) {
                root.post(() -> menu(new AlertDialog.Builder(this).setTitle(name)
                    .setMessage("请在 Mac 本机继续确认。返回可取消。")
                    .setPositiveButton("请求确认", (dialog, which) -> sendMacAction(action))));
            } else sendMacAction(action);
        });
        key.setEnabled(macControl && session != null && session.hasReceiverFeatures() && (action != 15 || session.hasFocusInput()));
        return key;
    }

    private static final String[] SHORTCUT_IDS = {"", "source", "sound", "quality", "diagnostics", "watch", "mac", "deck"};
    private static final String[] SHORTCUT_LABELS = {"留空", "来源", "声音", "画质", "诊断", "仅观看", "Mac", "控制台"};

    private void loadShortcuts() {
        String[] defaults = {"source", "sound", "quality"};
        for (int i = 0; i < shortcuts.length; i++) shortcuts[i] = prefs.getString("dock." + i, defaults[i]);
        for (int i = 0; i < shortcuts.length; i++) updateShortcut(i);
    }

    private String shortcutLabel(String id) {
        for (int i = 0; i < SHORTCUT_IDS.length; i++) if (SHORTCUT_IDS[i].equals(id)) return SHORTCUT_LABELS[i];
        if (id.startsWith("app:")) {
            for (DeckSettings.Tile tile : new DeckSettings(this).loadTiles()) {
                if (tile.kind == DeckSettings.APP && id.substring(4).equals(tile.bundle)) return tile.title;
            }
        }
        return "应用不可用";
    }

    private void updateShortcut(int slot) {
        String id = shortcuts[slot], label = shortcutLabel(id);
        Button key = shortcutTools[slot];
        key.setVisibility(id.isEmpty() ? View.GONE : View.VISIBLE);
        key.setEnabled(!"应用不可用".equals(label));
        key.setText(prefs.getString("dockLabel." + slot, label));
        key.setContentDescription("快捷键 " + (slot + 1) + " · " + label);
        setDockIcon(key,id.startsWith("app:")?"source":id);
    }

    private void runShortcut(int slot) {
        String id = shortcuts[slot];
        switch (id) {
            case "source": requestSources(); break;
            case "sound": toggleSound(); break;
            case "quality": chooseQuality(); break;
            case "diagnostics": openDiagnostics(); break;
            case "watch": toggleWatch(); break;
            case "mac": chooseMacAction(); break;
            case "deck": openDeck(); break;
            default:
                if (id.startsWith("app:") && macControl && !"应用不可用".equals(shortcutLabel(id))) {
                    openDeckFor(id.substring(4));
                }
        }
    }

    private void editShortcuts() {
        LinearLayout form = column();
        List<String> ids = new ArrayList<>(), labels = new ArrayList<>();
        for (String id : SHORTCUT_IDS) { ids.add(id); labels.add(shortcutLabel(id)); }
        for (DeckSettings.Tile tile : new DeckSettings(this).loadTiles()) {
            if (tile.kind == DeckSettings.APP && !ids.contains("app:" + tile.bundle)) {
                ids.add("app:" + tile.bundle);
                labels.add(tile.title);
            }
        }
        android.widget.Spinner[] options = new android.widget.Spinner[shortcuts.length];
        EditText[] names = new EditText[shortcuts.length];
        for (int i = 0; i < shortcuts.length; i++) {
            if (!ids.contains(shortcuts[i])) {
                ids.add(shortcuts[i]);
                labels.add(shortcutLabel(shortcuts[i]));
            }
        }
        for (int i = 0; i < shortcuts.length; i++) {
            form.addView(heading("快捷键 " + (i + 1)));
            options[i] = new android.widget.Spinner(this);
            ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels);
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            options[i].setAdapter(adapter);
            options[i].setSelection(ids.indexOf(shortcuts[i]));
            names[i] = new EditText(this);
            names[i].setSingleLine(true);
            names[i].setHint("短名（选填）");
            names[i].setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(4)});
            names[i].setText(prefs.getString("dockLabel." + i, ""));
            row(form, options[i], names[i]);
        }
        menu(new AlertDialog.Builder(this).setTitle("编辑快捷栏").setView(form)
            .setPositiveButton("保存", (dialog, which) -> {
                SharedPreferences.Editor editor = prefs.edit();
                for (int i = 0; i < shortcuts.length; i++) {
                    String name = names[i].getText().toString().trim();
                    editor.putString("dock." + i, ids.get(options[i].getSelectedItemPosition()));
                    if (name.isEmpty()) editor.remove("dockLabel." + i);
                    else editor.putString("dockLabel." + i, name);
                }
                editor.apply();
                loadShortcuts();
                fitVideo();
            }));
    }

    private void requestSources() {
        if (session != null && displayedGeneration != 0 && !choosingSource) {
            closeCenter();
            choosingSource = true;
            session.requestSources();
        }
    }

    private void switchMode() {
        if (!choosingSource) {
            selectMode = true;
            intendedMode = 0;
            requestSources();
        }
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(12), dp(8), dp(12), dp(8));
        return column;
    }

    private TextView heading(String label) {
        TextView title = new TextView(this);
        title.setText(label);
        title.setTextSize(15);
        title.setTextColor(0xffabced5);
        title.setPadding(0, dp(6), 0, dp(4));
        return title;
    }

    private void row(LinearLayout parent, View... children) {
        LinearLayout row = new LinearLayout(this);
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        for (int i = 0; i < children.length; i++) {
            LinearLayout.LayoutParams cell = new LinearLayout.LayoutParams(0, dp(48), 1);
            cell.setMargins(i == 0 ? 0 : dp(4), 0, i == children.length - 1 ? 0 : dp(4), dp(8));
            row.addView(children[i], cell);
        }
    }

    private void openCenter() {
        if (center != null) { closeCenter(); return; }
        releaseInput();
        center = column();
        center.setBackground(dockBackground(dp(12), dp(12), dp(12), dp(12)));
        center.setClickable(true);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = heading("操作中心");
        title.setTextSize(21);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(48), 1));
        Button close = dockButton("×", "关闭操作中心", this::closeCenter);
        header.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        center.addView(header);
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);
        center.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout visual = column(), audio = column(), input = column(), extra = column();
        pair(body, visual, audio);
        pair(body, input, extra);
        visual.addView(heading("画面"));
        row(visual, button("来源", this::requestSources), button("视口", () -> {closeCenter(); chooseViewport();}));
        for (int i = 0; i < QUALITY.length; i+=2) {
            final int first = i, second = i+1;
            row(visual, button(QUALITY[first], () -> configure(QUALITY_COMMAND[first], "正在切换画质…")),
                button(QUALITY[second], () -> {
                    if (second < 2 || (session != null && session.hasReceiverFeatures())) {
                        configure(QUALITY_COMMAND[second], "正在切换画质…");
                    }
                }));
        }
        audio.addView(heading("声音"));
        Button mute = button(sound ? "声音开启" : "已静音", () -> toggleSound());
        mute.setOnClickListener(v -> {toggleSound(); mute.setText(sound ? "声音开启" : "已静音");});
        row(audio, mute);
        TextView level = heading("接收音量 " + volume + "%");
        audio.addView(level);
        row(audio, volumeSlider(level));
        input.addView(heading("输入与显示"));
        watch = new Switch(this);
        watch.setText("仅观看");
        watch.setTextSize(16);
        row(input, watch);
        row(input, button("Mac 操作", () -> {closeCenter(); chooseMacAction();}),
            button("键盘／剪贴板", () -> {closeCenter(); chooseKeyboard();}));
        row(input, button("工具设置", () -> {closeCenter(); chooseToolSettings();}));
        extra.addView(heading("连接与快捷键"));
        row(extra, button("编辑快捷栏", () -> {closeCenter(); editShortcuts();}),
            button("诊断", () -> {closeCenter(); openDiagnostics();}));
        row(extra, button("Control Deck", this::openDeck), button("退出投屏", this::finish));
        root.addView(center, new FrameLayout.LayoutParams(dp(608), dp(476), Gravity.TOP | Gravity.RIGHT));
        layoutCenter();
        updateToolLabels();
        updateInput();
    }

    private void layoutCenter() {
        if (center == null || videoAreaHeight <= 0 || dockLayout == null) return;
        boolean belowToolbar = !dockLayout.vertical && dockLayout.y > videoAreaHeight/2;
        int top = dockLayout.vertical || belowToolbar ? safeTop()+dp(8) : dockLayout.y+dp(56);
        int bottom = belowToolbar ? dockLayout.y-dp(8) : videoAreaHeight-dp(31);
        int right = dockLayout.vertical ? root.getWidth()-dockLayout.x+dp(8) : dp(36);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams)center.getLayoutParams();
        int width = Math.min(dp(608), Math.max(dp(160),root.getWidth()-right-dp(36)));
        int height = Math.min(dp(476),Math.max(dp(48),bottom-top));
        if (params.width==width && params.height==height &&
            params.topMargin==top && params.rightMargin==right) return;
        params.width=width;
        params.height=height;
        params.topMargin=top;
        params.rightMargin=right;
        center.setLayoutParams(params);
    }

    private void pair(LinearLayout body, LinearLayout a, LinearLayout b) {
        LinearLayout row = new LinearLayout(this);
        row.addView(a, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private void closeCenter() {
        if (center != null) root.removeView(center);
        center = null;
        watch = null;
        inlineWatch = false;
        updateInput();
    }

    private void toggleSound() {
        sound = !sound;
        prefs.edit().putBoolean("sound", sound).apply();
        if (session != null) session.setSound(sound);
    }

    private SeekBar volumeSlider(TextView level) {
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
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {
                prefs.edit().putInt("volume", volume).apply();
            }
        });
        return slider;
    }

    private void toggleWatch() {
        CastConnection from = session;
        long generation = displayedGeneration;
        if (from == null || generation == 0 || !supported || inlineWatch) return;
        releaseInput();
        inlineWatch = true;
        receiverWatch = !receiverWatch;
        if (receiverWatch) macControl = false;
        updateToolLabels();
        updateInput();
        from.configure(receiverWatch ? 1 : 2, generation);
    }

    private void sendMacAction(int action) {
        CastConnection from = session;
        long generation = displayedGeneration;
        if (from == null || !active || !macControl || generation == 0 || !from.isCurrent(generation)) return;
        releaseInput();
        actionRequest = from.action(action, generation);
        if (actionRequest == 0) return;
        if (action == 12 || action == 13 || action == 15) feedback("请在 Mac 本机确认或取消");
        long request = actionRequest;
        root.postDelayed(() -> {
            if (session == from && actionRequest == request) actionRequest = 0;
        }, action == 12 || action == 13 || action == 15 ? 60000 : 5000);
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
                    + "\n\n实际呈现帧率由 SurfaceFlinger 取样"
                    + "\n画面触点峰值 " + peakContacts + " · 四触点起手 " + fourContactStarts;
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
        if (displayedGeneration == 0) return false;
        if (adjusting) {
            adjustViewport(event);
            return true;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN || event.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN) {
            for (int i = 0; i < event.getPointerCount(); i++) {
                float x = event.getX(i), y = event.getY(i);
                if (y >= videoAreaHeight-dp(23) || x < dp(30) || x >= root.getWidth()-dp(30) ||
                    y < safeTop() || inside(launchTools, x, y) || inside(tools, x, y) ||
                    (center != null && inside(center, x, y)) ||
                    (mousePanel != null && inside(mousePanel, x, y)) ||
                    (event.getEventTime() < blockToolTapsUntil && lastToolBounds.contains((int) x, (int) y))) {
                    releaseInput();
                    return true;
                }
            }
        }
        if (event.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN) {
            int contacts = event.getPointerCount();
            peakContacts = Math.max(peakContacts, contacts);
            if (contacts==4) fourContactStarts++;
        }
        if (fourFingerQualified && captureFourFinger(event)) return true;
        return touch.onTouch(view, event);
    }

    private boolean captureFourFinger(MotionEvent event) {
        int action=event.getActionMasked();
        if (action==MotionEvent.ACTION_DOWN) {
            gestureHeld=false;
            fourFinger.end();
        }
        if (action==MotionEvent.ACTION_POINTER_DOWN && event.getPointerCount()==4 &&
            !gestureHeld && macControl && !inputPanelVisible() && sourcesDialog==null && center==null) {
            for (int i=0;i<4;i++) {
                gestureIds[i]=event.getPointerId(i);
                gestureX[i]=event.getX(i);
                gestureY[i]=event.getY(i);
                if (!viewport.contains(gestureX[i],gestureY[i])) return false;
            }
            releaseInput();
            fourFinger.begin(gestureX,gestureY);
            gestureHeld=true;
        } else if (gestureHeld && action==MotionEvent.ACTION_MOVE && event.getPointerCount()==4) {
            for (int i=0;i<4;i++) {
                int index=event.findPointerIndex(gestureIds[i]);
                if (index<0) { fourFinger.end(); return true; }
                gestureX[i]=event.getX(index);
                gestureY[i]=event.getY(index);
            }
            int direction=fourFinger.move(gestureX,gestureY,dp(108));
            if (direction!=0 && !choosingSource) {
                selectMode=true;
                intendedMode=direction;
                requestSources();
            }
        } else if (gestureHeld && (action==MotionEvent.ACTION_POINTER_UP || action==MotionEvent.ACTION_POINTER_DOWN ||
                action==MotionEvent.ACTION_CANCEL || action==MotionEvent.ACTION_UP)) {
            fourFinger.end();
        }
        return gestureHeld;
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
            if (selectMode) {
                selectMode = false;
                boolean foundGroup = false;
                for (int i = 0; i < data.length(); i++) {
                    JSONObject item = data.getJSONObject(i);
                    int group = item.optInt("group", -1);
                    if (item.optBoolean("selected") && group >= 0) {
                        switchingWindow = group != 0;
                        foundGroup = true;
                        break;
                    }
                }
                if (from.hasReceiverFeatures() && foundGroup) {
                    boolean toExtension = intendedMode == 0 ? !switchingWindow : intendedMode < 0;
                    if (from.hasFocusInput() && !toExtension) {
                        switchingWindow = false;
                        selectSource(from,generation,"mirror");
                        return;
                    }
                    for (int i=0;i<data.length();i++) {
                        JSONObject item = data.getJSONObject(i);
                        if (item.optInt("group",-1)!=(toExtension?1:0)) continue;
                        if (!item.optBoolean("selected")) {
                            switchingWindow=toExtension;
                            selectSource(from,generation,item.optString("id"));
                        }
                        return;
                    }
                }
                feedback("请选择可用来源");
            }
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

            @Override public void focusResult(CastConnection from, long generation, long request, int result,
                                              byte[] token, int ttl, int[] geometry) {
                runOnUiThread(() -> {
                    if (session != from || displayedGeneration != generation || inputPanel == null || !inputPanel.live()) return;
                    if (edits.focusResult(from,generation,request,result,token)) {
                        viewport.reveal(geometry);
                        renderViewport();
                    }
                });
            }

            @Override public void editResult(CastConnection from, long generation, long request, int result,
                                              byte[] token, long transaction) {
                runOnUiThread(() -> {
                    if (session==from && displayedGeneration==generation) {
                        edits.editResult(from,generation,request,result,token,transaction);
                    }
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
                        viewport.setMode(CastViewport.FIT);
                        haveViewport = true;
                        resetViewport = false;
                    }
                    windowSource = window;
                    if (window) switchingWindow = true;
                    macControl = (flags & CastConnection.CAN_TOUCH) != 0;
                    receiverWatch = (flags & CastConnection.RECEIVER_WATCH) != 0;
                    inlineWatch = false;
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
                    if (!haveEverShown) { toolsOpen = true; haveEverShown = true; }
                    updateTools();
                    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                });
            }
        });
        token = null;
        session.start();
    }
}
