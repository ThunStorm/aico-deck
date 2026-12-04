package local.aicodeck.pro8.cast;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.UUID;

public final class ControlDeckActivity extends Activity implements CastConnection.DeckListener {
    private static final int BACKGROUND = 0xff141821, TILE = 0xff242c3a, ACCENT = 0xffa5d9ff;
    private static final String[] TYPES = {"Mac 应用", "快捷键", "调低音量", "调高音量"};
    private static final String[] RESULTS = {"Mac 已完成操作", "Mac 仅观看或辅助功能权限不足",
        "无法启动应用或调整输出", "没有可用的应用窗口", "Mac 拒绝了未知操作", "Mac 需要屏幕录制权限",
        "请先切到指定应用的可操作窗口", "Mac 正在处理操作，请重试"};
    private final Handler handler = new Handler(Looper.getMainLooper());
    private DeckSettings settings;
    private List<DeckSettings.Tile> tiles;
    private LinearLayout grid, productivityPane;
    private ScrollView deckScroll, terminalScroll;
    private TextView agentStatus, terminalText;
    private EditText terminalInput;
    private Button addTile, agentButton, terminalButton, terminalOpen, terminalSend;
    private TerminalOutput terminalOutput;
    private final ByteArrayOutputStream terminalBytes = new ByteArrayOutputStream();
    private CastConnection queuedTerminal;
    private boolean terminalActive, terminalPending, outputScheduled;
    private int panel, terminalColumns, terminalRows;
    private static final int GRID = 0, AGENT = 1, TERMINAL = 2;
    private TextView status;
    private Button reconnect;
    private CastConnection connection;
    private String request, handoff, targetBundle, shortcutBundle;
    private long pending;
    private boolean resumed, ready, connectOnResume = true;
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                connectOnResume = false;
                stop(2, "屏幕已关闭，请手动重连");
            } else if (resumed && request != null && request.equals(intent.getStringExtra("request")) && interactive()) {
                String token = intent.getStringExtra("token");
                if (token != null && token.matches("[a-f0-9]{32}")) {
                    close(0);
                    open(token, null);
                }
            }
        }
    };

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        connectOnResume = saved == null;
        settings = new DeckSettings(this);
        tiles = settings.loadTiles();
        acceptCastShortcut(getIntent());
        LinearLayout page = column();
        page.setPadding(dp(32), dp(24), dp(32), dp(20));
        page.setBackgroundColor(BACKGROUND);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(header);
        TextView heading = text("Control Deck", 30);
        heading.setTypeface(null, Typeface.BOLD);
        header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        reconnect = button("连接 USB", this::connect);
        header.addView(reconnect);
        addTile = button("添加按钮", () -> chooseType(-1));
        agentButton = button("Agent 状态", () -> selectPanel(panel == AGENT ? GRID : AGENT));
        terminalButton = button("USB 终端", () -> selectPanel(panel == TERMINAL ? GRID : TERMINAL));
        header.addView(addTile);
        header.addView(agentButton);
        header.addView(terminalButton);
        header.addView(button("返回", this::onBackPressed));
        status = text("已停止，点击连接 USB", 18);
        status.setTextColor(ACCENT);
        status.setPadding(0, dp(12), 0, dp(16));
        page.addView(status);
        deckScroll = new ScrollView(this);
        grid = column();
        deckScroll.addView(grid);
        page.addView(deckScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        productivityPane = column();
        productivityPane.setVisibility(View.GONE);
        page.addView(productivityPane, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(page);
        render();
        updateProductivityButtons();
    }

    @Override public void onBackPressed() {
        if (getCallingActivity() != null && getPackageName().equals(getCallingActivity().getPackageName())) {
            setResult(RESULT_OK);
        }
        super.onBackPressed();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        acceptCastShortcut(intent);
        if (connection == null) {
            if (resumed) connect();
            else connectOnResume = true;
        } else if (ready) runCastShortcut();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        registerReceiver(receiver, new IntentFilter(getPackageName() + ".REOPEN_GRANT"), "android.permission.DUMP", null);
        registerReceiver(receiver, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        if (connectOnResume) {
            connectOnResume = false;
            connect();
        }
    }

    @Override protected void onPause() {
        resumed = false;
        closePanel();
        unregisterReceiver(receiver);
        stop(1, "已断开，点击连接 USB");
        super.onPause();
    }

    private boolean interactive() {
        return getSystemService(PowerManager.class).isInteractive() &&
            !getSystemService(KeyguardManager.class).isKeyguardLocked();
    }

    private void connect() {
        if (!resumed || !interactive()) return;
        close(0);
        closePanel();
        show("正在连接 Mac · USB");
        reconnect.setEnabled(false);
        open(null, nonce());
    }

    private void open(String token, String request) {
        this.request = request;
        connection = new CastConnection(this, null, token, request, false, 0, this);
        connection.start();
    }

    private void close(int reason) {
        if (connection != null) connection.close(reason);
        connection = null;
        request = handoff = targetBundle = null;
        ready = false;
        pending = 0;
        handler.removeCallbacksAndMessages(null);
        synchronized (terminalBytes) {
            terminalBytes.reset();
            queuedTerminal = null;
            outputScheduled = false;
        }
        updateProductivityButtons();
    }

    private void stop(int reason, String message) {
        close(reason);
        closePanel();
        show(message);
        reconnect.setEnabled(true);
    }

    @Override public void authenticated(CastConnection from) {
        runOnUiThread(() -> {
            if (connection != from) return;
            ready = true;
            updateProductivityButtons();
            show("USB 已连接 · 纯控制");
            runCastShortcut();
        });
    }

    @Override public void ended(CastConnection from, boolean retry, String reason) {
        runOnUiThread(() -> {
            if (connection == from) stop(0, reason);
        });
    }

    private void updateProductivityButtons() {
        boolean enabled = ready && connection.hasProductivity();
        agentButton.setEnabled(enabled && pending == 0 && panel != TERMINAL);
        terminalButton.setEnabled(enabled && pending == 0);
    }

    private void closePanel() {
        if (panel == GRID) return;
        if (panel == AGENT && ready) connection.productivity(CastConnection.AGENT, new byte[]{0});
        if (panel == TERMINAL) {
            if (terminalInput != null) {
                getSystemService(InputMethodManager.class).hideSoftInputFromWindow(terminalInput.getWindowToken(), 0);
                terminalInput.getText().clear();
            }
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
        panel = GRID;
        terminalActive = terminalPending = false;
        terminalOutput = null;
        terminalText = agentStatus = null;
        terminalInput = null;
        productivityPane.removeAllViews();
        productivityPane.setVisibility(View.GONE);
        deckScroll.setVisibility(View.VISIBLE);
        addTile.setVisibility(View.VISIBLE);
        agentButton.setText("Agent 状态");
        terminalButton.setText("USB 终端");
    }

    private void selectPanel(int next) {
        if (!resumed || !interactive() || !ready || pending != 0 || !connection.hasProductivity()) return;
        if (panel == TERMINAL) {
            // A fresh authenticated session cannot receive replies from the previous PTY.
            close(1);
            closePanel();
            connect();
            return;
        }
        closePanel();
        if (next == GRID) {
            show("USB 已连接 · 纯控制");
            return;
        }
        panel = next;
        updateProductivityButtons();
        addTile.setVisibility(View.GONE);
        deckScroll.setVisibility(View.GONE);
        productivityPane.setVisibility(View.VISIBLE);
        if (next == AGENT) {
            agentButton.setText("返回按钮");
            show("Agent 状态 · USB");
            agentStatus = text("正在读取 LocalAiMux…", 24);
            productivityPane.addView(agentStatus);
            connection.productivity(CastConnection.AGENT, new byte[]{1});
        } else {
            terminalButton.setText("关闭终端");
            createTerminal();
        }
    }

    private void createTerminal() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        show("USB 终端 · 等待请求");
        terminalOutput = new TerminalOutput();
        terminalScroll = new ScrollView(this);
        terminalText = text("", 17);
        terminalText.setTypeface(Typeface.MONOSPACE);
        terminalScroll.addView(terminalText);
        productivityPane.addView(terminalScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        terminalScroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (terminalActive) sendTerminalSize(2);
        });
        terminalOpen = button("请求 Mac 授权", () -> {
            if (terminalActive || terminalPending || !ready || !interactive()) return;
            terminalPending = true;
            terminalOpen.setEnabled(false);
            show("请在 Mac 上确认终端授权");
            sendTerminalSize(0);
        });
        terminalInput = field(productivityPane, "终端输入", "", 1000);
        terminalInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        terminalInput.setImeOptions(EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        terminalInput.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        terminalInput.setSaveEnabled(false);
        terminalInput.setEnabled(false);
        terminalInput.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEND) return false;
            sendTerminalLine();
            return true;
        });
        LinearLayout row = new LinearLayout(this);
        productivityPane.addView(row);
        row.addView(terminalOpen);
        terminalSend = button("发送 ↵", this::sendTerminalLine);
        terminalSend.setEnabled(false);
        row.addView(terminalSend);
        row.addView(button("Ctrl+C", () -> sendTerminalBytes(new byte[]{3})));
        row.addView(button("Ctrl+D", () -> sendTerminalBytes(new byte[]{4})));
        CheckBox hide = new CheckBox(this);
        hide.setText("隐藏输入");
        hide.setTextColor(Color.WHITE);
        hide.setOnCheckedChangeListener((view, checked) -> terminalInput.setInputType(InputType.TYPE_CLASS_TEXT |
            (checked ? InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)));
        row.addView(hide);
    }

    private void sendTerminalSize(int action) {
        int columns = Math.max(20, Math.min(240, (int) (terminalScroll.getWidth() / terminalText.getPaint().measureText("M"))));
        int rows = Math.max(4, Math.min(120, terminalScroll.getHeight() / terminalText.getLineHeight()));
        if (action == 2 && terminalColumns == columns && terminalRows == rows) return;
        terminalColumns = columns;
        terminalRows = rows;
        connection.productivity(CastConnection.TERMINAL, ByteBuffer.allocate(5)
            .put((byte) action).putShort((short) columns).putShort((short) rows).array());
    }

    private void sendTerminalLine() {
        if (!terminalActive || !interactive()) return;
        sendTerminalBytes((terminalInput.getText().toString() + "\r").getBytes(StandardCharsets.UTF_8));
        terminalInput.getText().clear();
    }

    private void sendTerminalBytes(byte[] bytes) {
        if (!terminalActive || !ready || !interactive()) return;
        connection.productivity(CastConnection.TERMINAL, ByteBuffer.allocate(1 + bytes.length)
            .put((byte) 1).put(bytes).array());
    }

    @Override public void productivity(CastConnection from, int type, byte[] body) {
        if (type == CastConnection.TERMINAL && body[0] == 1) {
            queueTerminalOutput(from, body);
            return;
        }
        runOnUiThread(() -> {
            if (from != connection) return;
            if (type == CastConnection.AGENT && panel == AGENT) {
                if (body[0] == 0) {
                    ByteBuffer payload = ByteBuffer.wrap(body, 1, 12);
                    Date updated = new Date(payload.getLong() * 1000);
                    long active = Integer.toUnsignedLong(payload.getInt());
                    agentStatus.setText("LocalAiMux · 在线\n活动请求 " + active + "\n更新时间 " +
                        DateFormat.getDateTimeInstance().format(updated) + "\n任务名称和待确认状态未由此接口提供");
                } else agentStatus.setText(body[0] == 1 ? "请在 Mac 菜单授权共享 LocalAiMux 本地状态" :
                    "LocalAiMux 离线或状态接口不可用");
            }
            if (type == CastConnection.TERMINAL && panel == TERMINAL) {
                terminalPending = false;
                terminalActive = body[0] == 0;
                terminalOpen.setEnabled(!terminalActive && body[0] != 4 && body[0] != 3);
                terminalInput.setEnabled(terminalActive);
                terminalSend.setEnabled(terminalActive);
                if (!terminalActive) terminalInput.getText().clear();
                String[] states = {"USB 终端已连接", "", "Mac 拒绝授权或触屏控制已关闭", "终端无法继续，请关闭后重连", "终端已结束"};
                show(states[body[0]]);
                if (terminalActive) sendTerminalSize(2);
            }
        });
    }

    private void queueTerminalOutput(CastConnection from, byte[] body) {
        synchronized (terminalBytes) {
            if (queuedTerminal != from) terminalBytes.reset();
            queuedTerminal = from;
            if (terminalBytes.size() + body.length - 1 > 32 * 1024) {
                from.close(0);
                handler.post(() -> {
                    if (connection == from) stop(0, "终端输出过快，已结束 USB 会话");
                });
                return;
            }
            terminalBytes.write(body, 1, body.length - 1);
            if (outputScheduled) return;
            outputScheduled = true;
            handler.postDelayed(this::paintTerminalOutput, 60);
        }
    }

    private void paintTerminalOutput() {
        byte[] bytes;
        CastConnection owner;
        synchronized (terminalBytes) {
            bytes = terminalBytes.toByteArray();
            owner = queuedTerminal;
            terminalBytes.reset();
            outputScheduled = false;
        }
        if (owner == connection && terminalOutput != null && bytes.length > 0) {
            boolean follow = !terminalScroll.canScrollVertically(1);
            terminalText.setText(terminalOutput.append(bytes));
            if (follow) terminalScroll.post(() -> {
                if (owner == connection && terminalOutput != null) terminalScroll.fullScroll(View.FOCUS_DOWN);
            });
        }
    }

    @Override public void deckResult(CastConnection from, long id, int result) {
        runOnUiThread(() -> {
            if (connection != from || pending != id) return;
            pending = 0;
            updateProductivityButtons();
            handler.removeCallbacksAndMessages(null);
            if (result == 0 && handoff != null && resumed && interactive()) {
                Intent cast = new Intent(this, CastActivity.class).putExtra("deck-handoff", handoff)
                    .putExtra("deck-app", targetBundle);
                close(1);
                connectOnResume = true;
                startActivity(cast);
            } else {
                handoff = targetBundle = null;
                show(RESULTS[result]);
            }
        });
    }

    private void invoke(byte[] action, String next, String bundle) {
        if (!ready || !resumed || !interactive()) {
            show("请先连接 Mac USB");
            return;
        }
        if (pending != 0) return;
        pending = connection.deckAction(action);
        if (pending == 0) return;
        updateProductivityButtons();
        handoff = next;
        targetBundle = bundle;
        show("正在等待 Mac 回执…");
        handler.postDelayed(() -> stop(1, "Mac 回执超时，点击连接 USB"), 8_000);
    }

    private void acceptCastShortcut(Intent intent) {
        // The exported launcher alias has a different component. Only Cast's
        // explicit, non-exported ControlDeckActivity handoff may auto-run a tile.
        if (intent.getComponent() == null || !getClass().getName().equals(intent.getComponent().getClassName())) return;
        String bundle = intent.getStringExtra("cast-shortcut-app");
        intent.removeExtra("cast-shortcut-app");
        shortcutBundle = DeckSettings.validBundle(bundle) ? bundle : null;
    }

    private void runCastShortcut() {
        String bundle = shortcutBundle;
        shortcutBundle = null;
        if (bundle == null) return;
        for (DeckSettings.Tile tile : settings.loadTiles()) {
            if (tile.kind == DeckSettings.APP && bundle.equals(tile.bundle)) {
                castApp(bundle, settings.loadProfile(bundle));
                return;
            }
        }
        show("快捷应用已移除，请重新设置");
    }

    private void castApp(String bundleId, DeckSettings.Profile profile) {
        byte[] bundle = bundleId.getBytes(StandardCharsets.US_ASCII);
        String next = nonce();
        invoke(ByteBuffer.allocate(35 + bundle.length).put((byte) 5).put((byte) profile.source)
            .put((byte) profile.quality).put(next.getBytes(StandardCharsets.US_ASCII)).put(bundle).array(),
            next, bundleId);
    }

    private void run(DeckSettings.Tile tile) {
        byte[] bundle = tile.bundle.getBytes(StandardCharsets.US_ASCII);
        if (tile.kind == DeckSettings.VOLUME) {
            invoke(new byte[]{4, (byte) tile.key}, null, null);
        } else if (tile.kind == DeckSettings.KEY) {
            invoke(ByteBuffer.allocate(3 + bundle.length).put((byte) 3).put((byte) tile.key)
                .put((byte) tile.modifiers).put(bundle).array(), null, null);
        } else {
            DeckSettings.Profile profile = settings.loadProfile(tile.bundle);
            new AlertDialog.Builder(this).setTitle(tile.title)
                .setItems(new String[]{"启动应用", "定位窗口", "全屏投屏 · " + DeckSettings.SOURCES[profile.source]}, (dialog, index) -> {
                    if (index < 2) invoke(ByteBuffer.allocate(1 + bundle.length).put((byte) (index + 1)).put(bundle).array(), null, null);
                    else castApp(tile.bundle, profile);
                }).setNegativeButton("返回", null).show();
        }
    }

    private void render() {
        grid.removeAllViews();
        int columns = getResources().getConfiguration().screenWidthDp >= 900 ? 4 : 3;
        for (int start = 0; start < tiles.size(); start += columns) {
            LinearLayout row = new LinearLayout(this);
            grid.addView(row, new LinearLayout.LayoutParams(-1, dp(112)));
            for (int i = start; i < start + columns; i++) {
                LinearLayout.LayoutParams cell = new LinearLayout.LayoutParams(0, -1, 1);
                cell.setMargins(0, 0, dp(12), dp(12));
                if (i >= tiles.size()) {
                    row.addView(new View(this), cell);
                    continue;
                }
                int index = i;
                DeckSettings.Tile tile = tiles.get(index);
                Button button = button(DeckSettings.ICONS[tile.icon] + "  " + tile.title, () -> run(tile));
                StateListDrawable background = new StateListDrawable();
                background.addState(new int[]{android.R.attr.state_focused}, tileBackground(true));
                background.addState(new int[0], tileBackground(false));
                button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x336dcbff), background, null));
                button.setAllCaps(false);
                button.setOnLongClickListener(view -> { editMenu(index); return true; });
                row.addView(button, cell);
            }
        }
    }

    private GradientDrawable tileBackground(boolean focused) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(TILE);
        background.setCornerRadius(dp(12));
        if (focused) background.setStroke(dp(2), ACCENT);
        return background;
    }

    private void editMenu(int index) {
        DeckSettings.Tile tile = tiles.get(index);
        new AlertDialog.Builder(this).setTitle(tile.title)
            .setItems(new String[]{"编辑按钮", "向前移", "向后移", "删除按钮"}, (dialog, choice) -> {
                switch (choice) {
                    case 0: chooseType(index); break;
                    case 1: move(index, index - 1); break;
                    case 2: move(index, index + 1); break;
                    case 3: tiles.remove(index); save(); break;
                    default: break;
                }
            }).setNegativeButton("返回", null).show();
    }

    private void move(int index, int destination) {
        if (destination < 0 || destination >= tiles.size()) return;
        Collections.swap(tiles, index, destination);
        save();
    }

    private void chooseType(int index) {
        if (index < 0 && tiles.size() >= DeckSettings.LIMIT) {
            show("最多保存 24 个按钮");
            return;
        }
        if (index >= 0) {
            DeckSettings.Tile tile = tiles.get(index);
            edit(index, tile.kind == DeckSettings.APP ? 0 : tile.kind == DeckSettings.KEY ? 1 : 2 + tile.key);
        } else {
            new AlertDialog.Builder(this).setTitle("添加按钮")
                .setItems(TYPES, (dialog, type) -> edit(index, type))
                .setNegativeButton("返回", null).show();
        }
    }

    private void edit(int index, int type) {
        DeckSettings.Tile initial = index < 0 ? null : tiles.get(index);
        LinearLayout form = column();
        form.setPadding(dp(24), dp(8), dp(24), dp(12));
        EditText title = field(form, "按钮名称", initial == null ? (type < 2 ? "" : TYPES[type]) : initial.title, 40);
        Spinner icon = choice(form, "图标", DeckSettings.ICONS, initial == null ? type : initial.icon);
        EditText bundle = type < 2 ? field(form, "应用 Bundle ID", initial == null ? "" : initial.bundle, 113) : null;
        Spinner key = type == 1 ? choice(form, "按键", DeckSettings.KEY_NAMES,
            initial == null ? 0 : Math.max(0, DeckSettings.keyIndex(initial.key))) : null;
        CheckBox[] modifiers = new CheckBox[DeckSettings.MODIFIERS.length];
        if (type == 1) {
            LinearLayout keys = new LinearLayout(this);
            for (int i = 0; i < modifiers.length; i++) {
                modifiers[i] = new CheckBox(this);
                modifiers[i].setText(DeckSettings.MODIFIERS[i]);
                modifiers[i].setChecked(initial != null && (initial.modifiers & (1 << i)) != 0);
                keys.addView(modifiers[i]);
            }
            form.addView(keys);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(index < 0 ? TYPES[type] : "编辑按钮")
            .setView(scroll).setNegativeButton("取消", null).setPositiveButton("保存", null).create();
        if (type == 0 && index >= 0) dialog.setButton(AlertDialog.BUTTON_NEUTRAL, "应用投屏配置", (ignored, which) -> profile(initial.bundle));
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String label = title.getText().toString().trim();
            String target = bundle == null ? "" : bundle.getText().toString().trim();
            if (label.isEmpty()) { title.setError("请输入名称"); return; }
            if (bundle != null && !DeckSettings.validBundle(target)) { bundle.setError("格式示例 com.apple.finder"); return; }
            int mask = 0;
            if (type == 1) for (int i = 0; i < modifiers.length; i++) if (modifiers[i].isChecked()) mask |= 1 << i;
            int kind = type == 0 ? DeckSettings.APP : type == 1 ? DeckSettings.KEY : DeckSettings.VOLUME;
            int code = type == 1 ? DeckSettings.KEYS[key.getSelectedItemPosition()] : Math.max(0, type - 2);
            DeckSettings.Tile tile = new DeckSettings.Tile(label, target, kind, icon.getSelectedItemPosition(), code, mask);
            if (index < 0) tiles.add(tile);
            else tiles.set(index, tile);
            save();
            dialog.dismiss();
        });
    }

    private void profile(String bundle) {
        DeckSettings.Profile profile = settings.loadProfile(bundle);
        LinearLayout form = column();
        form.setPadding(dp(24), dp(12), dp(24), dp(16));
        Spinner source = choice(form, "来源", DeckSettings.SOURCES, profile.source);
        Spinner quality = choice(form, "画质", DeckSettings.QUALITIES, profile.quality);
        Spinner input = choice(form, "输入模式", DeckSettings.INPUTS, profile.input);
        new AlertDialog.Builder(this).setTitle("投屏配置 · " + bundle).setView(form).setNegativeButton("取消", null)
            .setPositiveButton("保存", (dialog, which) -> {
                settings.saveProfile(bundle, new DeckSettings.Profile(source.getSelectedItemPosition(),
                    quality.getSelectedItemPosition(), input.getSelectedItemPosition()));
                show("已保存应用投屏配置");
            }).show();
    }

    private void save() {
        show(settings.saveTiles(tiles) ? "已保存按钮" : "保存失败");
        render();
    }

    private void show(String message) { status.setText(message); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private static String nonce() { return UUID.randomUUID().toString().replace("-", ""); }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private TextView text(String label, int size) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextSize(size);
        view.setTextColor(Color.WHITE);
        return view;
    }

    private Button button(String label, Runnable action) {
        Button view = new Button(this);
        view.setText(label);
        view.setTextSize(18);
        view.setMinHeight(dp(48));
        view.setOnClickListener(ignored -> action.run());
        return view;
    }

    private EditText field(LinearLayout form, String label, String value, int limit) {
        EditText edit = new EditText(this);
        edit.setSingleLine();
        edit.setInputType(InputType.TYPE_CLASS_TEXT);
        edit.setHint(label);
        edit.setContentDescription(label);
        edit.setText(value);
        edit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        form.addView(edit);
        return edit;
    }

    private Spinner choice(LinearLayout form, String label, String[] options, int current) {
        form.addView(text(label, 16));
        Spinner view = new Spinner(this);
        view.setContentDescription(label);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, options);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        view.setAdapter(adapter);
        view.setSelection(current);
        form.addView(view, new LinearLayout.LayoutParams(-1, dp(48)));
        return view;
    }
}
