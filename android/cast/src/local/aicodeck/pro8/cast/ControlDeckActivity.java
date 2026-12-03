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
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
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
    private LinearLayout grid;
    private TextView status;
    private Button reconnect;
    private CastConnection connection;
    private String request, handoff, targetBundle;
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
        header.addView(button("添加按钮", () -> chooseType(-1)));
        header.addView(button("返回", this::finish));
        status = text("已停止，点击连接 USB", 18);
        status.setTextColor(ACCENT);
        status.setPadding(0, dp(12), 0, dp(16));
        page.addView(status);
        ScrollView scroll = new ScrollView(this);
        grid = column();
        scroll.addView(grid);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(page);
        render();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (connection == null) {
            if (resumed) connect();
            else connectOnResume = true;
        }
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
    }

    private void stop(int reason, String message) {
        close(reason);
        show(message);
        reconnect.setEnabled(true);
    }

    @Override public void authenticated(CastConnection from) {
        runOnUiThread(() -> {
            if (connection != from) return;
            ready = true;
            show("USB 已连接 · 纯控制");
        });
    }

    @Override public void ended(CastConnection from, boolean retry, String reason) {
        runOnUiThread(() -> {
            if (connection == from) stop(0, reason);
        });
    }

    @Override public void deckResult(CastConnection from, long id, int result) {
        runOnUiThread(() -> {
            if (connection != from || pending != id) return;
            pending = 0;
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
        handoff = next;
        targetBundle = bundle;
        show("正在等待 Mac 回执…");
        handler.postDelayed(() -> stop(1, "Mac 回执超时，点击连接 USB"), 8_000);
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
                    else {
                        String next = nonce();
                        invoke(ByteBuffer.allocate(35 + bundle.length).put((byte) 5).put((byte) profile.source)
                            .put((byte) profile.quality).put(next.getBytes(StandardCharsets.US_ASCII)).put(bundle).array(),
                            next, tile.bundle);
                    }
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
